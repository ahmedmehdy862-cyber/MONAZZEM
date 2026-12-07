package com.focusstudy.poc.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Draws the mini window off-screen (no display needed) and saves a PNG next to the test results,
 * so the CI artifact shows what the Windows mini window looks like. Never fails the suite: a
 * machine without skiko natives or fonts writes a note instead.
 */
class MiniWindowShotTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun renderMiniWindow() {
        val out = File("build/test-results/test").apply { mkdirs() }
        try {
            val dir = java.nio.file.Files.createTempDirectory("mini").toFile()
            val repo = DesktopRepository(DesktopDatabase.open(dir))
            val today = LocalDate.now()
            repo.setPrayerStatus(today, PrayerSlot.FAJR, PrayerStatus.ON_TIME, false)
            repo.setPrayerStatus(today, PrayerSlot.DHUHR, PrayerStatus.LATE, false)
            repo.setPrayerStatus(today, PrayerSlot.ASR, PrayerStatus.MISSED, false)
            for ((dark, name) in listOf(false to "mini-window-light.png", true to "mini-window-dark.png")) {
                val scene = ImageComposeScene(width = 680, height = 1240, density = Density(2f)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        MonazzemDesktopTheme(dark = dark) { DashboardContent(repo) }
                    }
                }
                scene.render(0)
                val image = scene.render(100_000_000L)
                File(out, name).writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                scene.close()
            }
        } catch (t: Throwable) {
            File(out, "mini-window-error.txt").writeText(t.toString() + "\n" + t.stackTraceToString().take(2000))
        }
    }
}
