package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AgentId
import com.example.data.AgentProfile
import com.example.data.AgentState
import com.example.ui.theme.AgentChiefCyan
import com.example.ui.theme.AgentEditorViolet
import com.example.ui.theme.AgentFacebookBlue
import com.example.ui.theme.AgentYoutubeCrimson
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

fun agentAccent(id: AgentId): Color = when (id) {
    AgentId.FACEBOOK -> AgentFacebookBlue
    AgentId.YOUTUBE -> AgentYoutubeCrimson
    AgentId.EDITOR -> AgentEditorViolet
    AgentId.CHIEF -> AgentChiefCyan
}

fun agentIcon(id: AgentId): ImageVector = when (id) {
    AgentId.FACEBOOK -> Icons.Rounded.Public
    AgentId.YOUTUBE -> Icons.Rounded.PlayArrow
    AgentId.EDITOR -> Icons.Rounded.AutoAwesome
    AgentId.CHIEF -> Icons.Rounded.VerifiedUser
}

fun stateTint(state: AgentState, defaultAccent: Color): Color = when (state) {
    AgentState.LISTENING -> StatusSuccess
    AgentState.THINKING, AgentState.EXECUTING, AgentState.REVIEWING -> defaultAccent
    AgentState.WAITING_FOR_APPROVAL -> StatusWarning
    AgentState.COMPLETED -> StatusSuccess
    AgentState.ERROR -> StatusDanger
    AgentState.STANDBY -> TextMuted
}

@Composable
fun AgentOrbCard(
    profile: AgentProfile,
    isSpeaking: Boolean,
    isMicActive: Boolean,
    rmsLevel: Float,
    onTapOrb: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    val agentId = profile.typedId
    val state = profile.typedState
    val accent = agentAccent(agentId)
    val badgeColor = if (isSpeaking) accent else if (isMicActive) StatusSuccess else stateTint(state, accent)

    val infiniteTransition = rememberInfiniteTransition(label = "orb_${agentId.name}")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isSpeaking || isMicActive) 650 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val spin by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )

    val activeGlow = isSpeaking || isMicActive || state in setOf(
        AgentState.THINKING, AgentState.EXECUTING, AgentState.REVIEWING
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = ObsidianSurface,
        border = BorderStroke(
            width = if (activeGlow) 1.5.dp else 1.dp,
            color = if (activeGlow) badgeColor.copy(alpha = 0.72f) else ObsidianBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (profile.enabled) 1f else 0.52f)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onOpenDetail)
            .testTag("agent_card_${agentId.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Platform label + direct voice trigger
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = when {
                            isSpeaking -> "SPEAKING"
                            isMicActive -> "LISTENING"
                            !profile.enabled -> "DISABLED"
                            else -> state.label
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                IconButton(
                    onClick = onTapOrb,
                    enabled = profile.enabled,
                    modifier = Modifier.testTag("agent_mic_${agentId.name.lowercase()}")
                ) {
                    Icon(
                        imageVector = if (isMicActive || isSpeaking) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                        contentDescription = "Speak to ${agentId.displayName}",
                        tint = if (profile.enabled) accent else TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Large circular animated voice orb
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .clickable(enabled = profile.enabled, onClick = onTapOrb)
                    .testTag("agent_orb_${agentId.name.lowercase()}")
            ) {
                Canvas(modifier = Modifier.size(104.dp)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val baseR = size.minDimension * 0.36f
                    val dynamicBoost = if (isMicActive) rmsLevel * 10.dp.toPx() else 0f

                    // Ambient radial halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                badgeColor.copy(alpha = if (activeGlow) 0.36f else 0.16f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = (baseR + 18.dp.toPx()) * pulse + dynamicBoost
                        ),
                        radius = (baseR + 18.dp.toPx()) * pulse + dynamicBoost,
                        center = center
                    )

                    // Outer precision track
                    drawCircle(
                        color = ObsidianBorder.copy(alpha = 0.85f),
                        radius = baseR + 10.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )

                    // Animated sweep arc when active
                    if (activeGlow) {
                        val arcSize = (baseR + 10.dp.toPx()) * 2f
                        drawArc(
                            color = badgeColor,
                            startAngle = spin,
                            sweepAngle = if (isSpeaking || isMicActive) 150f else 110f,
                            useCenter = false,
                            topLeft = Offset(center.x - arcSize / 2f, center.y - arcSize / 2f),
                            size = Size(arcSize, arcSize),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    // Core metallic dark sphere
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.32f),
                                Color(0xFF0A0F1B)
                            ),
                            center = Offset(center.x - baseR * 0.25f, center.y - baseR * 0.25f),
                            radius = baseR * 1.4f
                        ),
                        radius = baseR,
                        center = center
                    )

                    drawCircle(
                        color = accent.copy(alpha = if (activeGlow) 0.9f else 0.45f),
                        radius = baseR,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }

                Icon(
                    imageVector = agentIcon(agentId),
                    contentDescription = agentId.displayName,
                    tint = if (profile.enabled) accent else TextMuted,
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = agentId.shortName,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1
            )
            Text(
                text = "\"${profile.wakeWord}\"",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = profile.platform,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = profile.currentTask,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(StatusSuccess.copy(alpha = 0.8f))
                )
                Text(
                    text = "${profile.tasksCompleted} done",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                if (profile.tasksFailed > 0) {
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = "• ${profile.tasksFailed} err",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusDanger
                    )
                }
            }
        }
    }
}
