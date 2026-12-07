package com.focusstudy.poc

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Draws the character as each place sizes it, at several screen widths, plus the notification icon before/after. */
@RunWith(AndroidJUnit4::class)
class CompanionSizesShotTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun renderSizes() {
        val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        val kind = PixelAvatarKind.BOY
        val places = listOf("assistant header" to 72, "today card" to 62, "assistant row / badge" to 52)
        val widths = listOf(270, 360, 411, 800)
        val newIcon = CompanionNotificationIcon.decode(ctx)!!
        val oldIcon = run {
            // the old rule: fixed 128px square, sprite filling 72%
            val rows = PixelSprites.rows(kind)
            val cell = ((128 * 0.72f) / PixelSprites.HEIGHT).toInt().coerceAtLeast(1)
            val w = PixelSprites.WIDTH * cell; val h = PixelSprites.HEIGHT * cell; val side = maxOf(128, w, h)
            val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp); val p = android.graphics.Paint().apply { isAntiAlias = false }
            rows.forEachIndexed { y, row -> row.forEachIndexed { x, code -> PixelSprites.color(code)?.let {
                p.color = android.graphics.Color.argb(255, (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt())
                c.drawRect(((side - w) / 2 + x * cell).toFloat(), ((side - h) / 2 + y * cell).toFloat(), ((side - w) / 2 + (x + 1) * cell).toFloat(), ((side - h) / 2 + (y + 1) * cell).toFloat(), p) } } }
            bmp
        }
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(Modifier.background(Color(0xFF16283C)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    places.forEach { (name, base) ->
                        Text(name + " (base " + base + "dp)", color = Color.White, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                            widths.forEach { w ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(companionSizeFor(base.dp, w)).background(Color(0xFF1E3550))) {
                                        PixelCompanionView(controller = CompanionController(), kind = kind, modifier = Modifier.size(companionSizeFor(base.dp, w)), animationsEnabled = false)
                                    }
                                    Text("${w}dp wide", color = Color.LightGray, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                    Text("notification icon at 64dp: before ${oldIcon.width}px (left) / after ${newIcon.width}px (right), density ${ctx.resources.displayMetrics.density}", color = Color.White, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        listOf(oldIcon, newIcon).forEach { b ->
                            Image(b.asImageBitmap(), null, Modifier.size(64.dp).background(Color(0xFF2A2A2A)), contentScale = ContentScale.Fit)
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "c-sizes.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        QaExport.exportDir(ctx, dir)
    }
}
