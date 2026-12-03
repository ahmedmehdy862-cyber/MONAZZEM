package com.focusstudy.poc.desktop

import javazoom.jl.decoder.Bitstream
import javazoom.jl.decoder.Decoder
import javazoom.jl.decoder.SampleBuffer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/**
 * Pausable MP3 playback: JLayer decodes frames to PCM and javax.sound streams them.
 * While paused the write loop parks, so resume continues from the exact frame it
 * stopped at — the pause the bundled JLayer Player class can never do. No new
 * dependencies: JLayer was already the adhan decoder and javax.sound ships with the JDK.
 */
internal class PcmAudio(private val file: File) {

    enum class End { COMPLETED, STOPPED, SKIPPED }

    @Volatile var paused: Boolean = false
    @Volatile var stopRequested: Boolean = false
    @Volatile var skipRequested: Boolean = false

    /** Blocking; belongs on a background thread. Returns why playback ended. */
    fun playToEnd(): End {
        try {
            BufferedInputStream(FileInputStream(file)).use { input ->
                val bitstream = Bitstream(input)
                val decoder = Decoder()
                var line: SourceDataLine? = null
                try {
                    while (!stopRequested && !skipRequested) {
                        val header = bitstream.readFrame() ?: break
                        val out = decoder.decodeFrame(header, bitstream) as SampleBuffer
                        if (line == null) {
                            val format = AudioFormat(
                                decoder.outputFrequency.toFloat(), 16,
                                decoder.outputChannels, true, false
                            )
                            val opened = AudioSystem.getSourceDataLine(format)
                            opened.open(format)
                            opened.start()
                            line = opened
                        }
                        val pcm = toBytes(out.buffer, out.bufferLength)
                        var offset = 0
                        while (offset < pcm.size) {
                            while (paused && !stopRequested && !skipRequested) Thread.sleep(40)
                            if (stopRequested || skipRequested) break
                            offset += line!!.write(pcm, offset, minOf(4096, pcm.size - offset))
                        }
                        bitstream.closeFrame()
                    }
                } finally {
                    if (stopRequested || skipRequested) runCatching { line?.flush() }
                    else runCatching { line?.drain() }
                    runCatching { line?.close() }
                    runCatching { bitstream.close() }
                }
            }
        } catch (e: Exception) {
            // Unreadable file or no audio device: the moment ends quietly.
        }
        return when {
            stopRequested -> End.STOPPED
            skipRequested -> End.SKIPPED
            else -> End.COMPLETED
        }
    }

    private fun toBytes(samples: ShortArray, length: Int): ByteArray {
        val bytes = ByteArray(length * 2)
        for (i in 0 until length) {
            val s = samples[i].toInt()
            bytes[i * 2] = (s and 0xFF).toByte()
            bytes[i * 2 + 1] = (s shr 8 and 0xFF).toByte()
        }
        return bytes
    }
}
