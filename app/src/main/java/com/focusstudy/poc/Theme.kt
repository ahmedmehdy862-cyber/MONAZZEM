package com.focusstudy.poc

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

/**
 * Brand palette used across the app and the launcher icon.
 *
 * The tokens are palette-backed instead of fixed constants: switching between the dark and the
 * light scheme only flips [lightMode], and every screen that reads a token recomposes by itself.
 * That keeps one visual identity in two modes without touching hundreds of call sites.
 */
object FocusColors {
    internal var lightMode by mutableStateOf(false)

    /** Active theme pack (null = classic palette). Set by [FocusTheme] before content composes. */
    internal var pack by mutableStateOf<ThemePack?>(null)

    private fun token(dark: Color, light: Color): Color = if (lightMode) light else dark
    private fun fromPack(pick: (ThemePack) -> Long, dark: Color, light: Color): Color =
        pack?.let { Color(pick(it)) } ?: token(dark, light)

    val Ink get() = fromPack({ it.ink }, Color(0xFF08131F), Color(0xFFF6F9FC))
    val Navy get() = fromPack({ it.navy }, Color(0xFF142B45), Color(0xFFE7EFF7))
    /** Cards turn slightly glassy while a scene shows behind them, so the scene reads through. */
    private fun glass(c: Color): Color = if (ThemePackStore.sceneActive) c.copy(alpha = 0.9f) else c
    val Surface get() = glass(fromPack({ it.surface }, Color(0xFF16283C), Color(0xFFFFFFFF)))
    val SurfaceHigh get() = glass(fromPack({ it.surfaceHigh }, Color(0xFF1E3550), Color(0xFFEDF3F9)))
    val Outline get() = fromPack({ it.outline }, Color(0xFF33506F), Color(0xFFD8E3EE))

    /** Body text: about 15:1 against [Ink] in both modes, well past WCAG AAA. */
    val TextPrimary get() = fromPack({ it.textPrimary }, Color(0xFFF7F8FA), Color(0xFF101F30))

    /** Secondary text, readable at small sizes in both modes. */
    val TextSecondary get() = fromPack({ it.textSecondary }, Color(0xFFC6D5E4), Color(0xFF445E78))

    /** Lowest emphasis, still comfortable against the background. */
    val TextMuted get() = fromPack({ it.textMuted }, Color(0xFF9FB2C6), Color(0xFF566A7D))

    /**
     * «أزرق» هو أزرق ملكي مميز (0xFF2563EB)، لا تركوازي: كان مطابقًا حرفيًا لـ [Teal]
     * (0xFF16B8A6) فعرض منتقي التمييز خيارين متطابقين. القيمة المقترحة أصلًا 0xFF2F6F9E
     * لم تُستخدم لأنها مطابقة حرفيًا لـ [Violet] وكانت ستنقل الازدواج إليه.
     */
    val Blue get() = Color(0xFF2563EB)
    val BlueDeep get() = Color(0xFF0E7C74)
    val Violet get() = Color(0xFF2F6F9E)
    val Teal get() = Color(0xFF16B8A6)
    val Amber get() = Color(0xFFF59E0B)
    val Green get() = Color(0xFF22C55E)
    val Rose get() = Color(0xFFF43F5E)

    val accents get() = listOf(Blue, Violet, Teal, Amber, Green)

    val background get() = if (pack != null) {
        Brush.verticalGradient(listOf(Ink, Navy, Ink))
    } else if (lightMode) {
        Brush.verticalGradient(listOf(Color(0xFFFAFCFE), Color(0xFFEFF5FA), Color(0xFFF7FAFD)))
    } else {
        Brush.verticalGradient(listOf(Ink, Navy, Color(0xFF0D2033)))
    }

