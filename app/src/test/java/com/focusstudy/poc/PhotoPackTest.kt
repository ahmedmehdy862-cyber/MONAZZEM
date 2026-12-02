package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** org.json is an Android class, so this runs under Robolectric like QuranDataTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhotoPackTest {
    private val bytes = "abc".toByteArray()
    private fun pack(sha: String = PhotoPacks.sha256Hex(bytes), url: String = "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/packs/x.zip") =
        PhotoPack("makkah_1", "مكة", 3, url, sha, "Author", "CC BY-SA 4.0", "https://commons.wikimedia.org/x")

    @Test fun validPackPasses() = assertTrue(PhotoPacks.isValid(pack()))

    @Test fun rejectsForeignHostMissingLicenceAndHugeSize() {
        assertFalse(PhotoPacks.isValid(pack(url = "https://evil.example/p.zip")))
        assertFalse(PhotoPacks.isValid(pack(url = "http://raw.githubusercontent.com/p.zip")))
        assertFalse(PhotoPacks.isValid(pack().copy(license = "")))
        assertFalse(PhotoPacks.isValid(pack().copy(sizeBytes = PhotoPacks.MAX_PACK_BYTES + 1)))
        assertFalse(PhotoPacks.isValid(pack(sha = "zz")))
    }

    @Test fun verifyChecksSizeAndHash() {
        assertTrue(PhotoPacks.verify(pack(), bytes))
        assertFalse(PhotoPacks.verify(pack(), "abd".toByteArray()))
        assertFalse(PhotoPacks.verify(pack().copy(sizeBytes = 4), bytes))
    }

    private fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test fun extractImagesKeepsOnlySafeImageFiles() {
        // Paths are flattened to plain file names, so "..\\evil.png" lands safely inside the
        // target directory as "evil.png"; a name that still holds ".." after flattening is dropped.
        val zip = zipOf(
            mapOf(
                "photos/a.jpg" to byteArrayOf(1, 2, 3),
                "notes.txt" to byteArrayOf(9),
                "..\\evil.png" to byteArrayOf(4),
                "..png" to byteArrayOf(6),
                "b.webp" to byteArrayOf(5)
            )
        )
        val dir = File(System.getProperty("java.io.tmpdir"), "pack_test_" + System.nanoTime())
        try {
            assertTrue(PhotoPacks.extractImages(zip, dir))
            val names = dir.listFiles()!!.map { it.name }.sorted()
            assertEquals(listOf("a.jpg", "b.webp", "evil.png"), names)
            assertFalse(PhotoPacks.extractImages(zipOf(mapOf("x.txt" to byteArrayOf(1))), dir))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun parseDropsInvalidEntries() {
        val ok = PhotoPacks.sha256Hex(bytes)
        val json = """{"packs":[
          {"id":"a_1","nameAr":"أ","sizeBytes":3,"url":"https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/packs/f.zip","sha256":"$ok","author":"x","license":"CC0","sourceUrl":"https://s.example/"},
          {"id":"bad","nameAr":"ب","sizeBytes":3,"url":"https://evil.example/f","sha256":"$ok","author":"x","license":"CC0","sourceUrl":"https://s.example/"}
        ]}"""
        assertEquals(listOf("a_1"), PhotoPacks.parse(json).map { it.id })
        assertTrue(PhotoPacks.parse("not json").isEmpty())
    }
}
