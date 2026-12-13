package com.example.autoiprotator.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.autoiprotator.R
import com.example.autoiprotator.model.ThemeStyle

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium)
)

data class Ultra3dThemeColors(
    val bgTop: Color,
    val bgMiddle: Color,
    val bgBottom: Color,
    val panelTop: Color,
    val panelBottom: Color,
    val panelHighlight: Color,
    val panelShadow: Color,
    val accent: Color,
    val accentGlow: Color,
    val accentDim: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val borderGlow: Color,
    val connectedGlowStrength: Float = 0f,
    val warningAmber: Color = Color(0xFFFFB800)
)

object UltraPalette {
    // Primary Crimson Red 3D Palette
    val CrimsonIdle = Ultra3dThemeColors(
        bgTop = Color(0xFF1B0308),
        bgMiddle = Color(0xFF2B060D),
        bgBottom = Color(0xFF0D0103),
        panelTop = Color(0xFF3E0C16),
        panelBottom = Color(0xFF1F0409),
        panelHighlight = Color(0xFFFF758F),
        panelShadow = Color(0xFF070002),
        accent = Color(0xFFFF2447),
        accentGlow = Color(0xFFFF5C77),
        accentDim = Color(0xFF590D1B),
        textPrimary = Color(0xFFFFEEF1),
        textSecondary = Color(0xFFDDA1AD),
        borderGlow = Color(0xFFFF4766),
        connectedGlowStrength = 0f
    )

    // Connected Active State: Intensified Glowing Crimson 3D Palette (strictly Red 3D theme!)
    val CrimsonConnected = Ultra3dThemeColors(
        bgTop = Color(0xFF28040B),
        bgMiddle = Color(0xFF3B0813),
        bgBottom = Color(0xFF120205),
        panelTop = Color(0xFF4D101D),
        panelBottom = Color(0xFF28060D),
        panelHighlight = Color(0xFFFF9EB0),
        panelShadow = Color(0xFF090103),
        accent = Color(0xFFFF385C),
        accentGlow = Color(0xFFFF859B),
        accentDim = Color(0xFF7A1125),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFFFC2CE),
        borderGlow = Color(0xFFFF6E87),
        connectedGlowStrength = 1f
    )

    // High-Contrast Obsidian Red 3D Variant
    val ObsidianIdle = Ultra3dThemeColors(
        bgTop = Color(0xFF0E0104),
        bgMiddle = Color(0xFF190308),
        bgBottom = Color(0xFF050001),
        panelTop = Color(0xFF2A070E),
        panelBottom = Color(0xFF130206),
        panelHighlight = Color(0xFFFF859B),
        panelShadow = Color(0xFF020000),
        accent = Color(0xFFFF1E42),
        accentGlow = Color(0xFFFF6B84),
        accentDim = Color(0xFF4A0916),
        textPrimary = Color(0xFFFFF2F4),
        textSecondary = Color(0xFFE5B3BE),
        borderGlow = Color(0xFFFF4D6A),
        connectedGlowStrength = 0f
    )

    val ObsidianConnected = ObsidianIdle.copy(
        bgTop = Color(0xFF170207),
        bgMiddle = Color(0xFF29050D),
        panelTop = Color(0xFF3B0A15),
        panelHighlight = Color(0xFFFFB3C1),
        accent = Color(0xFFFF385C),
        accentGlow = Color(0xFFFF94A8),
        accentDim = Color(0xFF690E20),
        borderGlow = Color(0xFFFF7A92),
        connectedGlowStrength = 1f
    )

    fun resolve(connectedProgress: Float, themeStyle: ThemeStyle): Ultra3dThemeColors {
        val t = connectedProgress.coerceIn(0f, 1f)
        val idle = if (themeStyle == ThemeStyle.OBSIDIAN_RED_3D) ObsidianIdle else CrimsonIdle
        val active = if (themeStyle == ThemeStyle.OBSIDIAN_RED_3D) ObsidianConnected else CrimsonConnected
        return Ultra3dThemeColors(
            bgTop = lerp(idle.bgTop, active.bgTop, t),
            bgMiddle = lerp(idle.bgMiddle, active.bgMiddle, t),
            bgBottom = lerp(idle.bgBottom, active.bgBottom, t),
            panelTop = lerp(idle.panelTop, active.panelTop, t),
            panelBottom = lerp(idle.panelBottom, active.panelBottom, t),
            panelHighlight = lerp(idle.panelHighlight, active.panelHighlight, t),
            panelShadow = lerp(idle.panelShadow, active.panelShadow, t),
            accent = lerp(idle.accent, active.accent, t),
            accentGlow = lerp(idle.accentGlow, active.accentGlow, t),
            accentDim = lerp(idle.accentDim, active.accentDim, t),
            textPrimary = lerp(idle.textPrimary, active.textPrimary, t),
            textSecondary = lerp(idle.textSecondary, active.textSecondary, t),
            borderGlow = lerp(idle.borderGlow, active.borderGlow, t),
            connectedGlowStrength = t
        )
    }
}

private val UltraColorScheme = darkColorScheme(
    primary = UltraPalette.CrimsonIdle.accent,
    onPrimary = Color(0xFF1A0004),
    background = UltraPalette.CrimsonIdle.bgTop,
    onBackground = UltraPalette.CrimsonIdle.textPrimary,
    surface = UltraPalette.CrimsonIdle.panelTop,
    onSurface = UltraPalette.CrimsonIdle.textPrimary,
    surfaceVariant = UltraPalette.CrimsonIdle.panelBottom,
    onSurfaceVariant = UltraPalette.CrimsonIdle.textSecondary,
    outline = UltraPalette.CrimsonIdle.borderGlow,
    error = Color(0xFFFF385C)
)

private val UltraTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = 1.2.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 1.0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.5.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.8.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.9.sp
    )
)

private val UltraShapes = Shapes(
    small = CutCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun UltraVpnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = UltraColorScheme,
        typography = UltraTypography,
        shapes = UltraShapes,
        content = content
    )
}