    /**
     * Focus card. It stays a deep surface in both modes because the copy on it is white, but the
     * light scheme uses a softer teal-navy pair instead of near-black.
     */
    val hero get() = if (lightMode) {
        Brush.linearGradient(listOf(Color(0xFF12414E), Color(0xFF0E7C74)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF142B45), Color(0xFF0E7C74)))
    }

    // ---- the mark itself, so the logo reads well on both schemes ----------------------------
    /** Tile behind the mark: deep navy at night, a clean ice surface in daylight. */
    val LogoTile get() = if (lightMode) {
        Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE4EEF7)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF1B3350), Color(0xFF0C1B2B)))
    }

    /** Hairline around the light tile so it separates from a white card without a shadow. */
    val LogoRing get() = token(Color(0x00FFFFFF), Color(0xFFCFDEEB))

    /** The left hook: near-white at night, deep ink by day so it never disappears. */
    val LogoInk get() = token(Color(0xFFF7F8FA), Color(0xFF13293E))

    /** Hooks and cube accent: bright teal at night, a deeper teal for daylight contrast. */
    val LogoAccent get() = token(Color(0xFF16B8A6), Color(0xFF0C6E67))

    /** Background glows: vivid at night, quiet enough not to muddy a light page. */
    val glowStrength get() = if (lightMode) 0.10f else 0.22f

    /**
     * Accent colours are tuned for fills, not for small text: lifted towards white on the dark
     * scheme and deepened towards black on the light one, so labels stay readable.
     */
    fun onTint(accent: Color): Color = if (lightMode) lerp(accent, Color.Black, 0.42f) else lerp(accent, Color.White, 0.45f)

    /**
     * Error text/action colour, adaptive to the mode: the dark scheme uses the same rose as
     * [darkScheme]'s error, the light scheme the same deep rose-red as [lightScheme]'s error.
     * Never use a fixed pale pink for «حذف» — it disappears on a white card.
     */
    val Error get() = token(Color(0xFFFF6B81), Color(0xFFC81E43))

    /**
     * Mark (✓) colour on a filled accent circle: dark ink on light fills such as Amber, Green
     * and Teal, white on dark fills such as Blue and Violet. The threshold is 0.30, between
     * Violet's luminance (0.144) and Teal's (0.372): a white ✓ on Amber/Green/Teal fails
     * contrast (2.15–2.49), while dark ink on them is 6.70–7.76. A 0.5 threshold was wrong —
     * Amber (0.439) and Green (0.411) fell below it and got white.
     */
    fun onAccentFill(accent: Color): Color {
        // Pick whichever of ink and white has the higher contrast ratio (WCAG), so no accent
        // lands under the better of the two (Rose: white 3.67, ink 4.54 -> ink).
        val ink = Color(0xFF101F30)
        val l = accent.luminance()
        val withInk = (l + 0.05f) / (ink.luminance() + 0.05f)
        val withWhite = 1.05f / (l + 0.05f)
        return if (withInk >= withWhite) ink else Color.White
    }

    /**
     * A stored subject colour (an arbitrary ARGB int from the database, no palette behind it)
     * mapped to something readable at display time only — the stored value never changes.
     * Mid-tone colours pass through untouched; a near-black value is lifted towards white so
     * it does not vanish on the dark surface, and a near-white value is deepened towards black
     * so it does not vanish on the white surface.
     */
    fun subjectColor(stored: Int): Color {
        val raw = Color(stored)
        return when {
            lightMode && raw.luminance() > 0.72f -> lerp(raw, Color.Black, 0.45f)
            !lightMode && raw.luminance() < 0.22f -> lerp(raw, Color.White, 0.55f)
            else -> raw
        }
    }
}

/**
 * One shared spacing scale so screens stop inventing their own paddings: 20dp at the screen
 * edge and inside cards, 16dp between sections, 12dp between list items, 8dp inside chip
 * rows. Ahmed's standing feedback is "مش مزنوقة" (roomy, not cramped), so the whole app
 * breathes from this scale. Corners stay on the [FocusShapes] scale; [radiusCard] is 20.dp
 * and matches `Shapes.medium` exactly.
 */
object FocusSpacing {
    val screen = 20.dp
    val card = 18.dp
    val section = 16.dp
    val item = 12.dp
    val chip = 8.dp
    val radiusCard = 20.dp
    val radiusChip = 10.dp
    val rowMinHeight = 56.dp
    val progressHeight = 12.dp
}

private fun darkScheme(accent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0E7C74),
    onPrimaryContainer = Color(0xFFE3FFFA),
    secondary = FocusColors.Violet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF142B45),
    onSecondaryContainer = Color(0xFFDCEAF6),
    tertiary = FocusColors.Teal,
    onTertiary = Color(0xFF04211E),
    background = Color(0xFF08131F),
    onBackground = Color(0xFFF7F8FA),
    surface = Color(0xFF16283C),
    onSurface = Color(0xFFF7F8FA),
    surfaceVariant = Color(0xFF1E3550),
    onSurfaceVariant = Color(0xFFC6D5E4),
    outline = Color(0xFF33506F),
    outlineVariant = Color(0xFF33506F),
    error = FocusColors.Rose,
    onError = Color.White
)

