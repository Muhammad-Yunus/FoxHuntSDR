package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.IconCircleBg
import com.example.ui.theme.ShadowAmbientBlue
import com.example.ui.theme.ShadowSpotSoft
import com.example.ui.theme.SkyBluePrimary
import com.example.ui.theme.SkyBlueSoftTint
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.SurfacePureWhite
import java.util.Locale

enum class NavDestination(
    val route: String,
    val label: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector
) {
    HOME("home", "HOME", Icons.Rounded.Home, Icons.Outlined.Home),
    SWEEP("sweep", "SWEEP", Icons.Rounded.Radar, Icons.Outlined.Radar),
    MAP("map", "MAP", Icons.Rounded.Map, Icons.Outlined.Map),
    AR("ar", "AR", Icons.Rounded.ViewInAr, Icons.Outlined.ViewInAr),
    LOGS("logs", "LOGS", Icons.Rounded.Description, Icons.Outlined.Description)
}

/**
 * Pure white borderless card with soft diffuse blue-tinted elevation matching the mockups.
 * Zero borders or outlines.
 */
@Composable
fun BorderlessCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    elevation: Dp = 14.dp,
    containerColor: Color = SurfacePureWhite,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = ShadowAmbientBlue,
                spotColor = ShadowSpotSoft
            )
            .clip(shape)
            .background(containerColor)
    ) {
        content()
    }
}

/**
 * Circular soft ice-blue icon button with guaranteed 48.dp touch target.
 */
@Composable
fun CircularHeaderButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = IconCircleBg,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    badgeDotColor: Color? = null
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        if (badgeDotColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(badgeDotColor)
            )
        }
    }
}

/**
 * Compact pill ON/OFF status switch matching the Home screen hardware cards.
 */
@Composable
fun PillStatusToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onBlueCard: Boolean = false
) {
    val bgColor by animateColorAsState(
        targetValue = when {
            checked && onBlueCard -> Color.White.copy(alpha = 0.28f)
            checked -> SkyBluePrimary
            else -> Color(0xFFE7EEF5)
        },
        label = "toggle_bg"
    )
    val textColor = when {
        checked -> Color.White
        else -> SlateSecondary
    }
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "toggle_thumb"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(26.dp)
                .clip(CircleShape)
                .background(bgColor)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (checked) {
                Text(
                    text = "ON",
                    color = textColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 6.dp, end = 4.dp)
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
                Text(
                    text = "OFF",
                    color = textColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp, end = 6.dp)
                )
            }
        }
    }
    // Keep unused variable referenced cleanly for smooth spring if expanded later
    thumbOffset.value
}

/**
 * Floating white pill Bottom Navigation Bar with active solid #1E98E8 capsule.
 * Explicitly respects WindowInsets.navigationBars so it never overlaps gesture/3-button bars.
 */
@Composable
fun FloatingPillBottomNav(
    currentRoute: String,
    onNavigate: (NavDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .shadow(
                    elevation = 18.dp,
                    shape = RoundedCornerShape(34.dp),
                    ambientColor = ShadowAmbientBlue,
                    spotColor = Color(0x1F0F172A)
                ),
            shape = RoundedCornerShape(34.dp),
            color = SurfacePureWhite.copy(alpha = 0.96f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                NavDestination.entries.forEach { dest ->
                    val selected = currentRoute == dest.route
                    val interaction = remember { MutableInteractionSource() }
                    val capsuleColor by animateColorAsState(
                        targetValue = if (selected) SkyBluePrimary else Color.Transparent,
                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                        label = "nav_capsule"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) Color.White else SlateSecondary,
                        label = "nav_content"
                    )
                    Box(
                        modifier = Modifier
                            .testTag("nav_${dest.route}")
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(capsuleColor)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab
                            ) { onNavigate(dest) }
                            .padding(horizontal = if (selected) 16.dp else 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (selected) dest.activeIcon else dest.inactiveIcon,
                                contentDescription = dest.label,
                                tint = contentColor,
                                modifier = Modifier.size(21.dp)
                            )
                            if (selected) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = dest.label,
                                    color = contentColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.3.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SoftPillChip(
    text: String,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    leadingDotColor: Color? = null,
    containerColor: Color = if (selected) SkyBluePrimary else SurfacePureWhite,
    contentColor: Color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
    shape: Shape = CircleShape
) {
    val clickModifier = if (onClick != null) {
        Modifier
            .minimumInteractiveComponentSize()
            .clickable(role = Role.Button, onClick = onClick)
    } else Modifier

    Row(
        modifier = modifier
            .then(
                if (selected) Modifier.shadow(8.dp, shape, ambientColor = ShadowAmbientBlue, spotColor = ShadowSpotSoft)
                else Modifier.shadow(4.dp, shape, ambientColor = ShadowAmbientBlue, spotColor = ShadowSpotSoft)
            )
            .clip(shape)
            .background(containerColor)
            .then(clickModifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (leadingDotColor != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(leadingDotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun StatusPillBadge(
    text: String,
    backgroundColor: Color = SkyBlueSoftTint,
    textColor: Color = SkyBluePrimary,
    dotColor: Color? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(backgroundColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
        }
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

fun formatFrequencyMhz(freqHz: Long): String {
    return String.format(Locale.US, "%.3f", freqHz / 1_000_000.0)
}

fun formatDbm(dbm: Float?): String {
    return if (dbm == null) "— dBm" else String.format(Locale.US, "%.0f dBm", dbm)
}

fun formatSnr(snrDb: Float?): String {
    return if (snrDb == null) "— dB" else String.format(Locale.US, "%.1f dB", snrDb)
}

fun formatHeading(deg: Float): String {
    val norm = ((deg % 360f) + 360f) % 360f
    return String.format(Locale.US, "%03.0f°", norm)
}

@Composable
fun EmptyDataBanner(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    BorderlessCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(SkyBlueSoftTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SkyBluePrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = SlateMuted
            )
        }
    }
}
