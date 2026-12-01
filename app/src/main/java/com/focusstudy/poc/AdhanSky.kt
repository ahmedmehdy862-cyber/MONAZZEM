package com.focusstudy.poc

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.min
import kotlin.random.Random

/**
 * Drawn sky scenes (mosque silhouette + sky) for the full-screen adhan alert and the
 * welcome screen. Everything is drawn with Canvas paths — no photos, no network, no
 * extra APK weight — so the scenes work offline and look the same on every device.
 *
 * The adhan scene is one fixed scene per prayer (the sky changes, the mosque stays):
 * Fajr = soft dawn, Dhuhr = bright day, Asr = golden afternoon, Maghrib = deep sunset,
 * Isha = night with stars and crescent. The scene is the same in the light and dark
 * themes — it is a scene, not a theme colour — and every text and button sits on the
 * opaque card, so contrast never depends on the sky behind it.
 *
 * All geometry is fractional (fractions of the canvas size), so the scene scales to any
 * phone size and orientation without distortion: the mosque always sits at the bottom,
 * the sun/moon keep their relative place, and nothing scrolls horizontally.
 */
enum class PrayerSkyVariant {
    FAJR, DHUHR, ASR, MAGHRIB, ISHA, WELCOME;

    companion object {
        fun fromKey(key: String?): PrayerSkyVariant = when (key) {
            "fajr" -> FAJR
            "dhuhr" -> DHUHR
            "asr" -> ASR
            "maghrib" -> MAGHRIB
            "isha" -> ISHA
            else -> FAJR
        }
    }
}

/** Everything one sky variant needs: gradient stops, celestial body, stars, silhouette. */
internal data class SkyPalette(
    val top: Color,
    val mid: Color,
    val low: Color,
    val horizon: Color,
    /** Null = no sun (night). Position/radius are fractions of the canvas. */
    val sunX: Float?,
    val sunY: Float?,
    val sunRadius: Float,
    val sunColor: Color,
    val moon: Boolean,
    /** 0 = no stars, 1 = full star field. */
    val starStrength: Float,
    /** 0 = no clouds, 1 = full clouds. */
    val cloudStrength: Float,
    val silhouette: Color,
    /** 0 = windows dark, 1 = windows fully lit warm gold. */
    val windowGlow: Float
)

internal fun paletteFor(variant: PrayerSkyVariant, light: Boolean): SkyPalette = when (variant) {
    PrayerSkyVariant.FAJR -> SkyPalette(
        top = Color(0xFF3B2E63), mid = Color(0xFF7A4E8C), low = Color(0xFFE08A6B),
        horizon = Color(0xFFF7C873),
        sunX = 0.70f, sunY = 0.60f, sunRadius = 0.050f, sunColor = Color(0xFFFFD9A0),
        moon = false, starStrength = 0.35f, cloudStrength = 0.25f,
        silhouette = Color(0xFF241F3D), windowGlow = 0.80f
    )
    PrayerSkyVariant.DHUHR -> SkyPalette(
        top = Color(0xFF2B7CC4), mid = Color(0xFF6FB8E8), low = Color(0xFFA8D8F2),
        horizon = Color(0xFFD8F0FC),
        sunX = 0.76f, sunY = 0.16f, sunRadius = 0.055f, sunColor = Color(0xFFFFF3C4),
        moon = false, starStrength = 0f, cloudStrength = 1f,
        silhouette = Color(0xFF17506E), windowGlow = 0f
    )
    PrayerSkyVariant.ASR -> SkyPalette(
        top = Color(0xFF3E6B8E), mid = Color(0xFFE8A94C), low = Color(0xFFF2C96B),
        horizon = Color(0xFFF7D774),
        sunX = 0.24f, sunY = 0.30f, sunRadius = 0.050f, sunColor = Color(0xFFFFDF8A),
        moon = false, starStrength = 0f, cloudStrength = 0.7f,
        silhouette = Color(0xFF4A3220), windowGlow = 0.45f
    )
    PrayerSkyVariant.MAGHRIB -> SkyPalette(
        top = Color(0xFF241547), mid = Color(0xFF8E2F5C), low = Color(0xFFE8634A),
        horizon = Color(0xFFFFB25E),
        sunX = 0.50f, sunY = 0.585f, sunRadius = 0.062f, sunColor = Color(0xFFFFC46B),
        moon = false, starStrength = 0.25f, cloudStrength = 0.3f,
        silhouette = Color(0xFF1B1033), windowGlow = 0.90f
    )
    PrayerSkyVariant.ISHA -> SkyPalette(
        top = Color(0xFF040B1C), mid = Color(0xFF0B1F3F), low = Color(0xFF12294D),
        horizon = Color(0xFF1B3A66),
        sunX = null, sunY = null, sunRadius = 0f, sunColor = Color.Transparent,
        moon = true, starStrength = 1f, cloudStrength = 0f,
        silhouette = Color(0xFF030914), windowGlow = 0.90f
    )
    PrayerSkyVariant.WELCOME -> if (light) {
        SkyPalette(
            top = Color(0xFFA9C2DE), mid = Color(0xFFCDBCE0), low = Color(0xFFE8C49A),
            horizon = Color(0xFFF3C98D),
            sunX = 0.72f, sunY = 0.55f, sunRadius = 0.045f, sunColor = Color(0xFFFFE3AE),
            moon = false, starStrength = 0f, cloudStrength = 0.4f,
            silhouette = Color(0xFF46587A), windowGlow = 0.35f
        )
    } else {
        SkyPalette(
            top = Color(0xFF16233F), mid = Color(0xFF3E3263), low = Color(0xFF8A5570),
            horizon = Color(0xFFC97A54),
            sunX = null, sunY = null, sunRadius = 0f, sunColor = Color.Transparent,
            moon = true, starStrength = 0.5f, cloudStrength = 0.2f,
            silhouette = Color(0xFF0C1424), windowGlow = 0.55f
        )
    }
}

