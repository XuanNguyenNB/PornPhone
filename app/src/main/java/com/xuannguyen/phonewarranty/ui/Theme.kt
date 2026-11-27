package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xuannguyen.phonewarranty.R
import com.xuannguyen.phonewarranty.logic.WarrantyStatus

/** Brand orange. Too light for text on white, so light theme uses it as a container color, not `primary`. */
val Orange = Color(0xFFFF9900)

private val LightColors = lightColorScheme(
    primary = Color(0xFF9A5B00), onPrimary = Color.White,
    primaryContainer = Orange, onPrimaryContainer = Color(0xFF1F1100),
    secondary = Color(0xFF6F5B48), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF8E0CA), onSecondaryContainer = Color(0xFF281808),
    tertiary = Color(0xFF3F6A3A), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC6EDBC), onTertiaryContainer = Color(0xFF0B2109),
    background = Color(0xFFFFF8F4), onBackground = Color(0xFF211A15),
    surface = Color(0xFFFFF8F4), onSurface = Color(0xFF211A15),
    surfaceVariant = Color(0xFFF2DFD2), onSurfaceVariant = Color(0xFF52443A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFF1E7),
    surfaceContainer = Color(0xFFFAEBE0), surfaceContainerHigh = Color(0xFFF4E5DA),
    surfaceContainerHighest = Color(0xFFEEDFD4),
    outline = Color(0xFF85736A), outlineVariant = Color(0xFFD9C4B8),
    inverseSurface = Color(0xFF372F29), inverseOnSurface = Color(0xFFFDEEE4), inversePrimary = Color(0xFFFFB866),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB866), onPrimary = Color(0xFF4A2800),
    primaryContainer = Orange, onPrimaryContainer = Color(0xFF1F1100),
    secondary = Color(0xFFDFC2A8), onSecondary = Color(0xFF3F2D1C),
    secondaryContainer = Color(0xFF574431), onSecondaryContainer = Color(0xFFFCDEC3),
    tertiary = Color(0xFFABD1A1), onTertiary = Color(0xFF173715),
    tertiaryContainer = Color(0xFF2B4F28), onTertiaryContainer = Color(0xFFC6EDBC),
    background = Color(0xFF121010), onBackground = Color(0xFFEDE1D9),
    surface = Color(0xFF121010), onSurface = Color(0xFFEDE1D9),
    surfaceVariant = Color(0xFF52443A), onSurfaceVariant = Color(0xFFD9C4B8),
    surfaceContainerLowest = Color(0xFF0C0A09), surfaceContainerLow = Color(0xFF1B1816),
    surfaceContainer = Color(0xFF201C1A), surfaceContainerHigh = Color(0xFF2B2624),
    surfaceContainerHighest = Color(0xFF36312E),
    outline = Color(0xFFA18E83), outlineVariant = Color(0xFF52443A),
    inverseSurface = Color(0xFFEDE1D9), inverseOnSurface = Color(0xFF372F29), inversePrimary = Color(0xFF9A5B00),
)

private val BeVietnam = FontFamily(
    Font(R.font.bevietnampro_regular, FontWeight.Normal),
    Font(R.font.bevietnampro_medium, FontWeight.Medium),
    Font(R.font.bevietnampro_semibold, FontWeight.SemiBold),
    Font(R.font.bevietnampro_bold, FontWeight.Bold),
    Font(R.font.bevietnampro_extrabold, FontWeight.ExtraBold),
)

private fun TextStyle.be(weight: FontWeight? = null) = copy(fontFamily = BeVietnam, fontWeight = weight ?: fontWeight)

private val AppTypography = Typography().run {
    copy(
        displayLarge = displayLarge.be(FontWeight.Bold), displayMedium = displayMedium.be(FontWeight.Bold),
        displaySmall = displaySmall.be(FontWeight.Bold),
        headlineLarge = headlineLarge.be(FontWeight.Bold), headlineMedium = headlineMedium.be(FontWeight.Bold),
        headlineSmall = headlineSmall.be(FontWeight.SemiBold),
        titleLarge = titleLarge.be(FontWeight.SemiBold), titleMedium = titleMedium.be(FontWeight.SemiBold),
        titleSmall = titleSmall.be(FontWeight.SemiBold),
        bodyLarge = bodyLarge.be(), bodyMedium = bodyMedium.be(), bodySmall = bodySmall.be(),
        labelLarge = labelLarge.be(FontWeight.SemiBold), labelMedium = labelMedium.be(FontWeight.Medium),
        labelSmall = labelSmall.be(FontWeight.Medium),
    )
}

/** Big tabular numbers for money, so columns of amounts line up. */
val MoneyStyle = TextStyle(fontFamily = BeVietnam, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, fontFeatureSettings = "tnum")

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

fun appColors(dark: Boolean): ColorScheme = if (dark) DarkColors else LightColors

@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = MaterialExpressiveTheme(
    colorScheme = appColors(dark),
    // Spring-based motion: buttons squish, sheets and lists settle with a little bounce.
    motionScheme = MotionScheme.expressive(),
    shapes = AppShapes,
    typography = AppTypography,
    content = content,
)

fun WarrantyStatus.color(): Color = when (this) {
    WarrantyStatus.INACTIVE -> Color(0xFF8A7F78)
    WarrantyStatus.ACTIVE -> Color(0xFF2E9D4F)
    WarrantyStatus.EXPIRING -> Color(0xFFE08A00)
    WarrantyStatus.EXPIRED -> Color(0xFFD93025)
    WarrantyStatus.REVOKED -> Color(0xFF8E5CC9)
}