private fun lightScheme(accent: Color) = lightColorScheme(
    primary = lerp(accent, Color.Black, 0.35f),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F5F1),
    onPrimaryContainer = Color(0xFF06231F),
    secondary = Color(0xFF2F6F9E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDEEAF5),
    onSecondaryContainer = Color(0xFF0E2233),
    tertiary = Color(0xFF0E7C74),
    onTertiary = Color.White,
    background = Color(0xFFF6F9FC),
    onBackground = Color(0xFF101F30),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF101F30),
    surfaceVariant = Color(0xFFEDF3F9),
    onSurfaceVariant = Color(0xFF445E78),
    outline = Color(0xFFD8E3EE),
    outlineVariant = Color(0xFFD8E3EE),
    error = Color(0xFFC81E43),
    onError = Color.White
)

/** Zian Black (arfonts.net, free for personal and commercial use) — every heading style (headline/title). */
internal val ZianHeading = FontFamily(Font(R.font.zian_black))

/**
 * قرار أحمد (2026-12-05): Noto Kufi Arabic Bold لكل العناوين (SIL OFL 1.1، Google Fonts،
 * ofl/notokufiarabic)، وCairo للنصوص، وRakkas (OFL 1.1، Google Fonts، ofl/rakkas) لعلامة «مُنظِّم»
 * في شاشة الترحيب فقط. الملف ثابت الوزن فنربطه بالوزنين Bold وSemiBold.
 */
internal val NotoKufiHeading = FontFamily(
    Font(R.font.notokufi_bold, FontWeight.Bold),
    Font(R.font.notokufi_bold, FontWeight.SemiBold)
)
internal val RakkasMark = FontFamily(Font(R.font.rakkas_regular))

/**
 * Cairo (SIL Open Font License 1.1, © 2009 The Cairo Project Authors) — the app-wide text
 * face. Static weights downloaded from Google Fonts (fonts.gstatic.com, served from the
 * google/fonts repository, ofl/cairo/OFL.txt): Regular 400, Medium 500, SemiBold 600 and
 * Bold 700, in app/src/main/res/font/cairo_*.ttf. Arabic + Latin coverage was verified
 * (all common Arabic letters and presentation forms present). A copy of the license is
 * bundled in the app at app/src/main/assets/OFL.txt.
 *
 * قاعدة الخطوط (قرار 2026-11-26): زين بلاك لكل أنماط العناوين
 * ([Typography.headlineLarge] و[Typography.headlineMedium] و[Typography.headlineSmall]
 * و[Typography.titleLarge] و[Typography.titleMedium] و[Typography.titleSmall])، وCairo للنصوص والتسميات
 * (body/label) — فالعناوين كلها بهوية واحدة، والنصوص تبقى مقروءة بخط Cairo.
 */
internal val Cairo = FontFamily(
    Font(R.font.cairo_regular, FontWeight.Normal),
    Font(R.font.cairo_medium, FontWeight.Medium),
    Font(R.font.cairo_semibold, FontWeight.SemiBold),
    Font(R.font.cairo_bold, FontWeight.Bold)
)

/**
 * خطاف اختبارات فقط (بند ٣): لقطات مقارنة الخطوط على الواجهة الحقيقية تضبطه من
 * androidTest قبل إطلاق النشاط. يبقى null في الإنتاج فلا يتغير شيء.
 */
internal object FontTestOverrides {
    var heading: FontFamily? = null
    var body: FontFamily? = null
}

private fun focusTypography(): Typography {
    val headingFont = FontTestOverrides.heading ?: NotoKufiHeading
    val bodyFont = FontTestOverrides.body ?: Cairo
    return Typography(
    // Headings use Cairo Bold/SemiBold. Zian Black drew the space glyph at 0.09 em, so words in
    // every title ran together on device ("قبل مانبدأ"); this Compose version has no wordSpacing
    // to correct it and the font licence gives no right to patch the file. [ZianHeading] stays
    // defined for a future wordmark, but no heading style uses it anymore.
    // Letter-spacing 0 and diacritic-safe line-heights.
    headlineLarge = TextStyle(fontFamily = headingFont, fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp, letterSpacing = 0.sp),
    headlineMedium = TextStyle(fontFamily = headingFont, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 38.sp, letterSpacing = 0.sp),
    headlineSmall = TextStyle(fontFamily = headingFont, fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 38.sp, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontFamily = headingFont, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontFamily = headingFont, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp, letterSpacing = 0.sp),
    titleSmall = TextStyle(fontFamily = headingFont, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp, letterSpacing = 0.sp),
    bodyLarge = TextStyle(fontFamily = bodyFont, fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = bodyFont, fontSize = 15.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontFamily = bodyFont, fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontFamily = bodyFont, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp),
    labelMedium = TextStyle(fontFamily = bodyFont, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp),
    labelSmall = TextStyle(fontFamily = bodyFont, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp)
)
}

