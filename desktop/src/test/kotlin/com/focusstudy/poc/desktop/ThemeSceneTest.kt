package com.focusstudy.poc.desktop

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import androidx.compose.ui.graphics.luminance
import org.junit.Test

class ThemeSceneTest {
    @Test fun everyBuiltInPackHasAnExistingSceneFile() {
        for (p in ThemePacks.builtIn) {
            val path = themeScenePath(p.id)
            assertNotNull("scene for ${p.id}", path)
            assertNotNull("resource $path", javaClass.classLoader.getResource(path!!))
        }
    }

    @Test fun classicHasNoScene() = assertNull(themeScenePath(null))
}

class SceneIntensityTest {
    @Test fun clampKeepsRange() {
        org.junit.Assert.assertEquals(0f, SceneIntensityStore.clamp(-3f), 0f)
        org.junit.Assert.assertEquals(1f, SceneIntensityStore.clamp(7f), 0f)
        org.junit.Assert.assertEquals(SceneIntensityStore.DEFAULT, SceneIntensityStore.clamp(Float.NaN), 0f)
    }

    @Test fun veilIsStrongerWhenSceneIsWeaker() {
        org.junit.Assert.assertTrue(sceneVeilTop(0.1f) > sceneVeilTop(1f))
        org.junit.Assert.assertTrue(sceneVeilBottom(1f) >= 0.70f)
    }

    /** Worst case: full-strength scene, veil of ink at the weakest alpha. Text must still hold 4.5:1 on a white-ish scene pixel. */
    @Test fun textStaysReadableOverVeiledScene() {
        for (p in ThemePacks.builtIn) {
            val a = sceneVeilTop(1f)
            fun mix(ch: Int, bg: Int) = (ch * a + bg * (1 - a)) / 255.0
            val ink = p.ink
            val lum = fun(bgc: Int): Double {
                val r = mix(((ink shr 16) and 0xFF).toInt(), bgc); val g = mix(((ink shr 8) and 0xFF).toInt(), bgc); val b = mix((ink and 0xFF).toInt(), bgc)
                return androidx.compose.ui.graphics.Color(r.toFloat(), g.toFloat(), b.toFloat()).let { it.luminance().toDouble() }
            }
            val bgL = lum(if (p.dark) 170 else 85)
            val txt = androidx.compose.ui.graphics.Color(p.textPrimary).luminance().toDouble()
            val c = (maxOf(bgL, txt) + 0.05) / (minOf(bgL, txt) + 0.05)
            org.junit.Assert.assertTrue("${p.id} text over veil on a bright scene pixel: $c", c >= 4.5)
        }
    }
}