private data class Star(val x: Float, val y: Float, val radiusFrac: Float, val alpha: Float)

/** Fixed-seed stars: the same sky on every launch and every recomposition. */
private fun generateStars(): List<Star> {
    val random = Random(11)
    return List(46) {
        Star(
            x = 0.04f + random.nextFloat() * 0.92f,
            y = 0.03f + random.nextFloat() * 0.50f,
            radiusFrac = 0.0012f + random.nextFloat() * 0.0018f,
            alpha = 0.35f + random.nextFloat() * 0.60f
        )
    }
}

/**
 * The drawn mosque + sky scene. [variant] picks the sky; the mosque silhouette (domes +
 * minarets, lit arched windows at dusk and night) is the same shape in every variant.
 */
@Composable
fun AdhanSkyBackground(variant: PrayerSkyVariant, modifier: Modifier = Modifier) {
    val light = FocusColors.lightMode
    val palette = remember(variant, light) { paletteFor(variant, light) }
    val stars = remember(variant) { generateStars() }
    Canvas(modifier = modifier.fillMaxSize()) {
        drawSky(palette, stars)
    }
}

/**
 * Renders the same sky scene to a bitmap, so the adhan notification can carry the art as its own
 * expanded picture (BigPictureStyle) instead of the art living behind it.
 */
internal fun renderSkyBitmap(variant: PrayerSkyVariant, widthPx: Int, heightPx: Int, light: Boolean): android.graphics.Bitmap {
    val image = androidx.compose.ui.graphics.ImageBitmap(widthPx, heightPx)
    val scope = androidx.compose.ui.graphics.drawscope.CanvasDrawScope()
    scope.draw(
        androidx.compose.ui.unit.Density(1f),
        androidx.compose.ui.unit.LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(image),
        Size(widthPx.toFloat(), heightPx.toFloat())
    ) {
        drawSky(paletteFor(variant, light), generateStars())
    }
    return image.asAndroidBitmap()
}

/** Legibility veil strengths for the welcome screen (fractions of [FocusColors.Surface]). */
internal const val WELCOME_VEIL_TOP_ALPHA = 0.55f
internal const val WELCOME_VEIL_MID_ALPHA = 0.20f
internal const val WELCOME_VEIL_BOTTOM_ALPHA = 0.55f

/**
 * Welcome scene: the same mosque family, calmer, with a legibility veil over it.
 * The veil is strongest where text sits directly on the sky (header at the top,
 * actions at the bottom) and lightest in the middle where the opaque setup cards
 * sit — so the scene stays visible and every text keeps WCAG AA contrast (4.5:1).
 * When a light sky and text clarity conflict, clarity wins.
 */
@Composable
fun WelcomeSkyBackground(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize()) {
        AdhanSkyBackground(variant = PrayerSkyVariant.WELCOME, modifier = Modifier.fillMaxSize())
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to FocusColors.Surface.copy(alpha = WELCOME_VEIL_TOP_ALPHA),
                        0.45f to FocusColors.Surface.copy(alpha = WELCOME_VEIL_MID_ALPHA),
                        1.00f to FocusColors.Surface.copy(alpha = WELCOME_VEIL_BOTTOM_ALPHA)
                    )
                )
            )
        )
    }
}

