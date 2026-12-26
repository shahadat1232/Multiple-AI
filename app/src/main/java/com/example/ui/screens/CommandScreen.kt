package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AgentId
import com.example.data.AgentProfile
import com.example.data.AuditLogEntry
import com.example.data.AutomationSettings
import com.example.data.ConnectionStatus
import com.example.data.Deliverable
import com.example.data.PlatformConnection
import com.example.data.PlatformType
import com.example.data.QualityState
import com.example.ui.components.AgentOrbCard
import com.example.ui.theme.AgentChiefCyan
import com.example.ui.theme.AgentFacebookBlue
import com.example.ui.theme.AgentYoutubeCrimson
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.VoiceStatus

@Composable
fun CommandScreen(
    agents: List<AgentProfile>,
    settings: AutomationSettings?,
    connections: List<PlatformConnection>,
    deliverables: List<Deliverable>,
    auditLogs: List<AuditLogEntry>,
    voiceStatus: VoiceStatus,
    onTapAgentMic: (AgentId) -> Unit,
    onOpenAgentDetail: (AgentId) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onStopAllTasks: () -> Unit,
    onToggleEmergencyStop: (Boolean) -> Unit,
    onPlayChiefReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val emergencyActive = settings?.emergencyStopActive == true
    val fbConnected = connections.firstOrNull { it.typedPlatform == PlatformType.FACEBOOK }?.typedStatus == ConnectionStatus.CONNECTED
    val ytConnected = connections.firstOrNull { it.typedPlatform == PlatformType.YOUTUBE }?.typedStatus == ConnectionStatus.CONNECTED
    val pendingCount = deliverables.count { it.typedQualityState == QualityState.PENDING_REVIEW }

    val orderedAgents = AgentId.entries.map { id ->
        agents.firstOrNull { it.typedId == id } ?: AgentProfile(
            agentId = id.name,
            displayName = id.displayName,
            wakeWord = id.defaultWakeWord,
            platform = id.platformLabel
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Emergency Stop
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "FOUR-MIND AI",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = if (voiceStatus.listening) {
                            voiceStatus.activeMicAgent?.let { "Listening to ${it.displayName}..." }
                                ?: "Standby wake-word array active"
                        } else if (voiceStatus.speaking) {
                            "${voiceStatus.speakingAgent?.displayName ?: "Agent"} speaking..."
                        } else {
                            "Voice-first multi-agent command deck"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (voiceStatus.listening) StatusSuccess else TextSecondary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (emergencyActive) StatusDanger.copy(alpha = 0.2f) else ObsidianCard,
                    border = BorderStroke(1.dp, if (emergencyActive) StatusDanger else ObsidianBorder),
                    onClick = { onToggleEmergencyStop(!emergencyActive) },
                    modifier = Modifier.testTag("emergency_stop_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (emergencyActive) Icons.Rounded.Block else Icons.Rounded.Shield,
                            contentDescription = "Emergency publishing stop",
                            tint = if (emergencyActive) StatusDanger else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (emergencyActive) "STOP ON" else "E-STOP",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (emergencyActive) StatusDanger else TextPrimary
                        )
                    }
                }
            }
        }

        // Compact Status Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusChip(
                    label = if (fbConnected) "FB LIVE" else "FB OAUTH",
                    color = if (fbConnected) AgentFacebookBlue else TextMuted,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    label = if (ytConnected) "YT LIVE" else "YT OAUTH",
                    color = if (ytConnected) AgentYoutubeCrimson else TextMuted,
                    modifier = Modifier.weight(1f)
                )
                StatusChip(
                    label = "$pendingCount REVIEW",
                    color = if (pendingCount > 0) StatusWarning else AgentChiefCyan,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (emergencyActive) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StatusDanger.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, StatusDanger.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = StatusDanger)
                        Text(
                            text = "Emergency Publishing Stop is active. All external uploads are frozen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }
        }

        // Exactly FOUR Independent Agent Orbs in a 2×2 command grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val fb = orderedAgents[0]
                    val yt = orderedAgents[1]
                    AgentOrbCard(
                        profile = fb,
                        isSpeaking = voiceStatus.speaking && voiceStatus.speakingAgent == AgentId.FACEBOOK,
                        isMicActive = voiceStatus.listening && voiceStatus.activeMicAgent == AgentId.FACEBOOK,
                        rmsLevel = voiceStatus.rmsLevel,
                        onTapOrb = { onTapAgentMic(AgentId.FACEBOOK) },
                        onOpenDetail = { onOpenAgentDetail(AgentId.FACEBOOK) },
                        modifier = Modifier.weight(1f)
                    )
                    AgentOrbCard(
                        profile = yt,
                        isSpeaking = voiceStatus.speaking && voiceStatus.speakingAgent == AgentId.YOUTUBE,
                        isMicActive = voiceStatus.listening && voiceStatus.activeMicAgent == AgentId.YOUTUBE,
                        rmsLevel = voiceStatus.rmsLevel,
                        onTapOrb = { onTapAgentMic(AgentId.YOUTUBE) },
                        onOpenDetail = { onOpenAgentDetail(AgentId.YOUTUBE) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val editor = orderedAgents[2]
                    val chief = orderedAgents[3]
                    AgentOrbCard(
                        profile = editor,
                        isSpeaking = voiceStatus.speaking && voiceStatus.speakingAgent == AgentId.EDITOR,
                        isMicActive = voiceStatus.listening && voiceStatus.activeMicAgent == AgentId.EDITOR,
                        rmsLevel = voiceStatus.rmsLevel,
                        onTapOrb = { onTapAgentMic(AgentId.EDITOR) },
                        onOpenDetail = { onOpenAgentDetail(AgentId.EDITOR) },
                        modifier = Modifier.weight(1f)
                    )
                    AgentOrbCard(
                        profile = chief,
                        isSpeaking = voiceStatus.speaking && voiceStatus.speakingAgent == AgentId.CHIEF,
                        isMicActive = voiceStatus.listening && voiceStatus.activeMicAgent == AgentId.CHIEF,
                        rmsLevel = voiceStatus.rmsLevel,
                        onTapOrb = { onTapAgentMic(AgentId.CHIEF) },
                        onOpenDetail = { onOpenAgentDetail(AgentId.CHIEF) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Global Voice Control Dock (Physical Mic, Stop All, Chief Spoken Report)
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            voiceStatus.listening -> StatusSuccess
                                            voiceStatus.speaking -> AgentChiefCyan
                                            else -> TextMuted
                                        }
                                    )
                            )
                            Text(
                                text = when {
                                    voiceStatus.wakeWordStandby -> "Wake-Word Array Active"
                                    voiceStatus.listening -> "Microphone Capturing"
                                    voiceStatus.speaking -> "Voice Response Active"
                                    else -> "Global Voice Control"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                        }

                        FilledTonalIconButton(
                            onClick = { onToggleWakeWord(!voiceStatus.wakeWordStandby && !voiceStatus.listening) },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (voiceStatus.wakeWordStandby || voiceStatus.listening) {
                                    StatusSuccess.copy(alpha = 0.22f)
                                } else ObsidianCard,
                                contentColor = if (voiceStatus.wakeWordStandby || voiceStatus.listening) StatusSuccess else TextPrimary
                            ),
                            modifier = Modifier.testTag("global_mic_toggle")
                        ) {
                            Icon(
                                imageVector = when {
                                    voiceStatus.wakeWordStandby -> Icons.Rounded.GraphicEq
                                    voiceStatus.listening -> Icons.Rounded.MicOff
                                    else -> Icons.Rounded.Mic
                                },
                                contentDescription = "Toggle continuous wake-word microphone"
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onPlayChiefReport,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AgentChiefCyan,
                                contentColor = Color(0xFF001C24)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("chief_spoken_report_button")
                        ) {
                            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Spoken Report", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onStopAllTasks,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("stop_all_tasks_button")
                        ) {
                            Icon(Icons.Rounded.StopCircle, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop All", style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Compact non-interactive system event log (NOT a chatbox)
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "SYSTEM EVENT LOG",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    if (auditLogs.isEmpty()) {
                        Text(
                            text = "No events recorded yet. Tap an agent orb or say its wake word.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    } else {
                        auditLogs.take(4).forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.agentId,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when (entry.severity) {
                                        "ERROR" -> StatusDanger
                                        "WARNING" -> StatusWarning
                                        "SUCCESS" -> StatusSuccess
                                        else -> AgentChiefCyan
                                    },
                                    modifier = Modifier.width(64.dp),
                                    maxLines = 1
                                )
                                Text(
                                    text = entry.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

@Composable
private fun StatusChip(label: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}
