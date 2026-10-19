package com.example.physiodesk

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    primaryContainer = Color(0xFFEAF0FF),     // light blue tint (Up next card, avatars)
    onPrimaryContainer = Color(0xFF1E2E8A),
    inversePrimary = Color(0xFFA9BEFF),       // snackbar action
    secondary = Color(0xFF5F6370),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEAF0FF),   // selected chips, nav indicator
    onSecondaryContainer = Color(0xFF2448C9),
    tertiary = Color(0xFF7A4B00),             // amber = money owed
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFF1D6),
    onTertiaryContainer = Color(0xFF7A4B00),
    background = Color(0xFFF5F5F9),           // --background
    onBackground = Color(0xFF141416),         // --foreground
    surface = Color(0xFFF5F5F9),
    onSurface = Color(0xFF141416),
    surfaceVariant = Color(0xFFECECF2),       // --secondary
    onSurfaceVariant = Color(0xFF5F6370),     // --muted-foreground (a touch darker for legibility)
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),  // --card
    surfaceContainer = Color(0xFFFFFFFF),     // nav bar, menus (--popover)
    surfaceContainerHigh = Color(0xFFFFFFFF), // dialogs (--popover)
    surfaceContainerHighest = Color(0xFFE6E6ED),
    outline = Color(0xFF8A8A95),              // input borders (3:1 contrast)
    outlineVariant = Color(0xFFE6E6EE),       // card borders (design --border)
    error = Color(0xFFD41E3A),                // --destructive
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE3E3),
    onErrorContainer = Color(0xFFB4182F),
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

// Type scale from the Figma Make design (bold headings, slight negative tracking), sized for phones.
private val PhysioDeskTypography = Typography(
    headlineMedium = BaseTypography.headlineMedium.copy(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineSmall = BaseTypography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = BaseTypography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = BaseTypography.titleMedium.copy(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleSmall = BaseTypography.titleSmall.copy(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = BaseTypography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = BaseTypography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = BaseTypography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = BaseTypography.labelLarge.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = BaseTypography.labelMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = BaseTypography.labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
)

// Corners from the design: chips and fields 12, cards 18, dialogs 24. Buttons are pills (see PrimaryButton).
private val PhysioDeskShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** Light, dark, or follow the phone's setting. Saved in Prefs and changed in Profile. */
enum class ThemeMode(val key: String, val label: Int) {
    System("system", R.string.theme_system),
    Light("light", R.string.theme_light),
    Dark("dark", R.string.theme_dark);

    companion object {
        fun of(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: System
    }
}

/** The theme mode in use right now. Changing it re-themes the whole app straight away. */
object ThemeSettings {
    var mode by mutableStateOf(ThemeMode.System)
}

@Composable
fun isAppInDarkTheme(): Boolean = when (ThemeSettings.mode) {
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
    ThemeMode.System -> isSystemInDarkTheme()
}

@Composable
fun PhysioDeskTheme(
    darkTheme: Boolean = isAppInDarkTheme(),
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

/** Extra colours from the Figma Make design that Material roles don't cover. */
class DesignColors(
    val upNextStart: Color,
    val upNextEnd: Color,
    val upNextBorder: Color,
    val attentionBg: Color,
    val attentionBorder: Color,
    val chipBorder: Color,
    val chipSelectedBorder: Color,
    val secondaryButtonBorder: Color,
    val stripeDone: Color,
    val stripeScheduled: Color,
    val navInactive: Color,
    val avatarStart: Color,
    val avatarEnd: Color,
)

@Composable
fun designColors(): DesignColors {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (dark) {
        DesignColors(
            upNextStart = Color(0xFF1C2850), upNextEnd = Color(0xFF1B1F2E), upNextBorder = Color(0xFF2A3766),
            attentionBg = Color(0xFF2A2214), attentionBorder = Color(0xFF4A3A18),
            chipBorder = Color(0xFF34343A), chipSelectedBorder = Color(0xFF3A4E99),
            secondaryButtonBorder = Color(0xFF3A3D4A), stripeDone = Color(0xFF3CC284), stripeScheduled = Color(0xFF6A6A73),
            navInactive = Color(0xFF8A8E98), avatarStart = Color(0xFF26346A), avatarEnd = Color(0xFF1E2747),
        )
    } else {
        DesignColors(
            upNextStart = Color(0xFFEAF0FF), upNextEnd = Color(0xFFF5F7FF), upNextBorder = Color(0xFFDBE4FF),
            attentionBg = Color(0xFFFFFAF0), attentionBorder = Color(0xFFFAE7C5),
            chipBorder = Color(0xFFD8D9E1), chipSelectedBorder = Color(0xFFC9D5FF),
            secondaryButtonBorder = Color(0xFFCDD3E3), stripeDone = Color(0xFF31AD73), stripeScheduled = Color(0xFFA3A3AE),
            navInactive = Color(0xFF8A8E98), avatarStart = Color(0xFFDBE5FF), avatarEnd = Color(0xFFF0F4FF),
        )
    }
}