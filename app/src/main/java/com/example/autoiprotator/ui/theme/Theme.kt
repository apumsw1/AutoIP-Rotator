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
    val warningAmber: Color = Color(0xFFFFB800)
)

object UltraPalette {
    // Disconnected / Default Soft Red 3D Hacker Palette
    val RedTheme = Ultra3dThemeColors(
        bgTop = Color(0xFF210509),
        bgMiddle = Color(0xFF310910),
        bgBottom = Color(0xFF170306),
        panelTop = Color(0xFF3E0E17),
        panelBottom = Color(0xFF23060B),
        panelHighlight = Color(0xFFFF6B81),
        panelShadow = Color(0xFF0A0103),
        accent = Color(0xFFFF2E4D),
        accentGlow = Color(0xFFFF5C77),
        accentDim = Color(0xFF5A111D),
        textPrimary = Color(0xFFFFECEF),
        textSecondary = Color(0xFFDCA1AC),
        borderGlow = Color(0xFFFF4D6A)
    )

    // Connected & Verified Green 3D Hacker Palette
    val GreenTheme = Ultra3dThemeColors(
        bgTop = Color(0xFF052113),
        bgMiddle = Color(0xFF08321D),
        bgBottom = Color(0xFF03150C),
        panelTop = Color(0xFF0E3D25),
        panelBottom = Color(0xFF062113),
        panelHighlight = Color(0xFF69FFB8),
        panelShadow = Color(0xFF010A05),
        accent = Color(0xFF00FF88),
        accentGlow = Color(0xFF52FFAE),
        accentDim = Color(0xFF0B5030),
        textPrimary = Color(0xFFE8FFF3),
        textSecondary = Color(0xFF9AD9B9),
        borderGlow = Color(0xFF33FF9E)
    )

    fun blend(progress: Float, highContrast: Boolean = false): Ultra3dThemeColors {
        val t = progress.coerceIn(0f, 1f)
        val r = RedTheme
        val g = GreenTheme
        val base = Ultra3dThemeColors(
            bgTop = lerp(r.bgTop, g.bgTop, t),
            bgMiddle = lerp(r.bgMiddle, g.bgMiddle, t),
            bgBottom = lerp(r.bgBottom, g.bgBottom, t),
            panelTop = lerp(r.panelTop, g.panelTop, t),
            panelBottom = lerp(r.panelBottom, g.panelBottom, t),
            panelHighlight = lerp(r.panelHighlight, g.panelHighlight, t),
            panelShadow = lerp(r.panelShadow, g.panelShadow, t),
            accent = lerp(r.accent, g.accent, t),
            accentGlow = lerp(r.accentGlow, g.accentGlow, t),
            accentDim = lerp(r.accentDim, g.accentDim, t),
            textPrimary = lerp(r.textPrimary, g.textPrimary, t),
            textSecondary = lerp(r.textSecondary, g.textSecondary, t),
            borderGlow = lerp(r.borderGlow, g.borderGlow, t)
        )
        return if (!highContrast) base else base.copy(
            panelTop = base.panelTop.copy(alpha = 0.98f),
            textSecondary = base.textPrimary.copy(alpha = 0.88f)
        )
    }
}

private val UltraColorScheme = darkColorScheme(
    primary = UltraPalette.RedTheme.accent,
    onPrimary = Color(0xFF1A0004),
    background = UltraPalette.RedTheme.bgTop,
    onBackground = UltraPalette.RedTheme.textPrimary,
    surface = UltraPalette.RedTheme.panelTop,
    onSurface = UltraPalette.RedTheme.textPrimary,
    surfaceVariant = UltraPalette.RedTheme.panelBottom,
    onSurfaceVariant = UltraPalette.RedTheme.textSecondary,
    outline = UltraPalette.RedTheme.borderGlow,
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
