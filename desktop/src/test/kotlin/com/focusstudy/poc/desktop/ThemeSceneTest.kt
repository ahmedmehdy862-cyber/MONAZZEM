package com.focusstudy.poc.desktop

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
