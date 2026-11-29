package com.focusstudy.poc

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Unit tests for the drawn adhan skies (AdhanSky.kt) — including the contrast
 * proof Ahmed required (2026-11-29 12:31): every text on the alert card and on
 * the welcome screen must meet WCAG AA (4.5:1 for normal text) in both themes,
 * computed from the real colours, not judged by eye. The stop button must be
 * the strongest action on the card.
 *
 * Pure JVM tests (no emulator): the ratios come from the same colour tokens
 * the screens render with, so a failing ratio here is a failing screen.
 */
class AdhanSkyTest {

    @After
    fun restoreTheme() {
        FocusColors.lightMode = false
    }

    // ---- WCAG 2.1 contrast helpers ----

    private fun linear(c: Float): Double =
        if (c <= 0.03928f) c / 12.92 else ((c + 0.055f) / 1.055f).toDouble().pow(2.4)

    private fun luminance(color: Color): Double =
        0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)

    private fun ratio(fg: Color, bg: Color): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        val (hi, lo) = if (l1 >= l2) l1 to l2 else l2 to l1
        return (hi + 0.05) / (lo + 0.05)
    }

    /** fg drawn over bg with fg's alpha (source-over compositing). */
    private fun over(fg: Color, bg: Color): Color {
        val a = fg.alpha
        return Color(
            red = fg.red * a + bg.red * (1f - a),
            green = fg.green * a + bg.green * (1f - a),
            blue = fg.blue * a + bg.blue * (1f - a),
            alpha = 1f
        )
    }

    private fun assertContrastAtLeast(what: String, fg: Color, bg: Color, min: Double) {
        val r = ratio(fg, bg)
        assertTrue("$what: contrast %.2f < %.1f".format(r, min), r >= min)
    }

    private val allVariants = listOf(
        PrayerSkyVariant.FAJR,
        PrayerSkyVariant.DHUHR,
        PrayerSkyVariant.ASR,
        PrayerSkyVariant.MAGHRIB,
        PrayerSkyVariant.ISHA,
        PrayerSkyVariant.WELCOME
    )

    // ---- Variant mapping ----

    @Test
    fun fromKeyMapsAllFivePrayerKeys() {
        assertEquals(PrayerSkyVariant.FAJR, PrayerSkyVariant.fromKey("fajr"))
        assertEquals(PrayerSkyVariant.DHUHR, PrayerSkyVariant.fromKey("dhuhr"))
        assertEquals(PrayerSkyVariant.ASR, PrayerSkyVariant.fromKey("asr"))
        assertEquals(PrayerSkyVariant.MAGHRIB, PrayerSkyVariant.fromKey("maghrib"))
        assertEquals(PrayerSkyVariant.ISHA, PrayerSkyVariant.fromKey("isha"))
    }

    @Test
    fun fromKeyFallsBackToFajrForUnknownKeys() {
        assertEquals(PrayerSkyVariant.FAJR, PrayerSkyVariant.fromKey("unknown"))
        assertEquals(PrayerSkyVariant.FAJR, PrayerSkyVariant.fromKey(""))
        assertEquals(PrayerSkyVariant.FAJR, PrayerSkyVariant.fromKey(null))
    }

    @Test
    fun palettesAreDistinctAcrossVariants() {
        for (light in listOf(true, false)) {
            val tops = allVariants.map { paletteFor(it, light).top }
            assertEquals("duplicate sky tops (light=$light)", tops.size, tops.distinct().size)
        }
    }

    @Test
    fun silhouetteIsDarkerThanHorizonInEveryVariant() {
        for (light in listOf(true, false)) {
            for (variant in allVariants) {
                val p = paletteFor(variant, light)
                assertTrue(
                    "$variant light=$light: silhouette not darker than horizon",
                    luminance(p.silhouette) < luminance(p.horizon)
                )
            }
        }
    }

    // ---- Contrast proof (WCAG AA 4.5:1, both themes) ----

    /** The stop button colour as rendered (see PrayerAlertActivity): Error in light mode, darkened rose in dark mode. */
    private fun stopButtonColor(light: Boolean): Color =
        if (light) FocusColors.Error else lerp(FocusColors.Rose, Color.Black, 0.25f)

    @Test
    fun cardTextContrastMeetsWcagAaInBothThemes() {
        for (light in listOf(true, false)) {
            FocusColors.lightMode = light
            val card = FocusColors.SurfaceHigh
            assertContrastAtLeast("TextPrimary on card (light=$light)", FocusColors.TextPrimary, card, 4.5)
            assertContrastAtLeast("TextSecondary on card (light=$light)", FocusColors.TextSecondary, card, 4.5)
            assertContrastAtLeast("onTint(Blue) on card (light=$light)", FocusColors.onTint(FocusColors.Blue), card, 4.5)
            assertContrastAtLeast("onTint(Teal) on card (light=$light)", FocusColors.onTint(FocusColors.Teal), card, 4.5)
            // Stop button: white label on its container — the most prominent action.
            assertContrastAtLeast("white on stop button (light=$light)", Color.White, stopButtonColor(light), 4.5)
        }
    }

    @Test
    fun welcomeTextContrastMeetsWcagAaInBothThemes() {
        for (light in listOf(true, false)) {
            FocusColors.lightMode = light
            val palette = paletteFor(PrayerSkyVariant.WELCOME, light)
            // Header texts sit over the veiled sky top; the back action over the veiled silhouette.
            val veiledTop = over(FocusColors.Surface.copy(alpha = WELCOME_VEIL_TOP_ALPHA), palette.top)
            val veiledBottom = over(FocusColors.Surface.copy(alpha = WELCOME_VEIL_BOTTOM_ALPHA), palette.silhouette)
            assertContrastAtLeast("welcome TextPrimary on veiled sky (light=$light)", FocusColors.TextPrimary, veiledTop, 4.5)
            assertContrastAtLeast("welcome TextSecondary on veiled sky (light=$light)", FocusColors.TextSecondary, veiledTop, 4.5)
            assertContrastAtLeast("welcome onTint(Blue) on veiled sky (light=$light)", FocusColors.onTint(FocusColors.Blue), veiledTop, 4.5)
            assertContrastAtLeast("welcome «رجوع» onTint(Blue) on veiled silhouette (light=$light)", FocusColors.onTint(FocusColors.Blue), veiledBottom, 4.5)
            // Primary action button: white label on the scheme primary.
            val primary = if (light) lerp(FocusColors.Blue, Color.Black, 0.35f) else FocusColors.Blue
            assertContrastAtLeast("welcome white on primary button (light=$light)", Color.White, primary, 4.5)
        }
    }
}
