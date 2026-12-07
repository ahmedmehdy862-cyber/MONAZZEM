package com.focusstudy.poc

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** Renders the wird settings card (auto switch, target date, streak) for review. */
@RunWith(AndroidJUnit4::class)
class WirdShotTest {
    @get:Rule val screenRec = ScreenRecRule()
    @get:Rule val rule = createComposeRule()

    @Test
    fun renderWirdPlanCard() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        val db = StudyDb.get(ctx)
        val today = LocalDate.now()
        for (i in 1..3) db.logWird(today.minusDays(i.toLong()).toString(), 2, "البقرة")
        WirdPlanPrefs.setTargetDate(ctx, today.plusDays(90))
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Surface(color = Color(0xFF16283C), contentColor = Color.White) {
                    Box(Modifier.fillMaxWidth().padding(16.dp)) { WirdPlanCard(ctx) }
                }
            }
        }
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "wird-plan-card.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        QaExport.exportDir(ctx, dir)
    }
}