/**
 * هوية الزوايا لكل ثيم (طبقة الأنماط F): الثيم الكلاسيكي يبقي [FocusShapes] كما
 * هو؛ «زخرفة» يستبدلها بزوايا مشطوفة هندسية، و«واحة» يكبّر نصف القطر 35٪
 * لمظهر ألطف. تمرّ عبر MaterialTheme.shapes فتتبعها البطاقات والأزرار
 * والرقاقات الافتراضية وكل موضع يستخدم shapes مباشرة.
 */
private fun shapesFor(pack: ThemePack?): Shapes {
    if (pack == null || (pack.cornerScale == 1f && !pack.cutCorners)) return FocusShapes
    val k = pack.cornerScale
    return if (pack.cutCorners) Shapes(
        extraSmall = CutCornerShape(7.dp * k),
        small = CutCornerShape(10.dp * k),
        medium = CutCornerShape(14.dp * k),
        large = CutCornerShape(18.dp * k),
        extraLarge = CutCornerShape(20.dp * k)
    ) else Shapes(
        extraSmall = RoundedCornerShape(10.dp * k),
        small = RoundedCornerShape(14.dp * k),
        medium = RoundedCornerShape(20.dp * k),
        large = RoundedCornerShape(26.dp * k),
        extraLarge = RoundedCornerShape(32.dp * k)
    )
}

/** Shared corner scale: cards use [FocusSpacing.radiusCard] (= medium), dialogs use [Shapes.large]. */
internal val FocusShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FocusTheme(
    accent: Color = FocusColors.Blue,
    textScale: Float = 1f,
    dark: Boolean = true,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    ThemePackStore.ensureLoaded(androidx.compose.ui.platform.LocalContext.current)
    val pack = ThemePackStore.current
    if (FocusColors.pack != pack) FocusColors.pack = pack
    // A pack decides light/dark and the accent itself.
    val effDark = pack?.dark ?: dark
    val effAccent = pack?.let { Color(it.accent) } ?: accent
    // Applied before the content composes, so the very first frame already uses the right palette.
    if (FocusColors.lightMode == effDark) FocusColors.lightMode = !effDark
    // (0.35.0) الـ ColorScheme يُبنى مرة واحدة لكل (فاتح/داكن، لون تمييز):
    // كان يُعاد إنشاؤه عند كل إعادة تركيب لـ FocusTheme — بما فيها تغييرات
    // تفضيلات لا علاقة لها بالثيم — فيعيد MaterialTheme تركيب الشجرة كلها.
    val sceneOn = ThemePackStore.sceneActive
    val colorScheme = remember(effDark, effAccent, pack, sceneOn) {
        val base = if (effDark) darkScheme(effAccent) else lightScheme(effAccent)
        if (pack == null) base else base.copy(
            primary = Color(pack.accent),
            background = Color(pack.ink), onBackground = Color(pack.textPrimary),
            surface = Color(pack.surface).copy(alpha = if (sceneOn) 0.9f else 1f), onSurface = Color(pack.textPrimary),
            surfaceVariant = Color(pack.surfaceHigh).copy(alpha = if (sceneOn) 0.9f else 1f), onSurfaceVariant = Color(pack.textSecondary),
            outline = Color(pack.outline), outlineVariant = Color(pack.outline),
            onPrimary = FocusColors.onAccentFill(Color(pack.accent))
        )
    }
    // حدّ أقصى لتكبير الخط يتناسب مع عرض الشاشة: على الشاشة الضيقة مع خط ضخم كانت العناوين تتكسر حرفًا حرفًا.
    val widthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val scaleCap = (widthDp / 360f * 1.35f).coerceIn(1.0f, 1.6f)
    val effectiveFontScale = (density.fontScale * textScale).coerceAtMost(scaleCap)
    CompositionLocalProvider(LocalDensity provides Density(density.density, effectiveFontScale)) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = focusTypography(),
            shapes = remember(pack) { shapesFor(pack) },
        ) {
            CompositionLocalProvider(LocalContentColor provides FocusColors.TextPrimary) {
                content()
            }
        }
    }
}
