package com.flowtype.ai.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowtype.ai.data.model.AppSettings
import com.flowtype.ai.data.model.CleanupMode
import com.flowtype.ai.data.model.LanguageMode
import com.flowtype.ai.data.model.ThemeMode
import com.flowtype.ai.data.model.TranscriptRecord
import com.flowtype.ai.ui.components.GlassSurface
import com.flowtype.ai.ui.components.LanguageSelectorGrid
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PermissionStatus(
    val microphoneGranted: Boolean,
    val overlayGranted: Boolean,
    val notificationsGranted: Boolean,
    val accessibilityConnected: Boolean,
    val bubbleRunning: Boolean
)

@Composable
fun MainScreen(
    settings: AppSettings,
    history: List<TranscriptRecord>,
    permissions: PermissionStatus,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onToggleBubble: (Boolean) -> Unit,
    onResetBubblePosition: () -> Unit,
    onSelectLanguage: (LanguageMode) -> Unit,
    onToggleAiCleanup: (Boolean) -> Unit,
    onSelectCleanupMode: (CleanupMode) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onToggleCloudProcessing: (Boolean) -> Unit,
    onSaveProxyUrl: (String) -> Unit,
    onDeleteRecord: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenInAppDictation: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = "Home") },
                    label = { Text("Home") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.History, contentDescription = "History") },
                    label = { Text("History") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (selectedTab) {
                0 -> HomeTab(
                    settings = settings,
                    permissions = permissions,
                    onRequestMic = onRequestMic,
                    onRequestOverlay = onRequestOverlay,
                    onRequestNotifications = onRequestNotifications,
                    onOpenAccessibility = onOpenAccessibility,
                    onToggleBubble = onToggleBubble,
                    onSelectLanguage = onSelectLanguage,
                    onOpenInAppDictation = onOpenInAppDictation
                )
                1 -> HistoryTab(
                    history = history,
                    onDeleteRecord = onDeleteRecord,
                    onClearHistory = onClearHistory
                )
                else -> SettingsTab(
                    settings = settings,
                    onSelectLanguage = onSelectLanguage,
                    onToggleAiCleanup = onToggleAiCleanup,
                    onSelectCleanupMode = onSelectCleanupMode,
                    onSelectTheme = onSelectTheme,
                    onToggleSaveHistory = onToggleSaveHistory,
                    onToggleCloudProcessing = onToggleCloudProcessing,
                    onSaveProxyUrl = onSaveProxyUrl,
                    onResetBubblePosition = onResetBubblePosition,
                    onClearHistory = onClearHistory
                )
            }
        }
    }
}

@Composable
private fun HomeTab(
    settings: AppSettings,
    permissions: PermissionStatus,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onToggleBubble: (Boolean) -> Unit,
    onSelectLanguage: (LanguageMode) -> Unit,
    onOpenInAppDictation: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "FlowType AI",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Floating voice typing for Bangla, English, and Banglish",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            GlassSurface(cornerRadius = 26.dp) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Floating Assistant Bubble",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (permissions.bubbleRunning) "Active over other apps" else "Hidden",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = permissions.bubbleRunning,
                            onCheckedChange = onToggleBubble
                        )
                    }

                    Button(
                        onClick = onOpenInAppDictation,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Try Voice Popup Here", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Default Dictation Language",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                LanguageSelectorGrid(
                    selectedLanguage = settings.selectedLanguage,
                    onSelect = onSelectLanguage
                )
            }
        }

        item {
            GlassSurface(cornerRadius = 24.dp) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Required Permissions",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    PermissionRow(
                        title = "Microphone",
                        detail = "Records speech only when you tap to dictate.",
                        granted = permissions.microphoneGranted,
                        onAction = onRequestMic
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    PermissionRow(
                        title = "Display Over Other Apps",
                        detail = "Allows the floating bubble and voice popup.",
                        granted = permissions.overlayGranted,
                        onAction = onRequestOverlay
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    PermissionRow(
                        title = "Accessibility Service",
                        detail = "Inserts confirmed text into focused fields.",
                        granted = permissions.accessibilityConnected,
                        onAction = onOpenAccessibility
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    PermissionRow(
                        title = "Notifications",
                        detail = "Shows active status while the bubble is running.",
                        granted = permissions.notificationsGranted,
                        onAction = onRequestNotifications
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    detail: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = detail,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (granted) {
            Text(
                text = "Enabled",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("Allow", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun HistoryTab(
    history: List<TranscriptRecord>,
    onDeleteRecord: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Recording History",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${history.size} saved locally on device",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (history.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onClearHistory,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Clear All", fontSize = 12.sp)
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                GlassSurface(cornerRadius = 22.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "No dictations saved yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Confirmed transcripts will appear here while history saving is enabled.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(history, key = { it.id }) { record ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${record.language.displayLabel} · ${record.cleanupMode.label} · ${formatter.format(Date(record.createdAtMillis))}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = record.finalText,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = { onDeleteRecord(record.id) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete transcript",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    settings: AppSettings,
    onSelectLanguage: (LanguageMode) -> Unit,
    onToggleAiCleanup: (Boolean) -> Unit,
    onSelectCleanupMode: (CleanupMode) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onToggleCloudProcessing: (Boolean) -> Unit,
    onSaveProxyUrl: (String) -> Unit,
    onResetBubblePosition: () -> Unit,
    onClearHistory: () -> Unit
) {
    var proxyInput by remember(settings.proxyBaseUrl) { mutableStateOf(settings.proxyBaseUrl) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            GlassSurface(cornerRadius = 22.dp) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = settings.themeMode == mode
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onSelectTheme(mode) },
                                shape = RoundedCornerShape(9.dp),
                                color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.label,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI Smart Cleanup", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                "Fix grammar, punctuation, and fillers without translating.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = settings.aiCleanupEnabled, onCheckedChange = onToggleAiCleanup)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CleanupMode.entries.forEach { mode ->
                            val selected = settings.cleanupMode == mode
                            OutlinedButton(
                                onClick = { onSelectCleanupMode(mode) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                )
                            ) {
                                Text(mode.label, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            GlassSurface(cornerRadius = 22.dp) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Privacy & Cloud Proxy", style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow Cloud AI Cleanup", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                "Only sends transcript text (never raw audio) to your HTTPS proxy.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.allowCloudProcessing,
                            onCheckedChange = onToggleCloudProcessing
                        )
                    }

                    OutlinedTextField(
                        value = proxyInput,
                        onValueChange = { proxyInput = it },
                        label = { Text("HTTPS Cleanup Proxy URL") },
                        placeholder = { Text("https://your-server.example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { onSaveProxyUrl(proxyInput) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Save Proxy URL")
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save Local History", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                "Store transcripts locally on this device only.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = settings.saveHistory, onCheckedChange = onToggleSaveHistory)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onResetBubblePosition,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Reset Bubble", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onClearHistory,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Delete History", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
