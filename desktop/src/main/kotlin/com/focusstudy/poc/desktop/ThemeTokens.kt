package com.focusstudy.poc.desktop

import androidx.compose.ui.graphics.Color
import kotlin.math.pow

/**
 * Unified design tokens — v36 Phase 2.
 *
 * One token set for the in-app Dashboard, the Android Glance widgets and the
 * Windows floating widgets (registry-contract.md §Theme tokens). The hex
 * values are the same palette [FocusColors] already uses, so the in-app theme
 * and the widget theme never drift apart. A token is a plain ARGB [Long]:
 * the desktop side reads the same numbers without any Android type.
 *
 * Themes (prompt §7): Light, Dark, System, Custom, Minimal, Rounded,
 * Gradient, Soft Glass. Light/Dark/System pick the palette; Minimal /
 * Rounded / Gradient / Soft Glass are style variants on top of the
 * system-resolved palette; Custom applies the user's stored overrides.
 *
 * Arabic-only labels (D-1). No English strings are added anywhere here.
 */
enum class PersonalizationTheme(val key: String, val label: String) {
    LIGHT("light", "فاتح"),
    DARK("dark", "داكن"),
    SYSTEM("system", "حسب النظام"),
    CUSTOM("custom", "مخصّص"),
    MINIMAL("minimal", "بسيط"),
    ROUNDED("rounded", "مستدير"),
    GRADIENT("gradient", "متدرّج"),
    SOFT_GLASS("soft_glass", "زجاجي ناعم");

    companion object {
        fun from(key: String?): PersonalizationTheme =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class CardStyle(val key: String, val label: String) {
    FLAT("flat", "مسطّح"),
    ELEVATED("elevated", "مرتفع"),
    OUTLINED("outlined", "بحدود"),
    GLASS("glass", "زجاجي"),
    GRADIENT("gradient", "متدرّج");

    companion object {
        fun from(key: String?): CardStyle = entries.firstOrNull { it.key == key } ?: ELEVATED
    }
}

enum class ContentDensity(val key: String, val label: String) {
    COMPACT("compact", "مضغوط"),
    COMFORTABLE("comfortable", "مريح"),
    SPACIOUS("spacious", "واسع");

    companion object {
        fun from(key: String?): ContentDensity =
            entries.firstOrNull { it.key == key } ?: COMFORTABLE
    }
}

/** Persisted theme choices (one row in `theme_settings`, DB v19). Null = use the theme default. */
data class ThemeSettings(
    val themeKey: String = PersonalizationTheme.SYSTEM.key,
    /** Explicit light/dark for style themes; null = follow the system. */
    val darkOverride: Boolean? = null,
    val accentArgb: Long? = null,
    val backgroundArgb: Long? = null,
    val cardArgb: Long? = null,
    val primaryArgb: Long? = null,
    val textArgb: Long? = null,
    val cornerRadiusDp: Float? = null,
    val cardStyleKey: String? = null,
    val spacingDp: Float? = null,
    val fontScale: Float? = null,
    val densityKey: String? = null
) {
    val theme: PersonalizationTheme get() = PersonalizationTheme.from(themeKey)
    val cardStyle: CardStyle get() = CardStyle.from(cardStyleKey)
    val density: ContentDensity get() = ContentDensity.from(densityKey)
}

/** Resolved tokens for one (theme, dark) combination. All colours are ARGB Longs. */
data class DesignTokens(
    val backgroundArgb: Long,
    val surfaceArgb: Long,
    val cardArgb: Long,
    val primaryArgb: Long,
    val onPrimaryArgb: Long,
    val textPrimaryArgb: Long,
    val textSecondaryArgb: Long,
    val textMutedArgb: Long,
    val outlineArgb: Long,
    val accentArgb: Long,
    val errorArgb: Long,
    val successArgb: Long,
    val cardRadiusDp: Float,
    val chipRadiusDp: Float,
    val spacingScreenDp: Float,
    val spacingCardDp: Float,
    val spacingSectionDp: Float,
    val spacingItemDp: Float,
    val headlineSp: Float,
    val titleSp: Float,
    val bodySp: Float,
    val labelSp: Float,
    val captionSp: Float,
    val fontScale: Float,
    val cardStyle: CardStyle,
    val density: ContentDensity,
    val gradient: Boolean,
    val glass: Boolean
) {
    /** WCAG AA for body text: primary and secondary text must reach 4.5:1 on the background. */
    fun isTextReadable(): Boolean =
        contrastRatio(textPrimaryArgb, backgroundArgb) >= 4.5 &&
            contrastRatio(textSecondaryArgb, backgroundArgb) >= 4.5

    // ---- Compose bridge (the Longs above are the portable form; both
    // Android Compose and desktop Compose Multiplatform provide this Color type) ----
    fun backgroundColor(): Color = Color(backgroundArgb)
    fun surfaceColor(): Color = Color(surfaceArgb)
    fun cardColor(): Color = Color(cardArgb)
    fun primaryColor(): Color = Color(primaryArgb)
    fun textPrimaryColor(): Color = Color(textPrimaryArgb)
    fun accentColor(): Color = Color(accentArgb)
}

/** WCAG relative-luminance contrast ratio between two ARGB colours. */
fun contrastRatio(foregroundArgb: Long, backgroundArgb: Long): Double {
    fun channel(value: Int): Double {
        val s = value / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    fun luminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF).toInt()
        val g = ((argb shr 8) and 0xFF).toInt()
        val b = (argb and 0xFF).toInt()
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }
    val light = luminance(foregroundArgb)
    val dark = luminance(backgroundArgb)
    val (hi, lo) = if (light >= dark) light to dark else dark to light
    return (hi + 0.05) / (lo + 0.05)
}

object ThemeTokens {
    // Palette — the same values as FocusColors (Theme.kt), so nothing drifts.
    private const val TEAL = 0xFF16B8A6L
    private const val BLUE = 0xFF2563EBL
    private const val GREEN = 0xFF22C55EL