private fun DrawScope.drawSky(palette: SkyPalette, stars: List<Star>) {
    val w = size.width
    val h = size.height
    // Sky: four-stop vertical gradient, top to horizon.
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to palette.top,
                0.45f to palette.mid,
                0.75f to palette.low,
                1.00f to palette.horizon
            ),
            startY = 0f,
            endY = h
        ),
        size = size
    )
    // Stars (night and dawn only).
    if (palette.starStrength > 0f) {
        val unit = min(w, h)
        for (star in stars) {
            drawCircle(
                color = Color.White,
                radius = star.radiusFrac * unit,
                center = Offset(star.x * w, star.y * h),
                alpha = star.alpha * palette.starStrength
            )
        }
    }
    // Sun with a soft glow, or the crescent moon.
    if (palette.sunX != null && palette.sunY != null) {
        val center = Offset(palette.sunX * w, palette.sunY * h)
        val r = palette.sunRadius * min(w, h)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(palette.sunColor.copy(alpha = 0.30f), Color.Transparent),
                center = center, radius = r * 3.2f
            ),
            radius = r * 3.2f, center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                listOf(palette.sunColor.copy(alpha = 0.55f), Color.Transparent),
                center = center, radius = r * 1.8f
            ),
            radius = r * 1.8f, center = center
        )
        drawCircle(color = palette.sunColor, radius = r, center = center)
    }
    if (palette.moon) {
        val unit = min(w, h)
        val center = Offset(0.76f * w, 0.16f * h)
        val r = 0.045f * unit
        drawCircle(color = Color(0xFFF7D774), radius = r, center = center)
        // Carve the crescent with the sky's own top colour.
        drawCircle(
            color = palette.top,
            radius = r * 0.92f,
            center = Offset(center.x + r * 0.42f, center.y - r * 0.20f)
        )
    }
    // Soft clouds (day and golden afternoon).
    if (palette.cloudStrength > 0f) {
        val cloud = Color.White.copy(alpha = 0.30f * palette.cloudStrength)
        drawOval(cloud, Offset(0.10f * w, 0.13f * h), Size(0.32f * w, 0.032f * h))
        drawOval(cloud, Offset(0.58f * w, 0.08f * h), Size(0.34f * w, 0.026f * h))
        drawOval(cloud, Offset(0.36f * w, 0.22f * h), Size(0.26f * w, 0.024f * h))
    }
    drawMosque(palette.silhouette, palette.windowGlow)
}

/**
 * Mosque silhouette, all fractions of the canvas: a ground line, a main block with a
 * central dome and two side domes, two minarets with balconies and pointed tops, and
 * three lit arched windows. The silhouette sits at the bottom so the card and the
 * prayer text stay on open sky.
 */
private fun DrawScope.drawMosque(silhouette: Color, windowGlow: Float) {
    val w = size.width
    val h = size.height
    val baseY = h * 0.70f
    val blockTop = baseY - h * 0.055f

    // Ground + main block.
    drawRect(color = silhouette, topLeft = Offset(0f, baseY), size = Size(w, h - baseY))
    drawRect(
        color = silhouette,
        topLeft = Offset(w * 0.22f, blockTop),
        size = Size(w * 0.56f, h - blockTop)
    )

    // Central dome: two quadratics (vertical tangent at the base, horizontal at the apex).
    val domeApexY = baseY - h * 0.115f
    val centralDome = Path().apply {
        moveTo(w * 0.38f, blockTop)
        quadraticTo(w * 0.38f, domeApexY, w * 0.50f, domeApexY)
        quadraticTo(w * 0.62f, domeApexY, w * 0.62f, blockTop)
        close()
    }
    drawPath(centralDome, silhouette)
    // Finial: stem + gold dot.
    drawLine(
        color = silhouette,
        start = Offset(w * 0.50f, domeApexY),
        end = Offset(w * 0.50f, domeApexY - h * 0.016f),
        strokeWidth = w * 0.004f,
        cap = StrokeCap.Round
    )
    drawCircle(
        color = Color(0xFFF7C873),
        radius = w * 0.006f,
        center = Offset(w * 0.50f, domeApexY - h * 0.019f)
    )

    // Side domes.
    for (centerX in listOf(0.30f, 0.70f)) {
        val sideApexY = blockTop - h * 0.035f
        val sideDome = Path().apply {
            moveTo(w * (centerX - 0.05f), blockTop)
            quadraticTo(w * (centerX - 0.05f), sideApexY, w * centerX, sideApexY)
            quadraticTo(w * (centerX + 0.05f), sideApexY, w * (centerX + 0.05f), blockTop)
            close()
        }
        drawPath(sideDome, silhouette)
    }

    // Minarets with balcony and pointed top.
    for (centerX in listOf(0.10f, 0.90f)) {
        val cx = w * centerX
        val topY = baseY - h * 0.20f
        drawRect(
            color = silhouette,
            topLeft = Offset(cx - w * 0.016f, topY),
            size = Size(w * 0.032f, h - topY)
        )
        drawRect(
            color = silhouette,
            topLeft = Offset(cx - w * 0.026f, baseY - h * 0.135f),
            size = Size(w * 0.052f, h * 0.012f)
        )
        val point = Path().apply {
            moveTo(cx - w * 0.016f, topY)
            lineTo(cx, topY - h * 0.028f)
            lineTo(cx + w * 0.016f, topY)
            close()
        }
        drawPath(point, silhouette)
        drawCircle(
            color = Color(0xFFF7C873),
            radius = w * 0.005f,
            center = Offset(cx, topY - h * 0.031f)
        )
    }

    // Lit arched windows on the main block (warm gold; dark at midday).
    if (windowGlow > 0f) {
        val winColor = Color(0xFFFFC46B)
        for (centerX in listOf(0.36f, 0.50f, 0.64f)) {
            val winW = w * 0.032f
            val winH = h * 0.038f
            drawRoundRect(
                color = winColor,
                topLeft = Offset(w * centerX - winW / 2f, blockTop + h * 0.012f),
                size = Size(winW, winH),
                cornerRadius = CornerRadius(winW / 2f, winW / 2f),
                alpha = windowGlow
            )
        }
    }
}
