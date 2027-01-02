package dev.boxvi.android

import dev.boxvi.android.ui.theme.BOXVI_PALETTES
import dev.boxvi.android.ui.theme.boxviPaletteById
import dev.boxvi.android.util.DownloadStateTone
import dev.boxvi.android.util.formatBytes
import dev.boxvi.android.util.formatEta
import dev.boxvi.android.util.resolveDownloadStateBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxviUnitTests {

    @Test
    fun formatEta_handlesTorBoxInfinityAndDurations() {
        assertEquals("—", formatEta(0L))
        assertEquals("—", formatEta(-1L))
        assertEquals("∞", formatEta(8_640_000L))
        assertEquals("45s", formatEta(45L))
        assertEquals("2m 5s", formatEta(125L))
        assertEquals("1h 5m", formatEta(3900L))
    }

    @Test
    fun formatBytes_handlesNegativeZeroAndUnits() {
        assertEquals("0 B", formatBytes(-1L))
        assertEquals("0 B", formatBytes(0L))
        assertEquals("512 B", formatBytes(512L))
        assertEquals("1.00 KB", formatBytes(1024L))
        assertEquals("1.50 GB", formatBytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun downloadStateBadge_distinguishesActiveStuckAndReadyStates() {
        val checking = resolveDownloadStateBadge("checkingFiles", isActive = true, isSeeding = false, cached = false)
        assertEquals("Checking", checking.label)
        assertTrue(checking.isStuckCandidate)

        val stalled = resolveDownloadStateBadge("stalledDL", isActive = true, isSeeding = false, cached = false)
        assertEquals("Stalled", stalled.label)
        assertTrue(stalled.isStuckCandidate)

        val meta = resolveDownloadStateBadge("metaDL", isActive = true, isSeeding = false, cached = false)
        assertEquals("Metadata", meta.label)
        assertEquals(DownloadStateTone.ACTIVE, meta.tone)

        val cdn = resolveDownloadStateBadge("uploading", isActive = true, isSeeding = false, cached = false)
        assertEquals("Uploading to CDN", cdn.label)

        val paused = resolveDownloadStateBadge("pausedDL", isActive = true, isSeeding = false, cached = false)
        assertEquals("Paused", paused.label)

        val dl = resolveDownloadStateBadge("downloading", isActive = true, isSeeding = false, cached = false)
        assertEquals("Downloading", dl.label)

        val cached = resolveDownloadStateBadge("completed", isActive = false, isSeeding = false, cached = true)
        assertEquals("Ready · Cached", cached.label)
    }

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
}
