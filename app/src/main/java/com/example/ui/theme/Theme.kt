package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FoxHuntLightColorScheme = lightColorScheme(
    primary = SkyBluePrimary,
    onPrimary = SurfacePureWhite,
    primaryContainer = SkyBlueSoftTint,
    onPrimaryContainer = SkyBluePrimary,
    secondary = SkyBlueGradientEnd,
    onSecondary = SurfacePureWhite,
    secondaryContainer = SkyBlueSoftTint,
    onSecondaryContainer = SlatePrimary,
    tertiary = StatusSuccess,
    onTertiary = SurfacePureWhite,
    tertiaryContainer = StatusSuccessSoft,
    onTertiaryContainer = StatusSuccess,
    background = IceBlueBackground,
    onBackground = SlatePrimary,
    surface = SurfacePureWhite,
    onSurface = SlatePrimary,
    surfaceVariant = SkyBlueSoftTint,
    onSurfaceVariant = SlateSecondary,
    outline = SkyBlueSoftBorder,
    outlineVariant = TrackIceBlue,
    error = StatusDanger,
    onError = SurfacePureWhite,
    errorContainer = StatusDangerSoft,
    onErrorContainer = StatusDanger
)

val FoxHuntShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FoxHuntTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FoxHuntLightColorScheme,
        typography = FoxHuntTypography,
        shapes = FoxHuntShapes,
        content = content
    )
}
