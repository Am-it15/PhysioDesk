package com.example.physiodesk

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// PhysioDesk theme, from the shadcn-style theme you shared (OKLCH converted to sRGB).
// Blue primary #3A64F2, cool grey background, white cards, 0.4rem radius.

private val LightColors = lightColorScheme(
    primary = Color(0xFF3A64F2),              // --primary
    onPrimary = Color(0xFFFFFFFF),            // --primary-foreground
    primaryContainer = Color(0xFFDFE7FF),     // light blue tint (Up next card, avatars)
    onPrimaryContainer = Color(0xFF1E2E8A),
    inversePrimary = Color(0xFFA9BEFF),       // snackbar action
    secondary = Color(0xFF5F6370),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6ECFF),   // selected chips, nav indicator
    onSecondaryContainer = Color(0xFF2448C9),
    tertiary = Color(0xFF825500),             // amber = money owed
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDDB3),
    onTertiaryContainer = Color(0xFF291800),
    background = Color(0xFFF5F5F9),           // --background
    onBackground = Color(0xFF141416),         // --foreground
    surface = Color(0xFFF5F5F9),
    onSurface = Color(0xFF141416),
    surfaceVariant = Color(0xFFE6E6ED),       // --secondary
    onSurfaceVariant = Color(0xFF5F6370),     // --muted-foreground (a touch darker for legibility)
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),  // --card
    surfaceContainer = Color(0xFFFFFFFF),     // nav bar, menus (--popover)
    surfaceContainerHigh = Color(0xFFFFFFFF), // dialogs (--popover)
    surfaceContainerHighest = Color(0xFFE6E6ED),
    outline = Color(0xFF8A8A95),              // input borders (3:1 contrast)
    outlineVariant = Color(0xFFDBDBE6),       // --border
    error = Color(0xFFD41E3A),                // --destructive
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDEDD),
    onErrorContainer = Color(0xFF831925),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF3A64F2),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF192E72),
    onPrimaryContainer = Color(0xFFD0DEFF),
    inversePrimary = Color(0xFF3A64F2),
    secondary = Color(0xFF9EA2AE),
    onSecondary = Color(0xFF141416),
    secondaryContainer = Color(0xFF1F2A4D),
    onSecondaryContainer = Color(0xFFC9D6FF),
    tertiary = Color(0xFFFFB952),
    onTertiary = Color(0xFF452B00),
    tertiaryContainer = Color(0xFF633F00),
    onTertiaryContainer = Color(0xFFFFDDB3),
    background = Color(0xFF141416),           // --background
    onBackground = Color(0xFFFFFFFF),         // --foreground
    surface = Color(0xFF141416),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF212124),       // --secondary
    onSurfaceVariant = Color(0xFF8A8E96),     // --muted-foreground (lighter for legibility)
    surfaceContainerLowest = Color(0xFF0F0F11),
    surfaceContainerLow = Color(0xFF1B1B1F),  // --card (slightly lifted so cards show)
    surfaceContainer = Color(0xFF1B1B1F),
    surfaceContainerHigh = Color(0xFF1B1B1F),
    surfaceContainerHighest = Color(0xFF212124),
    outline = Color(0xFF6A6A73),
    outlineVariant = Color(0xFF2C2C31),       // --border
    error = Color(0xFFF56668),                // --destructive
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF681A1F),
    onErrorContainer = Color(0xFFFED2CF),
)

private val BaseTypography = Typography()

private val PhysioDeskTypography = Typography(
    headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = BaseTypography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = BaseTypography.labelLarge.copy(fontWeight = FontWeight.Medium, fontSize = 15.sp),
)

// --radius: 0.4rem → sm 2px, md 4px, lg 6px, xl 10px
private val PhysioDeskShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),   // chips
    medium = RoundedCornerShape(6.dp),  // buttons, text fields
    large = RoundedCornerShape(10.dp),  // cards, FAB
    extraLarge = RoundedCornerShape(12.dp), // dialogs
)

@Composable
fun PhysioDeskTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = PhysioDeskTypography,
        shapes = PhysioDeskShapes,
        content = content,
    )
}

/** Status colours. Always shown with a text label, never colour alone. */
enum class StatusTone { Neutral, Active, Success, Warning, Muted, Danger }

class ToneColors(val container: Color, val content: Color)

@Composable
fun toneColors(tone: StatusTone): ToneColors {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    return when (tone) {
        StatusTone.Neutral -> ToneColors(scheme.surfaceVariant, scheme.onSurfaceVariant)
        StatusTone.Active -> ToneColors(scheme.primaryContainer, scheme.onPrimaryContainer)
        StatusTone.Warning -> ToneColors(scheme.tertiaryContainer, scheme.onTertiaryContainer)
        StatusTone.Muted -> ToneColors(scheme.background, scheme.onSurfaceVariant)
        StatusTone.Danger -> ToneColors(scheme.errorContainer, scheme.onErrorContainer)
        StatusTone.Success ->
            if (isDark) ToneColors(Color(0xFF14432E), Color(0xFFB4F0D0))
            else ToneColors(Color(0xFFD7F5E6), Color(0xFF0B5132))
    }
}