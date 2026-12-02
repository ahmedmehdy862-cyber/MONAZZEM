package com.focusstudy.poc

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri

/**
 * The adhan voices offered on the device.
 *
 * Three voices are packaged in the APK (the default, Makkah and Misr) so the alarm always has
 * a sound, even on a fresh install with no connection. The other six download once from the
 * files host ([AdhanVoiceDownloads]) and then work offline exactly like the bundled ones; each
 * download is verified byte-for-byte against the size and SHA-256 recorded here. The choice
 * stays private in `prayer_alert_preferences`. `PrayerAdhanVoice` itself is plain data so the
 * catalog can be unit tested without an Android runtime; only [PrayerAdhanSounds] touches
 * resources and audio.
 *
 * The recordings are standalone adhan clips: the mosque field recordings end in the silence
 * before any Quran recitation or iqama, and the reciter recordings contain no prayer at all.
 * Every clip is normalised to the same peak so the voice, not the file, is what changes.
 */
internal enum class PrayerAdhanVoice(
    val key: String,
    val label: String,
    val hint: String,
    val bundled: Boolean,
    val sizeBytes: Long,
    val sha256: String
) {
    DEFAULT("default", "الافتراضي", "الصوت الذي أضفته بنفسك — محفوظ على جهازك كما هو", true, 0L, ""),
    MAKKAH("makkah", "الحرم المكي", "أذان الحرم المكي — الشيخ الغامدي", true, 0L, ""),
    MISR("misr", "مصر", "أذان من مصر — عبد الناصر حراك", true, 0L, ""),
    MADINAH("madinah", "المسجد النبوي", "أذان المسجد النبوي — الشيخ الحذيفي", false, 2233215L, "0858950ecb868d7d4b5c82d0963147795f7adc0a0fe074a9e2c7c757ccdb2d5a"),
    IMADI("imadi", "العمادي", "أذان الشيخ أحمد العمادي — تسجيل مستقل بلا تلاوة", false, 3086206L, "06e705369dc1fcf1438f0d3ccd8d87c687dd78e8a3d1c4f0200ef27095caa41a"),
    HAMATHANI("hamathani", "الحماثاني", "أذان الشيخ ماجد الحماثاني — تسجيل مستقل بلا تلاوة", false, 3476705L, "0cba411c12bcc4ec890cd0d3ca7aa78a1f26f7bd76afa888f0375aa553fe9ec2"),
    AFASY("afasy", "العفاسي", "أذان الشيخ مشاري العفاسي — تسجيل مستقل بلا تلاوة", false, 2908291L, "50deaf5ae98ad9e386112eca52192227cc8a307849f0aa6549def881def95161"),
    SLIMANE("slimane", "سليمان", "أذان الشيخ مختار حاج سليمان — تسجيل مستقل بلا تلاوة", false, 3349526L, "caf52c2f1c2ec010152a0f8e1053edc56567f8d1edbc67c6fe914113a03f7851"),
    QATAMI("qatami", "القطامي", "أذان الشيخ ناصر القطامي — تسجيل مستقل بلا تلاوة", false, 2338479L, "50e32c673d83b92bfb5b8417642e195bf482c4963485b8f4ea7cd0b247a57e1a");

    companion object {
        fun from(key: String?): PrayerAdhanVoice = entries.firstOrNull { it.key == key } ?: DEFAULT

        /** The voice that can actually play: the choice when it is on the device, else the bundled default. */
        fun resolved(voice: PrayerAdhanVoice, ready: Boolean): PrayerAdhanVoice =
            if (voice.bundled || ready) voice else DEFAULT
    }
}

internal object PrayerAdhanSounds {
    /** Called on the main thread from the settings row. One preview at a time keeps audio calm. */
    private var active: MediaPlayer? = null

    /** Raw resource for a bundled voice; the other voices play from their downloaded file. */
    private fun resource(voice: PrayerAdhanVoice): Int = when (voice) {
        PrayerAdhanVoice.DEFAULT -> R.raw.adhan_local
        PrayerAdhanVoice.MAKKAH -> R.raw.adhan_makkah
        PrayerAdhanVoice.MISR -> R.raw.adhan_misr
        else -> error("${voice.key} is downloaded on demand, not bundled")
    }

    /** True when the voice can play right now: bundled, or fully downloaded. */
    fun isReady(context: Context, voice: PrayerAdhanVoice): Boolean =
        voice.bundled || AdhanVoiceDownloads.isDownloaded(context, voice)

    /**
     * Where this voice plays from. A voice that is not on the device resolves to the bundled
     * default so the alarm never goes silent; the stored choice is kept and applies again once
     * its file is downloaded.
     */
    fun playbackUri(context: Context, voice: PrayerAdhanVoice): Uri {
        val resolved = PrayerAdhanVoice.resolved(voice, AdhanVoiceDownloads.isDownloaded(context, voice))
        return if (resolved.bundled) {
            Uri.parse("android.resource://${context.packageName}/${resource(resolved)}")
        } else {
            Uri.fromFile(AdhanVoiceDownloads.file(context, resolved))
        }
    }

    fun preview(context: Context, voice: PrayerAdhanVoice) {
        stopPreview()
        active = runCatching {
            MediaPlayer.create(context, playbackUri(context, voice))?.apply {
                setOnCompletionListener { player ->
                    player.release()
                    if (active === player) active = null
                }
                setOnErrorListener { player, _, _ ->
                    player.release()
                    if (active === player) active = null
                    true
                }
                start()
            }
        }.getOrNull()
    }

    /**
     * A preview must never overlap the real adhan: both may use the same recording and two
     * players at once sound like a distorted, doubled call. The playback service calls this before
     * it starts, and the settings screen calls it when it leaves composition.
     */
    fun stopPreview() {
        active?.runCatching {
            setOnCompletionListener(null)
            setOnErrorListener(null)
            stop()
            release()
        }
        active = null
    }
}
