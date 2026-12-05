package com.focusstudy.poc

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * One theme pack. The same fields and the same built-in packs exist in the Windows app, so a pack
 * id means the same palette on every surface (app, widgets, dashboard). Colours are ARGB longs so
 * the model has no UI dependency and can be read from a downloaded manifest.
 *
 * [scene] names a vector scene drawn from code (zero download size). [photo] is the id of an
 * optional downloadable photo pack; when it is not installed the scene is used instead.
 */
data class ThemePack(
    val id: String,
    val nameAr: String,
    val dark: Boolean,
    val ink: Long,
    val navy: Long,
    val surface: Long,
    val surfaceHigh: Long,
    val outline: Long,
    val textPrimary: Long,
    val textSecondary: Long,
    val textMuted: Long,
    val accent: Long,
    val scene: String,
    /** 1.0 = classic corner scale; larger = rounder (oasis 1.35). */
    val cornerScale: Float = 1f,
    /** True = chamfered geometric corners instead of rounded (geometry pack). */
    val cutCorners: Boolean = false,
    val photo: String? = null
)

object ThemePacks {
    const val DEFAULT_ID = "default"

    /** Built-in packs. «default» is not listed: it keeps the existing blue/teal tokens. */
    val builtIn: List<ThemePack> = listOf(
        ThemePack(
            id = "dawn", nameAr = "فجر", dark = true,
            ink = 0xFF1B1B3A, navy = 0xFF2A2650, surface = 0xFF302B5C, surfaceHigh = 0xFF3B3570,
            outline = 0xFF554E8A, textPrimary = 0xFFFFF7EC, textSecondary = 0xFFE3D9EE,
            textMuted = 0xFFC2B6DA, accent = 0xFFF2B35B, scene = "dawn"
        ),
        ThemePack(
            id = "geometry", nameAr = "زخرفة", dark = true,
            ink = 0xFF0F1B3D, navy = 0xFF16275A, surface = 0xFF1A2E66, surfaceHigh = 0xFF23397A,
            outline = 0xFF3B528F, textPrimary = 0xFFFFF8E7, textSecondary = 0xFFDCE4F5,
            textMuted = 0xFFB4C1E0, accent = 0xFFD9A94A, scene = "geometry",
            cutCorners = true
        ),
        ThemePack(
            id = "night", nameAr = "ليل المسجد", dark = true,
            ink = 0xFF071522, navy = 0xFF0C2236, surface = 0xFF10304A, surfaceHigh = 0xFF174060,
            outline = 0xFF2C5A7E, textPrimary = 0xFFF4F8FB, textSecondary = 0xFFC9DAE8,
            textMuted = 0xFF9DB6CA, accent = 0xFF7FD6C8, scene = "night"
        ),
        ThemePack(
            id = "oasis", nameAr = "واحة", dark = false,
            ink = 0xFFFBF3E6, navy = 0xFFF3E4CC, surface = 0xFFFFFCF6, surfaceHigh = 0xFFF6EAD6,
            outline = 0xFFE0CBA8, textPrimary = 0xFF3A2414, textSecondary = 0xFF6A4B33,
            textMuted = 0xFF7A5F49, accent = 0xFFB5532C, scene = "oasis",
            cornerScale = 1.35f
        )
    )

    fun byId(id: String?): ThemePack? = builtIn.firstOrNull { it.id == id }

    /** WCAG contrast ratio between two ARGB colours. */
    fun contrast(a: Long, b: Long): Double {
        val la = Color(a).luminance().toDouble()
        val lb = Color(b).luminance().toDouble()
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    /**
     * Release gate: body text must reach AA-large-plus 7:1 on every background it can sit on,
     * secondary text 4.5:1, muted text 4.5:1 on ink, the accent 3:1 for graphics.
     */
    fun contrastProblems(p: ThemePack): List<String> {
        val out = mutableListOf<String>()
        listOf("ink" to p.ink, "navy" to p.navy, "surface" to p.surface, "surfaceHigh" to p.surfaceHigh).forEach { (n, bg) ->
            if (contrast(p.textPrimary, bg) < 7.0) out += "${p.id}: primary text on $n"
            if (contrast(p.textSecondary, bg) < 4.5) out += "${p.id}: secondary text on $n"
        }
        if (contrast(p.textMuted, p.ink) < 4.5) out += "${p.id}: muted text on ink"
        if (contrast(p.textMuted, p.surface) < 4.5) out += "${p.id}: muted text on surface"
        if (contrast(p.accent, p.surface) < 3.0) out += "${p.id}: accent on surface"
        return out
    }
}

/** Selected pack, persisted in plain preferences. Null means the classic blue/teal look. */
object ThemePackStore {
    private const val FILE = "theme_pack"
    private const val KEY = "pack_id"

    private val state = androidx.compose.runtime.mutableStateOf<ThemePack?>(null)
    val current: ThemePack? get() = state.value
    private var loaded = false

    private const val INTENSITY_KEY = "scene_intensity"
    private val intensityState = androidx.compose.runtime.mutableFloatStateOf(0.55f)

    /** How strongly the pack's scene shows behind every screen: 0 = off, 1 = full. */
    val sceneIntensity: Float get() = intensityState.floatValue

    /** True when the selected pack has a scene and the person has not turned it off. */
    val sceneActive: Boolean get() = current?.let { themeSceneRes(it.id) != null } == true && sceneIntensity > 0.01f

    fun setSceneIntensity(context: android.content.Context, value: Float) {
        val v = value.coerceIn(0f, 1f)
        intensityState.floatValue = v
        context.applicationContext.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
            .edit().putFloat(INTENSITY_KEY, v).apply()
    }

    fun ensureLoaded(context: android.content.Context) {
        if (loaded) return
        loaded = true
        val id = context.applicationContext.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE).getString(KEY, null)
        state.value = ThemePacks.byId(id) ?: id?.let { ThemePackDownloads.find(context, it) }
        intensityState.floatValue = context.applicationContext.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
            .getFloat(INTENSITY_KEY, 0.55f).coerceIn(0f, 1f)
    }

    fun select(context: android.content.Context, id: String?) {
        loaded = true
        context.applicationContext.getSharedPreferences(FILE, android.content.Context.MODE_PRIVATE)
            .edit().apply { if (id == null || id == ThemePacks.DEFAULT_ID) remove(KEY) else putString(KEY, id) }.apply()
        state.value = ThemePacks.byId(id) ?: id?.let { ThemePackDownloads.find(context, it) }
        // A vector scene (or the classic look) replaces the photo-pack background.
        PhotoPackStore.deactivate(context)
        runCatching { PrayerWidget.refreshAll(context.applicationContext) }
    }
}
