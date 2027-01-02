package dev.boxvi.android.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class BoxviColors(
    val id: String,
    val name: String,
    val isLight: Boolean,
    val swatch: Color,
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val textMuted: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val pillActive: Color,
    val onPillActive: Color,
    val dockBg: Color,
    val dockInactiveBg: Color,
    val accentCyan: Color,
    val accentGreen: Color,
    val accentPurple: Color,
    val accentPink: Color,
    val accentAmber: Color,
    val danger: Color,
    val dangerBg: Color,
    val ledInactive: Color
)

/**
 * Exact Material 3 Expressive color palettes ported 1:1 from boxvi_interactive_demo.html.
 */
val BOXVI_PALETTES: List<BoxviColors> = listOf(
    BoxviColors(
        id = "default",
        name = "Default",
        isLight = false,
        swatch = Color(0xFF60A5FA),
        bg = Color(0xFF0E1016),
        surface = Color(0xFF161922),
        surfaceHigh = Color(0xFF1F2431),
        surfaceHighest = Color(0xFF293042),
        border = Color(0x14FFFFFF),       // rgba(255,255,255,0.08)
        borderStrong = Color(0x24FFFFFF), // rgba(255,255,255,0.14)
        text = Color(0xFFF3F5FB),
        textMuted = Color(0xFF939CB2),
        primary = Color(0xFFB8C4FF),
        onPrimary = Color(0xFF141B38),
        primaryContainer = Color(0xFF27335E),
        onPrimaryContainer = Color(0xFFE2E7FF),
        pillActive = Color(0xFFE7ECFF),
        onPillActive = Color(0xFF0E1221),
        dockBg = Color(0xEA0E1016),
        dockInactiveBg = Color(0xFF1C202C),
        accentCyan = Color(0xFF38BDF8),
        accentGreen = Color(0xFF34D399),
        accentPurple = Color(0xFFC084FC),
        accentPink = Color(0xFFE879F9),
        accentAmber = Color(0xFFFBBF24),
        danger = Color(0xFFFCA5A5),
        dangerBg = Color(0x26EF4444),
        ledInactive = Color(0x16FFFFFF)
    ),
    BoxviColors(
        id = "mono-dark",
        name = "B&W Dark",
        isLight = false,
        swatch = Color(0xFFE5E7EB),
        bg = Color(0xFF0C0D0F),
        surface = Color(0xFF16181C),
        surfaceHigh = Color(0xFF202329),
        surfaceHighest = Color(0xFF2B2F37),
        border = Color(0x17FFFFFF),
        borderStrong = Color(0x29FFFFFF),
        text = Color(0xFFF5F6F8),
        textMuted = Color(0xFF989FA9),
        primary = Color(0xFFF5F6F8),
        onPrimary = Color(0xFF0C0D0F),
        primaryContainer = Color(0xFF262A32),
        onPrimaryContainer = Color(0xFFF5F6F8),
        pillActive = Color(0xFFF5F6F8),
        onPillActive = Color(0xFF0C0D0F),
        dockBg = Color(0xF5121418),
        dockInactiveBg = Color(0xFF1F2228),
        accentCyan = Color(0xFFE5E7EB),
        accentGreen = Color(0xFFD4D4D8),
        accentPurple = Color(0xFFA1A1AA),
        accentPink = Color(0xFFE4E4E7),
        accentAmber = Color(0xFFF4F4F5),
        danger = Color(0xFFFCA5A5),
        dangerBg = Color(0x26EF4444),
        ledInactive = Color(0x16FFFFFF)
    ),
    BoxviColors(
        id = "mono-light",
        name = "B&W Light",
        isLight = true,
        swatch = Color(0xFF111215),
        bg = Color(0xFFF3F4F6),
        surface = Color(0xFFFFFFFF),
        surfaceHigh = Color(0xFFEBEDF0),
        surfaceHighest = Color(0xFFDFE2E8),
        border = Color(0x17111215),
        borderStrong = Color(0x29111215),
        text = Color(0xFF111215),
        textMuted = Color(0xFF5C6370),
        primary = Color(0xFF111215),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE6E8EC),
        onPrimaryContainer = Color(0xFF111215),
        pillActive = Color(0xFF111215),
        onPillActive = Color(0xFFFFFFFF),
        dockBg = Color(0xF5FFFFFF),
        dockInactiveBg = Color(0xFFEBEDF0),
        accentCyan = Color(0xFF18181B),
        accentGreen = Color(0xFF15803D),
        accentPurple = Color(0xFF3F3F46),
        accentPink = Color(0xFF27272A),
        accentAmber = Color(0xFFB45309),
        danger = Color(0xFFC81E1E),
        dangerBg = Color(0x1AC81E1E),
        ledInactive = Color(0x1A111215)
    ),
    BoxviColors(
        id = "emerald",
        name = "Emerald",
        isLight = false,
        swatch = Color(0xFF34D399),
        bg = Color(0xFF0B1210),
        surface = Color(0xFF121C19),
        surfaceHigh = Color(0xFF1A2824),
        surfaceHighest = Color(0xFF23352F),
        border = Color(0x16FFFFFF),
        borderStrong = Color(0x28FFFFFF),
        text = Color(0xFFECFDF5),
        textMuted = Color(0xFF8BB7A7),
        primary = Color(0xFF6EE7B7),
        onPrimary = Color(0xFF06281C),
        primaryContainer = Color(0xFF144938),
        onPrimaryContainer = Color(0xFFD1FAE5),
        pillActive = Color(0xFFD1FAE5),
        onPillActive = Color(0xFF062319),
        dockBg = Color(0xEB0B1210),
        dockInactiveBg = Color(0xFF172420),
        accentCyan = Color(0xFF2DD4BF),
        accentGreen = Color(0xFF34D399),
        accentPurple = Color(0xFFA7F3D0),
        accentPink = Color(0xFF5EEAD4),
        accentAmber = Color(0xFFFBBF24),
        danger = Color(0xFFFCA5A5),
        dangerBg = Color(0x26EF4444),
        ledInactive = Color(0x16FFFFFF)
    ),
    BoxviColors(
        id = "rose",
        name = "Rose",
        isLight = false,
        swatch = Color(0xFFFDA4AF),
        bg = Color(0xFF140F13),
        surface = Color(0xFF1E161C),
        surfaceHigh = Color(0xFF2A1F28),
        surfaceHighest = Color(0xFF372934),
        border = Color(0x16FFFFFF),
        borderStrong = Color(0x28FFFFFF),
        text = Color(0xFFFFF1F2),
        textMuted = Color(0xFFC19BA8),
        primary = Color(0xFFFDA4AF),
        onPrimary = Color(0xFF3B0A18),
        primaryContainer = Color(0xFF632236),
        onPrimaryContainer = Color(0xFFFFE4E6),
        pillActive = Color(0xFFFFE4E6),
        onPillActive = Color(0xFF2E0814),
        dockBg = Color(0xEB140F13),
        dockInactiveBg = Color(0xFF261C24),
        accentCyan = Color(0xFFFDA4AF),
        accentGreen = Color(0xFF34D399),
        accentPurple = Color(0xFFF472B6),
        accentPink = Color(0xFFFB7185),
        accentAmber = Color(0xFFFBBF24),
        danger = Color(0xFFFCA5A5),
        dangerBg = Color(0x26EF4444),
        ledInactive = Color(0x16FFFFFF)
    ),
    BoxviColors(
        id = "amber",
        name = "Amber",
        isLight = false,
        swatch = Color(0xFFFCD34D),
        bg = Color(0xFF13110D),
        surface = Color(0xFF1D1A14),
        surfaceHigh = Color(0xFF29241C),
        surfaceHighest = Color(0xFF362F24),
        border = Color(0x16FFFFFF),
        borderStrong = Color(0x28FFFFFF),
        text = Color(0xFFFFFBEB),
        textMuted = Color(0xFFC4B18D),
        primary = Color(0xFFFCD34D),
        onPrimary = Color(0xFF2E2003),
        primaryContainer = Color(0xFF5C420E),
        onPrimaryContainer = Color(0xFFFEF3C7),
        pillActive = Color(0xFFFEF3C7),
        onPillActive = Color(0xFF281B03),
        dockBg = Color(0xEB13110D),
        dockInactiveBg = Color(0xFF241F17),
        accentCyan = Color(0xFFFDE68A),
        accentGreen = Color(0xFF34D399),
        accentPurple = Color(0xFFFB923C),
        accentPink = Color(0xFFF59E0B),
        accentAmber = Color(0xFFFBBF24),
        danger = Color(0xFFFCA5A5),
        dangerBg = Color(0x26EF4444),
        ledInactive = Color(0x16FFFFFF)
    ),
    BoxviColors(
        id = "oled",
        name = "OLED",
        isLight = false,
        swatch = Color(0xFF000000),
        bg = Color(0xFF000000),
        surface = Color(0xFF0B0D12),
        surfaceHigh = Color(0xFF141822),
        surfaceHighest = Color(0xFF1E2432),
        border = Color(0x17FFFFFF),
        borderStrong = Color(0x28FFFFFF),
        text = Color(0xFFF3F5FB),
        textMuted = Color(0xFF939CB2),
        primary = Color(0xFFC4D0FF),
        onPrimary = Color(0xFF0C1228),
        primaryContainer = Color(0xFF202C54),
        onPrimaryContainer = Color(0xFFE3E8FF),
        pillActive = Color(0xFFEEF1FF),
        onPillActive = Color(0xFF070A14),
        dockBg = Color(0xF0000000),
        dockInactiveBg = Color(0xFF141720),
        accentCyan = Color(0xFF38BDF8),
        accentGreen = Color(0xFF34D399),
        accentPurple = Color(0xFFC084FC),
        accentPink = Color(0xFFE879F9),
        accentAmber = Color(0xFFFBBF24),
        danger = Color(0xFFFCA5A5),
        dangerBg = Color(0x26EF4444),
        ledInactive = Color(0x16FFFFFF)
    )
)

fun boxviPaletteById(id: String): BoxviColors =
    BOXVI_PALETTES.firstOrNull { it.id == id } ?: BOXVI_PALETTES.first()

val LocalBoxviColors = staticCompositionLocalOf { BOXVI_PALETTES.first() }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BoxviTheme(
    paletteId: String,
    content: @Composable () -> Unit
) {
    val palette = boxviPaletteById(paletteId)
    val scheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceHigh,
            onSurfaceVariant = palette.textMuted,
            outline = palette.borderStrong,
            error = palette.danger
        )
    } else {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceHigh,
            onSurfaceVariant = palette.textMuted,
            outline = palette.borderStrong,
            error = palette.danger
        )
    }

    CompositionLocalProvider(LocalBoxviColors provides palette) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            content = content
        )
    }
}
