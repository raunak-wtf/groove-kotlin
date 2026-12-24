package com.groove.music.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.groove.music.R

val GrooveBrand = Color(0xFF302875)
val GroovePanel = Color(0xFF211C55)
val GrooveCream = Color(0xFFF6FF8D)
val GrooveLilac = Color(0xFFC5B6FF)
val GroovePrimary = Color(0xFF655CF5)
val GrooveSoftWhite = Color(0xFFFAF8FF)
val GrooveInk = Color(0xFF241C60)
val GrooveMidGrey = Color(0xFFCCC6EF)
val GrooveDeep = Color(0xFF37307F)

private val DarkColors = darkColorScheme(
    primary = GrooveCream,
    onPrimary = GrooveInk,
    primaryContainer = GrooveDeep,
    onPrimaryContainer = GrooveCream,
    secondary = GrooveLilac,
    onSecondary = GrooveInk,
    secondaryContainer = GrooveDeep,
    onSecondaryContainer = GrooveSoftWhite,
    tertiary = GrooveLilac,
    onTertiary = GrooveInk,
    tertiaryContainer = GrooveDeep,
    onTertiaryContainer = GrooveSoftWhite,
    background = GrooveBrand,
    onBackground = GrooveSoftWhite,
    surface = GroovePanel,
    onSurface = GrooveSoftWhite,
    surfaceVariant = GrooveDeep,
    onSurfaceVariant = GrooveMidGrey,
    surfaceContainerLowest = Color(0xFF181436),
    surfaceContainerLow = Color(0xFF241D5E),
    surfaceContainer = GroovePanel,
    surfaceContainerHigh = Color(0xFF2A2467),
    surfaceContainerHighest = GrooveDeep,
    outline = Color(0xFF6257A8),
    outlineVariant = Color(0xFF443C86),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF5445B5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2DCFF),
    onPrimaryContainer = Color(0xFF271E53),
    secondary = Color(0xFF655CF5),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2DCFF),
    onSecondaryContainer = Color(0xFF271E53),
    tertiary = Color(0xFF655CF5),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE2DCFF),
    onTertiaryContainer = Color(0xFF271E53),
    background = Color(0xFFF0EEFF),
    onBackground = Color(0xFF271E53),
    surface = Color.White,
    onSurface = Color(0xFF271E53),
    surfaceVariant = Color(0xFFE2DCFF),
    onSurfaceVariant = Color(0xFF574F79),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F5FF),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0EDFF),
    surfaceContainerHighest = Color(0xFFE6E0FF),
    outline = Color(0xFF8A80B8),
    outlineVariant = Color(0xFFC9C2EA),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

val GrooveShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(38.dp),
)

private val quicksand = FontFamily(
    Font(R.font.quicksand_400, FontWeight(400)),
    Font(R.font.quicksand_500, FontWeight(500)),
    Font(R.font.quicksand_600, FontWeight(600)),
    Font(R.font.quicksand_700, FontWeight(700)),
)

private val base = Typography()
val GrooveTypography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    displayMedium = base.displayMedium.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    displaySmall = base.displaySmall.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    headlineLarge = base.headlineLarge.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    headlineMedium = base.headlineMedium.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    headlineSmall = base.headlineSmall.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    titleLarge = base.titleLarge.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    titleMedium = base.titleMedium.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    titleSmall = base.titleSmall.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    bodyLarge = base.bodyLarge.copy(fontFamily = quicksand, fontWeight = FontWeight(500), letterSpacing = 0.sp),
    bodyMedium = base.bodyMedium.copy(fontFamily = quicksand, fontWeight = FontWeight(500), letterSpacing = 0.sp),
    bodySmall = base.bodySmall.copy(fontFamily = quicksand, fontWeight = FontWeight(500), letterSpacing = 0.sp),
    labelLarge = base.labelLarge.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    labelMedium = base.labelMedium.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
    labelSmall = base.labelSmall.copy(fontFamily = quicksand, fontWeight = FontWeight(700), letterSpacing = 0.sp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GrooveTheme(
    themeMode: String,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    val baseColors = if (dark) DarkColors else LightColors
    val scheme = when (com.groove.music.ui.LocalUiOptions.current.accent) {
        "mint" -> baseColors.copy(primary = if (dark) Color(0xFFA2F6D7) else Color(0xFF006B53))
        "peach" -> baseColors.copy(primary = if (dark) Color(0xFFFFCBAA) else Color(0xFF923E16))
        else -> baseColors
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = GrooveShapes,
        typography = GrooveTypography,
        content = content,
    )
}
