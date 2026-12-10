package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.control.DeviceStatusSnapshot
import com.example.data.local.VoiceShortcutEntity

private data class QuickControlItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Boolean = false,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
fun ControlsScreen(
    assistantName: String,
    deviceStatus: DeviceStatusSnapshot,
    shortcuts: List<VoiceShortcutEntity>,
    onQuickControl: (actionType: String, target: String?, spoken: String?) -> Unit,
    onRunShortcut: (String) -> Unit,
    onAddShortcut: (trigger: String, command: String, desc: String) -> Unit,
    onDeleteShortcut: (Long) -> Unit,
    onRefreshStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }

    val controls = listOf(
        QuickControlItem(
            title = if (deviceStatus.isTorchOn) "Flashlight ON" else "Flashlight OFF",
            subtitle = "Tap to toggle torch",
            icon = if (deviceStatus.isTorchOn) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
            accent = deviceStatus.isTorchOn,
            testTag = "control_flashlight",
            onClick = {
                val next = !deviceStatus.isTorchOn
                onQuickControl(
                    if (next) "FLASHLIGHT_ON" else "FLASHLIGHT_OFF",
                    null,
                    if (next) "Flashlight on kar di hai." else "Flashlight band kar di hai."
                )
            }
        ),
        QuickControlItem(
            title = "YouTube",
            subtitle = "Open YouTube app",
            icon = Icons.Default.OndemandVideo,
            testTag = "control_youtube",
            onClick = { onQuickControl("OPEN_APP", "youtube", "YouTube khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "Facebook",
            subtitle = "Open Facebook",
            icon = Icons.Default.Public,
            testTag = "control_facebook",
            onClick = { onQuickControl("OPEN_APP", "facebook", "Facebook khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "Phone Call",
            subtitle = "Open dial pad",
            icon = Icons.Default.Phone,
            testTag = "control_dialer",
            onClick = { onQuickControl("DIAL_PHONE", "", "Phone dialer khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "Send SMS",
            subtitle = "Compose message",
            icon = Icons.AutoMirrored.Filled.Message,
            testTag = "control_sms",
            onClick = { onQuickControl("SEND_SMS", "", "Message box khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "WhatsApp",
            subtitle = "Open WhatsApp",
            icon = Icons.Default.Chat,
            testTag = "control_whatsapp",
            onClick = { onQuickControl("OPEN_APP", "whatsapp", "WhatsApp khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "Wi-Fi Panel",
            subtitle = deviceStatus.networkLabel,
            icon = Icons.Default.Wifi,
            testTag = "control_wifi",
            onClick = { onQuickControl("OPEN_WIFI_SETTINGS", null, "Wi-Fi panel khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "Volume Up",
            subtitle = "Current: ${deviceStatus.volumePercent}%",
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            testTag = "control_vol_up",
            onClick = { onQuickControl("VOLUME_UP", null, "Volume badha diya hai.") }
        ),
        QuickControlItem(
            title = "Volume Down",
            subtitle = "Decrease media volume",
            icon = Icons.Default.VolumeDown,
            testTag = "control_vol_down",
            onClick = { onQuickControl("VOLUME_DOWN", null, "Volume kam kar diya hai.") }
        ),
        QuickControlItem(
            title = "Mute Audio",
            subtitle = if (deviceStatus.isMuted) "Currently muted" else "Silence media",
            icon = Icons.AutoMirrored.Filled.VolumeOff,
            accent = deviceStatus.isMuted,
            testTag = "control_mute",
            onClick = { onQuickControl("VOLUME_MUTE", null, "Media mute kar diya hai.") }
        ),
        QuickControlItem(
            title = "Play / Pause",
            subtitle = "Control music player",
            icon = Icons.Default.PlayArrow,
            testTag = "control_media_play",
            onClick = { onQuickControl("MEDIA_PLAY_PAUSE", null, "Media toggle kar diya hai.") }
        ),
        QuickControlItem(
            title = "Next Track",
            subtitle = "Skip current song",
            icon = Icons.Default.SkipNext,
            testTag = "control_media_next",
            onClick = { onQuickControl("MEDIA_NEXT", null, "Agla gaana chala rahi hoon.") }
        ),
        QuickControlItem(
            title = "Bluetooth",
            subtitle = "Open Bluetooth settings",
            icon = Icons.Default.Bluetooth,
            testTag = "control_bluetooth",
            onClick = { onQuickControl("OPEN_BLUETOOTH_SETTINGS", null, "Bluetooth settings khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "Display",
            subtitle = "Brightness & screen",
            icon = Icons.Default.Brightness6,
            testTag = "control_display",
            onClick = { onQuickControl("OPEN_DISPLAY_SETTINGS", null, "Display settings khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "Camera",
            subtitle = "Open camera app",
            icon = Icons.Default.CameraAlt,
            testTag = "control_camera",
            onClick = { onQuickControl("OPEN_APP", "camera", "Camera khol rahi hoon.") }
        ),
        QuickControlItem(
            title = "Quick 5m Timer",
            subtitle = "Start 5 minute timer",
            icon = Icons.Default.Timer,
            testTag = "control_timer",
            onClick = { onQuickControl("SET_TIMER", "$assistantName Timer", "5 minute ka timer set kar rahi hoon.") }
        ),
        QuickControlItem(
            title = "Device Settings",
            subtitle = "All system controls",
            icon = Icons.Default.Settings,
            testTag = "control_settings",
            onClick = { onQuickControl("OPEN_DEVICE_SETTINGS", null, "Mobile settings khol rahi hoon.") }
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.Center)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            text = "Mobile Controls",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Tap any control or command $assistantName by voice",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onRefreshStatus,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh device status",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Live Telemetry Strip
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        TelemetryBadge(
                            icon = if (deviceStatus.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                            label = "Battery",
                            value = "${deviceStatus.batteryPercent}%",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        TelemetryBadge(
                            icon = Icons.AutoMirrored.Filled.VolumeUp,
                            label = "Volume",
                            value = "${deviceStatus.volumePercent}%",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        TelemetryBadge(
                            icon = Icons.Default.Wifi,
                            label = "Network",
                            value = deviceStatus.networkLabel.substringBefore(" "),
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }

            // 2-Column Quick Controls Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    controls.chunked(2).forEach { pair ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            pair.forEach { item ->
                                ControlTileCard(
                                    item = item,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Custom Voice Shortcuts Section
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Custom Voice Shortcuts",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Save trigger phrases for $assistantName to execute automatically",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_shortcut_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add")
                    }
                }
            }

            if (shortcuts.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    ) {
                        Text(
                            text = "No custom shortcuts yet. Tap \"Add\" to create your own phrase like \"Good Morning\" -> \"YouTube kholo\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(shortcuts, key = { it.id }) { shortcut ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRunShortcut(shortcut.commandPrompt) }
                                .padding(14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "\"${shortcut.triggerPhrase}\"",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = shortcut.commandPrompt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = { onDeleteShortcut(shortcut.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete shortcut",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddShortcutDialog(
            assistantName = assistantName,
            onDismiss = { showAddDialog = false },
            onSave = { trigger, command ->
                onAddShortcut(trigger, command, "Custom voice trigger")
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun TelemetryBadge(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ControlTileCard(
    item: QuickControlItem,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (item.accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .border(
                width = 1.dp,
                color = if (item.accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(18.dp)
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = item.onClick)
            .testTag(item.testTag)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.title,
                tint = if (item.accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AddShortcutDialog(
    assistantName: String,
    onDismiss: () -> Unit,
    onSave: (trigger: String, command: String) -> Unit
) {
    var trigger by remember { mutableStateOf("") }
    var command by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Voice Shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = trigger,
                    onValueChange = { trigger = it },
                    label = { Text("When I say… (e.g. Good Morning)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("$assistantName runs… (e.g. YouTube kholo)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(trigger, command) },
                enabled = trigger.isNotBlank() && command.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
