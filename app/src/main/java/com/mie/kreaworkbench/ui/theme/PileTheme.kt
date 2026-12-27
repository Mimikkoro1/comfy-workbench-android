package com.mie.kreaworkbench.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** 叠页浅/深色板，色值取自 theme_preview.html 的 `.pile`。 */
data class PileColors(
    val page: Color,
    val ink: Color,
    val yellow: Color,
    val yellowDeep: Color,
    val mint: Color,
    val mintDeep: Color,
    val sky: Color,
    val skyDeep: Color,
    val coral: Color,
    val coralDeep: Color,
    val pistachio: Color,
    val dock: Color,
    val dockFg: Color,
    val generate: Color,
    val generateDeep: Color,
    val generateFg: Color,
    val glaze: Color,
)

val PileLight = PileColors(
    page = Color(0xFFF3F6F4),
    ink = Color(0xFF15201C),
    yellow = Color(0xFFF7D14F),
    yellowDeep = Color(0xFFE0AB1C),
    mint = Color(0xFF86CFB7),
    mintDeep = Color(0xFF4FAE91),
    sky = Color(0xFFA5CFF0),
    skyDeep = Color(0xFF6AA9DC),
    coral = Color(0xFFF5A48E),
    coralDeep = Color(0xFFE4775B),
    pistachio = Color(0xFFD3DD8C),
    dock = Color(0xFF15201C),
    dockFg = Color(0xFFF3F6F4),
    generate = Color(0xFFF7D14F),
    generateDeep = Color(0xFFE0AB1C),
    generateFg = Color(0xFF15201C),
    glaze = Color(0x66FFFFFF),
)

val PileDark = PileColors(
    page = Color(0xFF1B2320),
    ink = Color(0xFFF4F6F1),
    yellow = Color(0xFF735305),
    yellowDeep = Color(0xFFA87C10),
    mint = Color(0xFF12493B),
    mintDeep = Color(0xFF1F7D65),
    sky = Color(0xFF1A4267),
    skyDeep = Color(0xFF2F6EA6),
    coral = Color(0xFF6B2D1E),
    coralDeep = Color(0xFFA94A33),
    pistachio = Color(0xFF3D5423),
    dock = Color(0xFF090D0B),
    dockFg = Color(0xFFF3F6F4),
    generate = Color(0xFFF7D14F),
    generateDeep = Color(0xFFE0AB1C),
    generateFg = Color(0xFF15201C),
    glaze = Color(0x17FFFFFF),
)

val LocalPileColors = staticCompositionLocalOf { PileLight }

@Composable
@ReadOnlyComposable
fun pileColors(): PileColors = LocalPileColors.current

fun pilePalette(dark: Boolean, amoled: Boolean): PileColors {
    val base = if (dark) PileDark else PileLight
    return if (dark && amoled) base.copy(page = Color.Black) else base
}

/** 叠页给 Material 的协调色板，二级页未单独定制时也不会撞色。 */
fun pileScheme(dark: Boolean, amoled: Boolean): ColorScheme {
    val p = pilePalette(dark, amoled)
    return if (dark) {
        darkColorScheme(
            primary = p.generate,
            onPrimary = p.generateFg,
            primaryContainer = p.yellowDeep,
            onPrimaryContainer = p.ink,
            secondary = p.mintDeep,
            onSecondary = p.ink,
            secondaryContainer = p.mint,
            onSecondaryContainer = p.ink,
            tertiary = p.coralDeep,
            onTertiary = p.ink,
            tertiaryContainer = p.coral,
            onTertiaryContainer = p.ink,
            background = p.page,
            onBackground = p.ink,
            surface = p.page,
            onSurface = p.ink,
            surfaceVariant = Color(0xFF2A3330),
            onSurfaceVariant = Color(0xFFC5CDC6),
            surfaceDim = p.page,
            surfaceBright = Color(0xFF2A3330),
            surfaceContainerLowest = p.page,
            surfaceContainerLow = Color(0xFF222A27),
            surfaceContainer = p.page,
            surfaceContainerHigh = Color(0xFF2A3330),
            surfaceContainerHighest = Color(0xFF333C38),
            outline = Color(0xFF8A948C),
            outlineVariant = Color(0xFF3A4440),
            inverseSurface = p.ink,
            inverseOnSurface = PileLight.ink,
            inversePrimary = PileLight.yellowDeep,
            scrim = Color(0xCC000000),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            surfaceTint = p.generate,
        )
    } else {
        lightColorScheme(
            primary = p.ink,
            onPrimary = p.page,
            primaryContainer = p.yellow,
            onPrimaryContainer = p.ink,
            secondary = p.mintDeep,
            onSecondary = Color.White,
            secondaryContainer = p.mint,
            onSecondaryContainer = p.ink,
            tertiary = p.coralDeep,
            onTertiary = Color.White,
            tertiaryContainer = p.coral,
            onTertiaryContainer = p.ink,
            background = p.page,
            onBackground = p.ink,
            surface = p.page,
            onSurface = p.ink,
            surfaceVariant = Color(0xFFE4EBE6),
            onSurfaceVariant = Color(0xFF3D4A44),
            surfaceDim = Color(0xFFD5DDD8),
            surfaceBright = Color.White,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFEEF3F0),
            surfaceContainer = p.page,
            surfaceContainerHigh = Color(0xFFE7EEE9),
            surfaceContainerHighest = Color(0xFFDCE5DF),
            outline = Color(0xFF5C6B64),
            outlineVariant = Color(0xFFC5D0CA),
            inverseSurface = p.ink,
            inverseOnSurface = p.page,
            inversePrimary = p.yellow,
            scrim = Color(0x99000000),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            surfaceTint = p.ink,
        )
    }
}
