package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsVoice
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.AgentId
import com.example.data.AgentProfile
import com.example.data.AiProviderType
import com.example.data.AuditLogEntry
import com.example.data.AutomationSettings
import com.example.data.ConnectionStatus
import com.example.data.PlatformConnection
import com.example.data.PlatformType
import com.example.data.VoiceLanguage
import com.example.ui.components.agentAccent
import com.example.ui.theme.AgentChiefCyan
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ControlScreen(
    agents: List<AgentProfile>,
    settings: AutomationSettings?,
    connections: List<PlatformConnection>,
    auditLogs: List<AuditLogEntry>,
    connectedAiProvider: AiProviderType,
    connectedAiModel: String,
    connectedAiBaseUrl: String,
    isUpdatingAiKey: Boolean,
    onChangeAiKey: (AiProviderType, String, String, (Boolean, String) -> Unit) -> Unit,
    onDisconnectAiKey: () -> Unit,
    onUpdateAgent: (AgentId, String?, Double?, Double?, VoiceLanguage?, Boolean?) -> Unit,
    onTestVoice: (AgentId) -> Unit,
    onUpdateSettings: (VoiceLanguage?, Boolean?, Boolean?, Long?, String?) -> Unit,
    onVerifyConnection: (PlatformType, String?) -> Unit,
    onDisconnectConnection: (PlatformType) -> Unit,
    onToggleEmergencyStop: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var connectDialogPlatform by remember { mutableStateOf<PlatformType?>(null) }
    var showChangeAiKeyDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("CONTROL & SECURITY", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text("Local device workspace • Direct voice access", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }

        // Governance & Safety
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = AgentChiefCyan, modifier = Modifier.size(18.dp))
                        Text("GOVERNANCE & SAFETY", style = MaterialTheme.typography.labelMedium, color = AgentChiefCyan)
                    }

                    ToggleRow(
                        label = "Require owner approval before publish",
                        checked = settings?.requireOwnerApproval ?: true,
                        onCheckedChange = { onUpdateSettings(null, it, null, null, null) }
                    )
                    ToggleRow(
                        label = "Emergency publishing stop",
                        checked = settings?.emergencyStopActive ?: false,
                        onCheckedChange = onToggleEmergencyStop
                    )
                    ToggleRow(
                        label = "Autonomous queue policy (limited)",
                        checked = settings?.autonomousMode ?: false,
                        onCheckedChange = { onUpdateSettings(null, null, it, null, null) }
                    )

                    Text("Global Voice Language", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = (settings?.typedLanguage ?: VoiceLanguage.AUTO) == lang,
                                onClick = { onUpdateSettings(lang, null, null, null, null) },
                                label = { Text(lang.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AgentChiefCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = AgentChiefCyan
                                )
                            )
                        }
                    }

                    val dailyLimit = (settings?.dailyTaskLimit ?: 25L).toFloat()
                    Text("Daily task limit: ${dailyLimit.toInt()} tasks", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Slider(
                        value = dailyLimit,
                        onValueChange = { onUpdateSettings(null, null, null, it.toLong(), null) },
                        valueRange = 5f..100f,
                        colors = SliderDefaults.colors(thumbColor = AgentChiefCyan, activeTrackColor = AgentChiefCyan)
                    )
                }
            }
        }

        // Official Platform OAuth Connections (Keystore-backed, zero passwords/Firestore secrets)
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Link, contentDescription = null, tint = AgentChiefCyan, modifier = Modifier.size(18.dp))
                        Text("OFFICIAL PLATFORM CONNECTIONS", style = MaterialTheme.typography.labelMedium, color = AgentChiefCyan)
                    }
                    Text(
                        "OAuth tokens are verified directly against official APIs and sealed in the Android Keystore. Never enter passwords.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )

                    PlatformType.entries.forEach { platform ->
                        val conn = connections.firstOrNull { it.typedPlatform == platform }
                        val status = conn?.typedStatus ?: ConnectionStatus.DISCONNECTED
                        val color = when (status) {
                            ConnectionStatus.CONNECTED -> StatusSuccess
                            ConnectionStatus.EXPIRED, ConnectionStatus.ERROR -> StatusDanger
                            ConnectionStatus.DISCONNECTED -> TextMuted
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianCard,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(platform.displayName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                    Text(status.label, style = MaterialTheme.typography.labelSmall, color = color)
                                }
                                if (!conn?.accountName.isNullOrBlank()) {
                                    Text("${conn?.accountName} (${conn?.targetId})", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                                if (!conn?.lastError.isNullOrBlank()) {
                                    Text(conn?.lastError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = StatusDanger)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { connectDialogPlatform = platform },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, AgentChiefCyan.copy(alpha = 0.5f)),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(if (status == ConnectionStatus.CONNECTED) "Re-verify" else "Connect OAuth", style = MaterialTheme.typography.labelLarge, color = AgentChiefCyan)
                                    }
                                    if (status == ConnectionStatus.CONNECTED) {
                                        OutlinedButton(
                                            onClick = { onDisconnectConnection(platform) },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, ObsidianBorder),
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Revoke", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Per-Agent Voice & Enable Controls
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.SettingsVoice, contentDescription = null, tint = AgentChiefCyan, modifier = Modifier.size(18.dp))
                        Text("AGENT VOICES & POWER", style = MaterialTheme.typography.labelMedium, color = AgentChiefCyan)
                    }

                    AgentId.entries.forEach { id ->
                        val profile = agents.firstOrNull { it.typedId == id } ?: AgentProfile(
                            agentId = id.name,
                            displayName = id.displayName,
                            wakeWord = id.defaultWakeWord,
                            platform = id.platformLabel
                        )
                        val accent = agentAccent(id)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianCard,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(id.displayName, style = MaterialTheme.typography.titleSmall, color = accent)
                                        Text("Wake: \"${profile.wakeWord}\"", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    }
                                    IconButton(onClick = { onTestVoice(id) }) {
                                        Icon(Icons.Rounded.VolumeUp, contentDescription = "Test ${id.displayName} voice", tint = accent)
                                    }
                                    Switch(
                                        checked = profile.enabled,
                                        onCheckedChange = { onUpdateAgent(id, null, null, null, null, it) }
                                    )
                                }
                                Text(
                                    "Voice pitch ${"%.2f".format(profile.voicePitch)} • rate ${"%.2f".format(profile.voiceRate)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Encrypted AI API Connection (Keystore-sealed; saved key is never displayed)
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = AgentChiefCyan, modifier = Modifier.size(18.dp))
                            Text("AI API CONNECTION", style = MaterialTheme.typography.labelMedium, color = AgentChiefCyan)
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = StatusSuccess.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "CONNECTED",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusSuccess,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianCard,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${connectedAiProvider.displayName} • $connectedAiModel",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = StatusSuccess,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Key: •••••••••••• (Android Keystore)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            if (connectedAiProvider.requiresBaseUrl && connectedAiBaseUrl.isNotBlank()) {
                                Text(
                                    text = "Endpoint: $connectedAiBaseUrl",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showChangeAiKeyDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AgentChiefCyan.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("change_ai_key_button")
                        ) {
                            Text("Change API Key", style = MaterialTheme.typography.labelLarge, color = AgentChiefCyan)
                        }
                        OutlinedButton(
                            onClick = onDisconnectAiKey,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("disconnect_ai_key_button")
                        ) {
                            Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Disconnect", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        }
                    }
                }
            }
        }

        // Full Audit Log Preview
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SECURITY AUDIT LOG", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    if (auditLogs.isEmpty()) {
                        Text("No audit entries yet.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    } else {
                        auditLogs.take(12).forEach { entry ->
                            val sevColor = when (entry.severity) {
                                "ERROR" -> StatusDanger
                                "WARNING" -> StatusWarning
                                "SUCCESS" -> StatusSuccess
                                else -> AgentChiefCyan
                            }
                            Text(
                                text = "[${entry.agentId}] ${entry.summary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = sevColor.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }

    connectDialogPlatform?.let { platform ->
        var tokenInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { connectDialogPlatform = null },
            containerColor = ObsidianSurface,
            title = { Text("Connect ${platform.displayName}", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste an official OAuth 2.0 access token. It is verified directly against ${platform.displayName}'s API and sealed inside Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("OAuth access token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onVerifyConnection(platform, tokenInput.trim())
                        connectDialogPlatform = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AgentChiefCyan, contentColor = Color(0xFF001C24))
                ) {
                    Text("Verify Token")
                }
            },
            dismissButton = {
                TextButton(onClick = { connectDialogPlatform = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showChangeAiKeyDialog) {
        var selectedProvider by remember { mutableStateOf(connectedAiProvider) }
        var newApiKeyInput by remember { mutableStateOf("") }
        var baseUrlInput by remember(selectedProvider) {
            mutableStateOf(
                if (selectedProvider == connectedAiProvider && connectedAiBaseUrl.isNotBlank()) connectedAiBaseUrl
                else selectedProvider.defaultBaseUrl
            )
        }
        var dialogError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!isUpdatingAiKey) showChangeAiKeyDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Update AI API Key", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter a new API key to validate and replace the encrypted key. Your current saved key is never displayed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiProviderType.entries.forEach { provider ->
                            FilterChip(
                                selected = selectedProvider == provider,
                                onClick = {
                                    selectedProvider = provider
                                    dialogError = null
                                },
                                enabled = !isUpdatingAiKey,
                                label = { Text(provider.displayName, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AgentChiefCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = AgentChiefCyan
                                )
                            )
                        }
                    }
                    if (selectedProvider.requiresBaseUrl) {
                        OutlinedTextField(
                            value = baseUrlInput,
                            onValueChange = { baseUrlInput = it.take(200) },
                            label = { Text("Provider Base URL") },
                            singleLine = true,
                            enabled = !isUpdatingAiKey,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = newApiKeyInput,
                        onValueChange = {
                            newApiKeyInput = it
                            dialogError = null
                        },
                        label = { Text("New API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        enabled = !isUpdatingAiKey,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("change_ai_key_input")
                    )
                    dialogError?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = StatusDanger)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newApiKeyInput.isBlank()) {
                            dialogError = "Please paste a valid API key."
                            return@Button
                        }
                        dialogError = null
                        onChangeAiKey(selectedProvider, newApiKeyInput.trim(), baseUrlInput.trim()) { ok, msg ->
                            if (ok) {
                                newApiKeyInput = ""
                                showChangeAiKeyDialog = false
                            } else {
                                dialogError = msg
                            }
                        }
                    },
                    enabled = !isUpdatingAiKey,
                    colors = ButtonDefaults.buttonColors(containerColor = AgentChiefCyan, contentColor = Color(0xFF001C24)),
                    modifier = Modifier.testTag("save_ai_key_button")
                ) {
                    if (isUpdatingAiKey) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF001C24)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Validate & Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { if (!isUpdatingAiKey) showChangeAiKeyDialog = false },
                    enabled = !isUpdatingAiKey
                ) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
