package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AgentId
import com.example.data.AgentPermissionRegistry
import com.example.data.AgentProfile
import com.example.data.AgentTask
import com.example.ui.components.agentAccent
import com.example.ui.components.agentIcon
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentDetailSheet(
    profile: AgentProfile,
    tasks: List<AgentTask>,
    onDismiss: () -> Unit,
    onSpeakNow: (AgentId) -> Unit,
    onTestVoice: (AgentId) -> Unit,
    onQuickVoiceAction: (AgentId, String) -> Unit
) {
    val agentId = profile.typedId
    val accent = agentAccent(agentId)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val agentTasks = tasks.filter { it.typedAgent == agentId }.take(6)

    val quickActions = when (agentId) {
        AgentId.FACEBOOK -> listOf(
            "Prepare today's Facebook marketing plan and draft one post",
            "Suggest three engaging Facebook post ideas for my audience",
            "Summarize my Facebook Page readiness and pending approvals"
        )
        AgentId.YOUTUBE -> listOf(
            "Prepare a YouTube video upload package with title, description, and tags",
            "Outline a high-retention YouTube video script concept",
            "Check my YouTube channel connection and pending video queue"
        )
        AgentId.EDITOR -> listOf(
            "Create a video editing and subtitle checklist for a vertical reel",
            "Draft thumbnail composition specs for a 16:9 tech video",
            "Review export validation requirements before sending to Chief"
        )
        AgentId.CHIEF -> listOf(
            "Give me a verified executive spoken report on all queues",
            "Audit system safety, approval rules, and connection status",
            "Summarize any items awaiting revision or owner approval"
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = accent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = agentIcon(agentId),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier
                            .padding(12.dp)
                            .size(26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(agentId.displayName, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("Wake word: \"${profile.wakeWord}\" • ${profile.platform}", style = MaterialTheme.typography.labelSmall, color = accent)
                }
            }

            Text(agentId.roleSummary, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        onDismiss()
                        onSpeakNow(agentId)
                    },
                    enabled = profile.enabled,
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF06070B)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("sheet_speak_${agentId.name.lowercase()}")
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Speak Command", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = { onTestVoice(agentId) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("sheet_voice_test_${agentId.name.lowercase()}")
                ) {
                    Icon(Icons.Rounded.VolumeUp, contentDescription = "Test voice", tint = TextPrimary, modifier = Modifier.size(18.dp))
                }
            }

            // Structured permission boundary box
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                        Text("ISOLATED PERMISSION BOUNDARY", style = MaterialTheme.typography.labelSmall, color = accent)
                    }
                    Text(agentId.boundaryRule, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text(
                        text = "Tools: " + AgentPermissionRegistry.allowedTools(agentId).joinToString(" • ") { it.name.lowercase().replace('_', ' ') },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            Text("VOICE-TRIGGERED WORKFLOWS", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            quickActions.forEachIndexed { idx, prompt ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    onClick = {
                        onDismiss()
                        onQuickVoiceAction(agentId, prompt)
                    },
                    enabled = profile.enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_action_${agentId.name.lowercase()}_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                        Text(prompt, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                }
            }

            HorizontalDivider(color = ObsidianBorder)
            Text("RECENT TASK HISTORY", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            if (agentTasks.isEmpty()) {
                Text("No completed or queued tasks for ${agentId.shortName} yet.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            } else {
                agentTasks.forEach { task ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = task.typedStatus.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (task.status) {
                                "COMPLETED" -> StatusSuccess
                                "FAILED" -> com.example.ui.theme.StatusDanger
                                else -> accent
                            }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
