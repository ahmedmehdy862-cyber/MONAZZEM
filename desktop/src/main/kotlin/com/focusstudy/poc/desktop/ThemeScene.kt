package com.focusstudy.poc.desktop

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

/** Resource path of the scene that belongs to a theme pack, or null for the classic look. */
internal fun themeScenePath(packId: String?): String? = when (packId) {
    "dawn", "geometry", "night", "oasis" -> "scenes/scene_$packId.svg"
    else -> null
}

@Composable
internal fun ThemeSceneBackground(packId: String?, modifier: Modifier = Modifier) {
    val path = themeScenePath(packId) ?: return
    Image(painter = painterResource(path), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}
