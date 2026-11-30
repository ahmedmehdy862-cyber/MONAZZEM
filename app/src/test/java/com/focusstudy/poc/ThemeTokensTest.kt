package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unified design-token tests — every theme must stay readable (WCAG AA, 4.5:1). */
class ThemeTokensTest {

    @Test
    fun allEightThemesAreReadableInBothModes() {
        assertEquals(8, PersonalizationTheme.entries.size)
        assertTrue(ThemeTokens.allThemesReadable(systemDark = true))
        assertTrue(ThemeTokens.allThemesReadable(systemDark = false))
        PersonalizationTheme.entries.forEach { theme ->
            assertTrue("$theme dark", ThemeTokens.tokens(theme, true).isTextReadable())
            assertTrue("$theme light", ThemeTokens.tokens(theme, false).isTextReadable())
        }
    }

    @Test
    fun lightDarkSystemResolveAsExpected() {
        assertFalse(ThemeTokens.resolveDark(PersonalizationTheme.LIGHT, true, ThemeSettings()))
        assertTrue(ThemeTokens.resolveDark(PersonalizationTheme.DARK, false, ThemeSettings()))
        assertTrue(ThemeTokens.resolveDark(PersonalizationTheme.SYSTEM, true, ThemeSettings()))
        assertFalse(ThemeTokens.resolveDark(PersonalizationTheme.SYSTEM, false, ThemeSettings()))
        // An explicit override wins over the system for style themes.
        assertTrue(
            ThemeTokens.resolveDark(
                PersonalizationTheme.MINIMAL, false,
                ThemeSettings(darkOverride = true)
            )
        )
    }

    @Test
    fun styleThemesChangeShapeNotReadability() {
        assertEquals(8f, ThemeTokens.tokens(PersonalizationTheme.MINIMAL, false).cardRadiusDp, 0.001f)
        assertEquals(CardStyle.FLAT, ThemeTokens.tokens(PersonalizationTheme.MINIMAL, false).cardStyle)
        assertEquals(28f, ThemeTokens.tokens(PersonalizationTheme.ROUNDED, false).cardRadiusDp, 0.001f)
        assertTrue(ThemeTokens.tokens(PersonalizationTheme.GRADIENT, false).gradient)
        assertEquals(CardStyle.GRADIENT, ThemeTokens.tokens(PersonalizationTheme.GRADIENT, false).cardStyle)
        assertTrue(ThemeTokens.tokens(PersonalizationTheme.SOFT_GLASS, false).glass)
        assertEquals(CardStyle.GLASS, ThemeTokens.tokens(PersonalizationTheme.SOFT_GLASS, false).cardStyle)
    }

    @Test
    fun customThemeAppliesOverridesAndClamps() {
        val tokens = ThemeTokens.tokens(
            PersonalizationTheme.CUSTOM, false,
            ThemeSettings(
                accentArgb = 0xFF123456L,
                cornerRadiusDp = 99f,
                fontScale = 5f,
                spacingDp = 1f
            )
        )
        assertEquals(0xFF123456L, tokens.accentArgb)
        assertEquals(32f, tokens.cardRadiusDp, 0.001f)
        assertEquals(1.2f, tokens.fontScale, 0.001f)
        assertEquals(8f, tokens.spacingScreenDp, 0.001f)
        assertTrue(tokens.isTextReadable())
    }

    @Test
    fun contrastRatioMatchesWcag() {
        assertEquals(21.0, contrastRatio(0xFFFFFFFFL, 0xFF000000L), 0.01)
        assertEquals(1.0, contrastRatio(0xFF123456L, 0xFF123456L), 0.001)
        assertTrue(contrastRatio(0xFFF7F8FAL, 0xFF08131FL) >= 4.5)
        assertTrue(contrastRatio(0xFF101F30L, 0xFFF6F9FCL) >= 4.5)
    }

    /**
     * WCAG AA gate, decided 2026-11-30 12:43 (Ahmed's delegation «افعل الأفضل»):
     * Dark Error lightened to #FF6B81 (was 4.08:1 on the dark surface) and Light
     * TextMuted darkened to #5A6E81 (was 4.46:1 on light SurfaceHigh). Both must
     * stay ≥ 4.5:1 on every surface they can sit on — background, surface, card,
     * plus the worst cases (dark SurfaceHigh 0xFF1E3550, light Navy 0xFFE7EFF7).
     */
    @Test
    fun errorAndMutedReachAaOnEverySurface() {
        PersonalizationTheme.entries.forEach { theme ->
            val dark = ThemeTokens.tokens(theme, true)
            listOf(dark.backgroundArgb, dark.surfaceArgb, dark.cardArgb).forEach { bg ->
                assertTrue("$theme dark error vs ${bg.toString(16)}", contrastRatio(dark.errorArgb, bg) >= 4.5)
            }
            assertTrue("dark error vs SurfaceHigh", contrastRatio(dark.errorArgb, 0xFF1E3550L) >= 4.5)
            val light = ThemeTokens.tokens(theme, false)
            listOf(light.backgroundArgb, light.surfaceArgb, light.cardArgb).forEach { bg ->
                assertTrue("$theme light muted vs ${bg.toString(16)}", contrastRatio(light.textMutedArgb, bg) >= 4.5)
            }
            assertTrue("light muted vs Navy", contrastRatio(light.textMutedArgb, 0xFFE7EFF7L) >= 4.5)
        }
        assertEquals(0xFFFF6B81L, ThemeTokens.tokens(PersonalizationTheme.SYSTEM, true).errorArgb)
        assertEquals(0xFF5A6E81L, ThemeTokens.tokens(PersonalizationTheme.SYSTEM, false).textMutedArgb)
    }

    @Test
    fun fontSizesStayWithinReadableBounds() {
        val tokens = ThemeTokens.tokens(PersonalizationTheme.SYSTEM, false)
        assertEquals(32f, tokens.headlineSp, 0.001f)
        assertEquals(22f, tokens.titleSp, 0.001f)
        assertEquals(16f, tokens.bodySp, 0.001f)
        assertEquals(15f, tokens.labelSp, 0.001f)
        assertEquals(12.5f, tokens.captionSp, 0.001f)
        assertEquals(1f, tokens.fontScale, 0.001f)
    }

    @Test
    fun unknownThemeKeyFallsBackToSystem() {
        assertEquals(PersonalizationTheme.SYSTEM, PersonalizationTheme.from("no-such-theme"))
        assertEquals(PersonalizationTheme.SYSTEM, PersonalizationTheme.from(null))
        assertEquals(CardStyle.ELEVATED, CardStyle.from("nope"))
        assertEquals(ContentDensity.COMFORTABLE, ContentDensity.from(null))
    }
}
