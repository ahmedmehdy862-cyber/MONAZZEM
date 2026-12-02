package com.focusstudy.poc

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource

/** The vector scene that belongs to a theme pack, or null for the classic look. */
internal fun themeSceneRes(packId: String?): Int? = when (packId) {
    "dawn" -> R.drawable.scene_dawn
    "geometry" -> R.drawable.scene_geometry
    "night" -> R.drawable.scene_night
    "oasis" -> R.drawable.scene_oasis
    else -> null
}

/** Draws the pack's scene as a cropped backdrop. Draws nothing for the classic look. */
@Composable
internal fun ThemeSceneBackground(packId: String?, modifier: Modifier = Modifier) {
    val res = themeSceneRes(packId) ?: return
    Image(
        painter = painterResource(res),
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Crop
    )
}
