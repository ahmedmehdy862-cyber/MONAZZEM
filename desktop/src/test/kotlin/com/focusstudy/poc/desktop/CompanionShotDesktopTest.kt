package com.focusstudy.poc.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File

/** Draws the Windows roaming companion over several backgrounds for the CI artifact. Never fails the suite. */
class CompanionShotDesktopTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun renderRoaming() {
        val out = File("build/test-results/test").apply { mkdirs() }
        try {
            val bgs = listOf(0xFF0F1D2E, 0xFF2A2F3A, 0xFF16B8A6, 0xFF243C64, 0xFF1F3D2B, 0xFF3A2A4A, 0xFFF4F6F8, 0xFFFFFFFF, 0xFFEADFC8)
            val scene = ImageComposeScene(width = 560, height = 1500, density = Density(1f)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column {
                        bgs.forEach { c ->
                            Box(Modifier.fillMaxWidth().height(160.dp).background(Color(c))) {
                                CompanionSpaceView(PixelAvatarKind.BOY, Modifier.fillMaxWidth().height(160.dp))
                            }
                        }
                    }
                }
            }
            scene.render(0)
            File(out, "companion-roaming-win.png").writeBytes(scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
        } catch (_: Throwable) { }
    }
}
