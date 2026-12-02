package com.focusstudy.poc.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

/** Resource path of the scene that belongs to a theme pack, or null for the classic look. */
internal fun themeScenePath(packId: String?): String? = when (packId) {
    "dawn", "geometry", "night", "oasis" -> "scenes/scene_$packId.svg"
    else -> null
}

/** Scene strength saved as one number (0 to 1). Same default and clamp as Android. */
internal object SceneIntensityStore {
    const val DEFAULT = 0.55f
    fun clamp(v: Float): Float = if (v.isNaN()) DEFAULT else v.coerceIn(0f, 1f)
    private fun file() = java.io.File(SyncStore.dataDir(), "scene_intensity.txt")
    fun load(): Float = runCatching { clamp(file().readText().trim().toFloat()) }.getOrDefault(DEFAULT)
    fun save(v: Float) { runCatching { file().writeText(clamp(v).toString()) } }
}

/** Veil over the scene: stronger when the scene is weaker, so text stays readable. */
internal fun sceneVeilTop(intensity: Float): Float = 0.45f + 0.25f * (1f - SceneIntensityStore.clamp(intensity))
internal fun sceneVeilBottom(intensity: Float): Float = 0.70f + 0.20f * (1f - SceneIntensityStore.clamp(intensity))

/** Scene plus veil, drawn behind the whole app. Draws nothing when the pack has no scene or intensity is 0. */
@Composable
internal fun SceneLayer(packId: String?, ink: androidx.compose.ui.graphics.Color, intensity: Float, modifier: Modifier = Modifier) {
    if (themeScenePath(packId) == null || intensity <= 0.01f) return
    androidx.compose.foundation.layout.Box(modifier) {
        ThemeSceneBackground(packId, Modifier.fillMaxSize().alpha(intensity))
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(ink.copy(alpha = sceneVeilTop(intensity)), ink.copy(alpha = sceneVeilBottom(intensity)))
                )
            )
        )
    }
}

@Composable
internal fun ThemeSceneBackground(packId: String?, modifier: Modifier = Modifier) {
    val path = themeScenePath(packId) ?: return
    Image(painter = painterResource(path), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}
