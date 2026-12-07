package com.focusstudy.poc

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** يرسم عدّاد المسبحة الدائري مباشرة (بلا إقلاع التطبيق) عند 0 و51 و73 و100، ويتأكد أن الضغط يعدّ. */
@RunWith(AndroidJUnit4::class)
class TasbeehRingShotTest {
    @get:Rule val screenRec = ScreenRecRule()
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun renderStatesAndCountTaps() {
        val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        var taps = 0
        var n by androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(
                    Modifier.fillMaxSize().background(Color(0xFF0F1D2E)).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TasbeehRing(done = n, total = 100, onTap = { taps++ })
                    Text("الحسنات المرجوّة: ${QuranData.arabicDigits(TasbeehMath.hasanat(n))}", color = Color(0xFFE6B450))
                    TasbeehMath.caption(n, 100)?.let { Text(it, color = Color(0xFFC6D5E4)) }
                }
            }
        }
        for (k in listOf(0, 51, 73, 100)) {
            n = k
            rule.waitForIdle()
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            File(dir, "t-ring-$k.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        rule.onNodeWithText("من ١٠٠").performClick()
        assertEquals("a tap on the ring reaches onTap", 1, taps)
        QaExport.exportDir(ctx, dir)
    }
}
