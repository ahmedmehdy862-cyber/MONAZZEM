package com.focusstudy.poc

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Renders every tour step card (text layout only; no spotlight) for review. */
@RunWith(AndroidJUnit4::class)
class TourShotTest {
    @get:Rule val screenRec = ScreenRecRule()
    @get:Rule val rule = createComposeRule()

    @Test
    fun renderTourSteps() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        var idx by mutableIntStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(Modifier.fillMaxSize().background(Color(0xFF0F1D2E))) {
                    androidx.compose.runtime.key(idx) {
                        GuidedTourOverlay(TourTargets(), onNavigate = {}, onFinish = {}, startIndex = idx)
                    }
                }
            }
        }
        for (i in GUIDED_TOUR_STEPS.indices) {
            idx = i
            rule.waitForIdle()
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            File(dir, "tour-%02d.png".format(i + 1)).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        QaExport.exportDir(ctx, dir)
    }
}
