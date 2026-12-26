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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.ConnectionStatus
import com.example.data.Deliverable
import com.example.data.PlatformConnection
import com.example.data.QualityState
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
import java.io.File

@Composable
fun ReviewScreen(
    deliverables: List<Deliverable>,
    connections: List<PlatformConnection>,
    inspectingId: String?,
    emergencyStopActive: Boolean,
    onInspect: (Deliverable) -> Unit,
    onApprove: (Deliverable) -> Unit,
    onRequestRevision: (Deliverable, String) -> Unit,
    onReject: (Deliverable) -> Unit,
    onPublish: (Deliverable) -> Unit,
    onDelete: (Deliverable) -> Unit,
    onSpeakSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf<QualityState?>(null) }

    val filtered = remember(deliverables, selectedFilter) {
        if (selectedFilter == null) deliverables
        else deliverables.filter { it.typedQualityState == selectedFilter }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("CHIEF REVIEW GATE", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(
                        "Exclusive publishing authority • 12-point inspection",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                IconButton(
                    onClick = onSpeakSummary,
                    modifier = Modifier.testTag("review_speak_summary_button")
                ) {
                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "Speak Chief summary", tint = AgentChiefCyan)
                }
            }
        }

        // State Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == null,
                    onClick = { selectedFilter = null },
                    label = { Text("All (${deliverables.size})", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AgentChiefCyan.copy(alpha = 0.2f),
                        selectedLabelColor = AgentChiefCyan
                    )
                )
                listOf(
                    QualityState.PENDING_REVIEW,
                    QualityState.NEEDS_REVISION,
                    QualityState.APPROVED,
                    QualityState.PUBLISHED,
                    QualityState.FAILED
                ).forEach { state ->
                    val count = deliverables.count { it.typedQualityState == state }
                    FilterChip(
                        selected = selectedFilter == state,
                        onClick = { selectedFilter = if (selectedFilter == state) null else state },
                        label = { Text("${state.label} ($count)", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AgentChiefCyan.copy(alpha = 0.2f),
                            selectedLabelColor = AgentChiefCyan
                        )
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = TextMuted, modifier = Modifier.size(36.dp))
                        Text("Review Queue Clear", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "Speak to Facebook, YouTube, or Creative Editor to submit deliverables for Chief Supervisor inspection.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.docId }) { item ->
                val conn = connections.firstOrNull { it.typedPlatform == item.typedPlatform }
                val isConnected = conn?.typedStatus == ConnectionStatus.CONNECTED
                DeliverableCard(
                    deliverable = item,
                    platformConnected = isConnected,
                    isInspecting = inspectingId == item.docId,
                    emergencyStopActive = emergencyStopActive,
                    onInspect = { onInspect(item) },
                    onApprove = { onApprove(item) },
                    onRequestRevision = { onRequestRevision(item, "Refine clarity, metadata completeness, and policy compliance.") },
                    onReject = { onReject(item) },
                    onPublish = { onPublish(item) },
                    onDelete = { onDelete(item) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

@Composable
private fun DeliverableCard(
    deliverable: Deliverable,
    platformConnected: Boolean,
    isInspecting: Boolean,
    emergencyStopActive: Boolean,
    onInspect: () -> Unit,
    onApprove: () -> Unit,
    onRequestRevision: () -> Unit,
    onReject: () -> Unit,
    onPublish: () -> Unit,
    onDelete: () -> Unit
) {
    val qState = deliverable.typedQualityState
    val statusColor = when (qState) {
        QualityState.APPROVED, QualityState.PUBLISHED -> StatusSuccess
        QualityState.NEEDS_REVISION, QualityState.PENDING_REVIEW -> StatusWarning
        QualityState.REJECTED, QualityState.FAILED -> StatusDanger
        QualityState.PUBLISHING -> AgentChiefCyan
    }
    val sourceColor = agentAccent(deliverable.typedSourceAgent)
    val mediaFile = deliverable.mediaFilePath?.let { File(it) }?.takeIf { it.exists() }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("deliverable_card_${deliverable.docId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(8.dp), color = statusColor.copy(alpha = 0.16f)) {
                        Text(
                            text = qState.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(8.dp), color = sourceColor.copy(alpha = 0.14f)) {
                        Text(
                            text = "${deliverable.sourceAgent} → ${deliverable.platform}",
                            style = MaterialTheme.typography.labelSmall,
                            color = sourceColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (qState != QualityState.PUBLISHED) {
                    IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_deliverable_${deliverable.docId}")) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete draft", tint = TextMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Real local image preview if attached
            if (mediaFile != null && deliverable.mediaMimeType?.startsWith("image/") == true) {
                AsyncImage(
                    model = mediaFile,
                    contentDescription = deliverable.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }

            Text(deliverable.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(
                text = deliverable.body,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (!deliverable.mediaSummary.isNullOrBlank()) {
                Text(
                    text = if (deliverable.mediaValidated) "Media verified: ${deliverable.mediaSummary}" else deliverable.mediaSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (deliverable.mediaValidated) StatusSuccess else StatusWarning
                )
            }

            // Chief inspection summary
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("CHIEF INSPECTION", style = MaterialTheme.typography.labelSmall, color = AgentChiefCyan)
                        Text(
                            text = if (deliverable.inspectionScore > 0) "${deliverable.inspectionScore}/100" else "UNSCORED",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (deliverable.inspectionScore >= 75) StatusSuccess else TextMuted
                        )
                    }
                    Text(deliverable.inspectionNotes, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    if (!deliverable.revisionInstructions.isNullOrBlank()) {
                        Text("Revision: ${deliverable.revisionInstructions}", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                    }
                    if (!deliverable.publishError.isNullOrBlank()) {
                        Text("Publish gate: ${deliverable.publishError}", style = MaterialTheme.typography.labelSmall, color = StatusDanger)
                    }
                    if (!deliverable.externalPostId.isNullOrBlank()) {
                        Text("Verified external ID: ${deliverable.externalPostId}", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                    }
                }
            }

            // Actions (strictly respecting terminal PUBLISHED state)
            if (qState != QualityState.PUBLISHED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onInspect,
                        enabled = !isInspecting,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AgentChiefCyan.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("inspect_deliverable_${deliverable.docId}")
                    ) {
                        if (isInspecting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AgentChiefCyan)
                        } else {
                            Icon(Icons.Rounded.FactCheck, contentDescription = null, tint = AgentChiefCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Inspect", style = MaterialTheme.typography.labelLarge, color = AgentChiefCyan)
                        }
                    }

                    if (!deliverable.approvedByOwner && qState != QualityState.REJECTED) {
                        Button(
                            onClick = onApprove,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = StatusSuccess, contentColor = Color(0xFF022C22)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("approve_deliverable_${deliverable.docId}")
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Approve", style = MaterialTheme.typography.labelLarge)
                        }
                    } else if (deliverable.approvedByOwner) {
                        Button(
                            onClick = onPublish,
                            enabled = !emergencyStopActive,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (platformConnected) AgentChiefCyan else ObsidianCard,
                                contentColor = if (platformConnected) Color(0xFF001C24) else TextSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("publish_deliverable_${deliverable.docId}")
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (platformConnected) "Publish" else "Needs OAuth", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRequestRevision,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Rounded.RateReview, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Revise", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    }
                    OutlinedButton(
                        onClick = onReject,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, tint = StatusDanger, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reject", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    }
                }
            }
        }
    }
}
