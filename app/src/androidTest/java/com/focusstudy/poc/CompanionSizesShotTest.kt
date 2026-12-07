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
        val bgs = listOf("dark" to Color(0xFF1E3550), "dark slate" to Color(0xFF2A2F3A), "light" to Color(0xFFF4F6F8), "white card" to Color.White)
        val noPlate = CompanionNotificationIcon.decode(ctx, plate = false)!!
        val withPlate = CompanionNotificationIcon.decode(ctx)!!
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(Modifier.background(Color(0xFF888888)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    places.forEach { (name, base) ->
                        Text("$name (base ${base}dp): before / after on each background", color = Color.White, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            bgs.forEach { (_, bg) ->
                                listOf(false, true).forEach { p ->
                                    Box(Modifier.size(companionSizeFor(base.dp, 360)).background(bg)) {
                                        PixelCompanionView(controller = CompanionController(), kind = kind, modifier = Modifier.size(companionSizeFor(base.dp, 360)), animationsEnabled = false, plate = p)
                                    }
                                }
                            }
                        }
                    }
                    Text("notification icon ${withPlate.width}px: before / after on dark and light shade", color = Color.White, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(Color(0xFF2A2A2A), Color(0xFFFAFAFA)).forEach { bg ->
                            listOf(noPlate, withPlate).forEach { b ->
                                Image(b.asImageBitmap(), null, Modifier.size(64.dp).background(bg), contentScale = ContentScale.Fit)
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "c-contrast.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        QaExport.exportDir(ctx, dir)
    }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Test
    fun renderRoaming() {
        val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        val bgs = listOf(
            Color(0xFF0F1D2E), Color(0xFF2A2F3A), Color(0xFF16B8A6), Color(0xFF243C64), Color(0xFF1F3D2B),
            Color(0xFF3A2A4A), Color(0xFFF4F6F8), Color(0xFFFFFFFF), Color(0xFFEADFC8), Color(0xFFBFE3DC)
        )
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                androidx.compose.foundation.layout.FlowRow(Modifier.background(Color(0xFF888888)).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PixelAvatarKind.BOY, PixelAvatarKind.GIRL).forEach { k ->
                        bgs.forEach { bg ->
                            Box(Modifier.size(width = 170.dp, height = 110.dp).background(bg)) {
                                CompanionSpaceView(controller = CompanionController(), kind = k, modifier = Modifier.size(width = 170.dp, height = 110.dp), animationsEnabled = false)
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "c-roaming.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        QaExport.exportDir(ctx, dir)
    }
}
