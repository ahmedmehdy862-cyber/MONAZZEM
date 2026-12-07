package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File

/** Draws the tasbeeh ring off-screen at 0, 51, 73 and 100 for the CI artifact. Never fails the suite. */
class TasbeehShotTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun renderRing() {
        val out = File("build/test-results/test").apply { mkdirs() }
        try {
            for (n in listOf(0, 51, 73, 100)) {
                val scene = ImageComposeScene(width = 500, height = 700, density = Density(1.5f)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        MonazzemDesktopTheme(dark = true) {
                            androidx.compose.material3.Surface(Modifier.fillMaxSize()) { Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                TasbeehRing(done = n, total = 100, onTap = {})
                                Text("الحسنات المرجوّة: ${toArabicIndic(TasbeehMath.hasanat(n))}")
                                TasbeehMath.caption(n, 100)?.let { Text(it) }
                            } }
                        }
                    }
                }
                scene.render(0)
                File(out, "tasbeeh-ring-$n.png").writeBytes(scene.render(100_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes)
                scene.close()
            }
        } catch (t: Throwable) {
            File(out, "tasbeeh-error.txt").writeText(t.toString() + "\n" + t.stackTraceToString().take(2000))
        }
    }
}
