package dev.boxvi.android

import dev.boxvi.android.ui.theme.BOXVI_PALETTES
import dev.boxvi.android.ui.theme.boxviPaletteById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM Compose UI/theme unit tests.
 * All domain formatting, ETA, state badges, CDN, alert diffing, Markdown, M3U, and storage
 * tests run natively inside `cargo test --workspace`.
 */
class BoxviUnitTests {

    @Test
    fun themePalettes_haveUniqueIdsAndValidLightDarkFlags() {
        val ids = BOXVI_PALETTES.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.contains("oled"))
        assertTrue(ids.contains("mono-dark"))
        assertTrue(ids.contains("mono-light"))
        assertFalse(boxviPaletteById("oled").isLight)
        assertTrue(boxviPaletteById("mono-light").isLight)
    }

    @Test
    fun themePaletteFallback_returnsDefaultPaletteForUnknownId() {
        assertEquals("default", boxviPaletteById("nonexistent-theme").id)
    }
}