    /** Is this theme dark, given the device's system mode? */
    fun resolveDark(theme: PersonalizationTheme, systemDark: Boolean, settings: ThemeSettings): Boolean =
        when (theme) {
            PersonalizationTheme.LIGHT -> false
            PersonalizationTheme.DARK -> true
            else -> settings.darkOverride ?: systemDark
        }

    fun tokens(
        theme: PersonalizationTheme,
        systemDark: Boolean,
        settings: ThemeSettings = ThemeSettings()
    ): DesignTokens {
        val dark = resolveDark(theme, systemDark, settings)
        // Base palette per mode (FocusColors values).
        var background = if (dark) 0xFF08131FL else 0xFFF6F9FCL
        val surface = if (dark) 0xFF16283CL else 0xFFFFFFFFL
        var card = surface
        var primary = if (dark) TEAL else 0xFF0E7C74L
        val onPrimary = 0xFFFFFFFFL
        var textPrimary = if (dark) 0xFFF7F8FAL else 0xFF101F30L
        val textSecondary = if (dark) 0xFFC6D5E4L else 0xFF445E78L
        // WCAG AA (قرار 2026-11-30 12:43): نص خافت فاتح #5A6E81 بدل
        // #5D7285 — صار 4.99:1 على خلفية فاتحة و5.27:1 على بطاقة بيضاء.
        val textMuted = if (dark) 0xFF9FB2C6L else 0xFF5A6E81L
        val outline = if (dark) 0xFF33506FL else 0xFFD8E3EEL
        var accent = TEAL
        // WCAG AA (قرار 2026-11-30 12:43): خطأ الداكن #FF6B81 بدل
        // #F43F5E (كان 4.08:1 على بطاقة داكنة) — صار 5.47:1.
        val error = if (dark) 0xFFFF6B81L else 0xFFC81E43L
        val success = GREEN
        var cardRadius = 20f
        var chipRadius = 10f
        var spacingScreen = 16f
        val spacingCard = 16f
        val spacingSection = 12f
        val spacingItem = 10f
        var fontScale = 1f
        var cardStyle = CardStyle.ELEVATED
        var density = ContentDensity.COMFORTABLE
        var gradient = false
        var glass = false

        when (theme) {
            PersonalizationTheme.MINIMAL -> {
                cardRadius = 8f
                chipRadius = 6f
                cardStyle = CardStyle.FLAT
                accent = if (dark) 0xFF2F6F9EL else BLUE
            }
            PersonalizationTheme.ROUNDED -> {
                cardRadius = 28f
                chipRadius = 20f
            }
            PersonalizationTheme.GRADIENT -> {
                gradient = true
                cardStyle = CardStyle.GRADIENT
            }
            PersonalizationTheme.SOFT_GLASS -> {
                glass = true
                cardStyle = CardStyle.GLASS
                card = if (dark) 0xE616283CL else 0xE6FFFFFFL
            }
            PersonalizationTheme.CUSTOM -> {
                settings.accentArgb?.let { accent = it }
                settings.backgroundArgb?.let { background = it }
                settings.cardArgb?.let { card = it }
                settings.primaryArgb?.let { primary = it }
                settings.textArgb?.let { textPrimary = it }
                settings.cornerRadiusDp?.let { cardRadius = it.coerceIn(0f, 32f) }
                settings.cardStyleKey?.let { cardStyle = CardStyle.from(it) }
                settings.spacingDp?.let { spacingScreen = it.coerceIn(8f, 32f) }
                settings.fontScale?.let { fontScale = it.coerceIn(0.9f, 1.2f) }
                settings.densityKey?.let { density = ContentDensity.from(it) }
            }
            else -> Unit
        }
        // Density scales the gaps, never the text (text stays readable).
        val densityFactor = when (density) {
            ContentDensity.COMPACT -> 0.75f
            ContentDensity.COMFORTABLE -> 1f
            ContentDensity.SPACIOUS -> 1.25f
        }
        return DesignTokens(
            backgroundArgb = background, surfaceArgb = surface, cardArgb = card,
            primaryArgb = primary, onPrimaryArgb = onPrimary,
            textPrimaryArgb = textPrimary, textSecondaryArgb = textSecondary,
            textMutedArgb = textMuted, outlineArgb = outline, accentArgb = accent,
            errorArgb = error, successArgb = success,
            cardRadiusDp = cardRadius, chipRadiusDp = chipRadius,
            spacingScreenDp = spacingScreen,
            spacingCardDp = spacingCard * densityFactor,
            spacingSectionDp = spacingSection * densityFactor,
            spacingItemDp = spacingItem * densityFactor,
            headlineSp = 32f, titleSp = 22f, bodySp = 16f, labelSp = 15f, captionSp = 12.5f,
            fontScale = fontScale, cardStyle = cardStyle, density = density,
            gradient = gradient, glass = glass
        )
    }

    /** All eight themes resolve to readable tokens in both system modes. */
    fun allThemesReadable(systemDark: Boolean): Boolean =
        PersonalizationTheme.entries.all { tokens(it, systemDark).isTextReadable() }
}
