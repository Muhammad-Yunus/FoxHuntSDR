package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ExportFormat
import com.example.sensor.OrientationSensorProvider
import com.example.ui.FoxHuntUiState
import com.example.ui.components.BorderlessCard
import com.example.ui.components.CircularHeaderButton
import com.example.ui.components.EmptyDataBanner
import com.example.ui.components.SoftPillChip
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.formatFrequencyMhz
import com.example.ui.components.formatHeading
import com.example.ui.theme.SkyBluePrimary
import com.example.ui.theme.SkyBlueSoftTint
import com.example.ui.theme.SlatePrimary
import com.example.ui.theme.SlateSecondary
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessSoft
import com.example.ui.theme.TabularNumericStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    uiState: FoxHuntUiState,
    onBack: () -> Unit,
    onNewMission: () -> Unit,
    onSelectMission: (Long) -> Unit,
    onDeleteMission: (Long) -> Unit,
    onDeleteBearing: (Long) -> Unit,
    onExport: (android.content.Context, ExportFormat) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                CircularHeaderButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    onClick = onBack,
                    modifier = Modifier.testTag("logs_back_button")
                )
                Text(
                    text = stringResource(R.string.logs_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = SlatePrimary
                )
                CircularHeaderButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "New mission",
                    onClick = onNewMission,
                    containerColor = SkyBluePrimary,
                    tint = Color.White,
                    modifier = Modifier.testTag("logs_new_mission_button")
                )
            }
        }

        // Export Active Mission Card
        item {
            BorderlessCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                elevation = 12.dp
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(SkyBlueSoftTint),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = SkyBluePrimary, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Export Active Mission", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${uiState.bearings.size} bearings • ${uiState.breadcrumbs.size} breadcrumbs",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ExportFormat.entries.forEach { fmt ->
                            SoftPillChip(
                                text = fmt.label,
                                selected = false,
                                containerColor = SkyBlueSoftTint,
                                contentColor = SkyBluePrimary,
                                onClick = { onExport(context, fmt) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_${fmt.ext}")
                            )
                        }
                    }
                }
            }
        }

        // Saved Missions List
        item {
            Text(
                text = "Saved Missions",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (uiState.missions.isEmpty()) {
            item {
                EmptyDataBanner(
                    title = "No saved missions",
                    subtitle = "Tap + to start a new foxhunting mission.",
                    icon = Icons.Rounded.Description
                )
            }
        } else {
            items(uiState.missions, key = { it.id }) { mission ->
                BorderlessCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectMission(mission.id) },
                    cornerRadius = 24.dp,
                    elevation = 10.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = mission.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (mission.isActive) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    StatusPillBadge(
                                        text = "ACTIVE",
                                        backgroundColor = StatusSuccessSoft,
                                        textColor = StatusSuccess
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${formatFrequencyMhz(mission.frequencyHz)} MHz ${mission.modulation} • ${dateFmt.format(Date(mission.createdAtMs))}",
                                style = TabularNumericStyle.copy(fontSize = 12.sp, color = SlateSecondary)
                            )
                        }
                        if (uiState.missions.size > 1) {
                            CircularHeaderButton(
                                icon = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_mission),
                                onClick = { onDeleteMission(mission.id) },
                                containerColor = Color.Transparent,
                                tint = SlateSecondary
                            )
                        }
                    }
                }
            }
        }

        // Bearing Log History
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Bearing History",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (uiState.allBearings.isEmpty()) {
            item {
                EmptyDataBanner(
                    title = "No bearings logged",
                    subtitle = "Captured bearings with GPS accuracy, RSSI, and SNR will appear here.",
                    icon = Icons.Rounded.Navigation
                )
            }
        } else {
            items(uiState.allBearings, key = { it.id }) { bearing ->
                BorderlessCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    elevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(SkyBlueSoftTint),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Navigation,
                                contentDescription = null,
                                tint = SkyBluePrimary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .rotate(bearing.bearingTrueDeg)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${bearing.label} • ${formatHeading(bearing.bearingTrueDeg)} ${
                                    OrientationSensorProvider.cardinalLabel(bearing.bearingTrueDeg)
                                }",
                                style = TabularNumericStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SlatePrimary)
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.5f, %.5f • SNR %.1f dB",
                                    bearing.latitude,
                                    bearing.longitude,
                                    bearing.snrDb
                                ),
                                style = TabularNumericStyle.copy(fontSize = 11.sp, color = SlateSecondary)
                            )
                        }
                        CircularHeaderButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_bearing),
                            onClick = { onDeleteBearing(bearing.id) },
                            containerColor = Color.Transparent,
                            tint = SlateSecondary
                        )
                    }
                }
            }
        }
    }
}
