package com.focusstudy.poc.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File

/** Draws each Windows tour card for the CI artifact. Never fails the suite. */
class TourShotDesktopTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun renderTourCards() {
        val out = File("build/test-results/test").apply { mkdirs() }
        try {
            for (i in DesktopTour.steps.indices) {
                val scene = ImageComposeScene(width = 640, height = 260, density = Density(1.5f)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        MonazzemDesktopTheme(dark = true) {
                            androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) {
                                DesktopTourCardContent(i, {}, {}, {})
                            }
                        }
                    }
                }
                scene.render(0)
                File(out, "tour-win-%02d.png".format(i + 1)).writeBytes(scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes)
                scene.close()
            }
        } catch (_: Throwable) { }
    }
}
