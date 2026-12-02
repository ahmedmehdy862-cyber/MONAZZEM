package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class PixelSpritesTest {
    @Test fun everyKindIsAFullGridWithKnownColours() {
        for (kind in PixelAvatarKind.entries) {
            val rows = PixelSprites.rows(kind)
            assertEquals(PixelSprites.HEIGHT, rows.size)
            for (row in rows) {
                assertEquals(PixelSprites.WIDTH, row.length)
                for (c in row) if (c != '.') assertNotNull("colour for $c", PixelSprites.color(c))
            }
        }
    }

    @Test fun keysRoundTrip() {
        for (kind in PixelAvatarKind.entries) assertEquals(kind, PixelAvatarKind.from(kind.key))
    }
}
