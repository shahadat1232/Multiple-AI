package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.ExportFormat
import com.example.data.PlatformType
import com.example.data.TrendTopic
import com.example.ui.theme.AgentChiefCyan
import com.example.ui.theme.AgentEditorViolet
import com.example.ui.theme.AgentFacebookBlue
import com.example.ui.theme.AgentYoutubeCrimson
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.StudioUiState
import java.io.File

@Composable
fun StudioScreen(
    studioState: StudioUiState,
    trends: List<TrendTopic>,
    isResearchingTrends: Boolean,
    onPickImage: (android.net.Uri?) -> Unit,
    onPickVideo: (android.net.Uri?) -> Unit,
    onExportImage: (ExportFormat, String, String) -> Unit,
    onTrimVideo: (Long, Long) -> Unit,
    onSubmitToChief: (String, String, PlatformType) -> Unit,
    onDiscoverTrends: (PlatformType, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFormat by remember { mutableStateOf(ExportFormat.YOUTUBE_THUMBNAIL) }
    var headline by remember { mutableStateOf("") }
    var badge by remember { mutableStateOf("") }
    var trendPlatform by remember { mutableStateOf(PlatformType.YOUTUBE) }
    var trendNiche by remember { mutableStateOf("") }
    var trimEndSeconds by remember { mutableFloatStateOf(15f) }

    // Zero-permission Android Photo Picker (Google Play policy compliant)
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> onPickImage(uri) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> onPickVideo(uri) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("CREATIVE STUDIO", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    "Real on-device editing & validation • Delivers to Chief (never publishes directly)",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Media Picker Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AgentEditorViolet.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("studio_pick_image")
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, tint = AgentEditorViolet, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Image", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                }

                OutlinedButton(
                    onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AgentYoutubeCrimson.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("studio_pick_video")
                ) {
                    Icon(Icons.Rounded.VideoLibrary, contentDescription = null, tint = AgentYoutubeCrimson, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick Video", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                }
            }
        }

        // Image Composer Card
        if (studioState.selectedImageUri != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("IMAGE RESIZE & OVERLAY", style = MaterialTheme.typography.labelMedium, color = AgentEditorViolet)
                        AsyncImage(
                            model = studioState.selectedImageUri,
                            contentDescription = "Selected source image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExportFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = selectedFormat == fmt,
                                    onClick = { selectedFormat = fmt },
                                    label = { Text(fmt.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AgentEditorViolet.copy(alpha = 0.24f),
                                        selectedLabelColor = TextPrimary
                                    )
                                )
                            }
                        }
                        OutlinedTextField(
                            value = headline,
                            onValueChange = { headline = it.take(80) },
                            label = { Text("Overlay headline") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("studio_headline_input")
                        )
                        OutlinedTextField(
                            value = badge,
                            onValueChange = { badge = it.take(24) },
                            label = { Text("Corner badge label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onExportImage(selectedFormat, headline, badge) },
                            enabled = !studioState.busy,
                            colors = ButtonDefaults.buttonColors(containerColor = AgentEditorViolet, contentColor = Color.White),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("studio_export_image")
                        ) {
                            if (studioState.busy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Render & Validate PNG", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Video Inspector & Trim Card
        if (studioState.selectedVideoUri != null && studioState.videoInfo != null) {
            val info = studioState.videoInfo
            val maxSec = (info.durationMs / 1000f).coerceAtLeast(2f)
            val effectiveEnd = trimEndSeconds.coerceIn(1f, maxSec)
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("VIDEO INSPECTOR & MP4 TRIM", style = MaterialTheme.typography.labelMedium, color = AgentYoutubeCrimson)
                        Text(
                            text = "${info.width}×${info.height} • ${info.durationMs / 1000}s • Audio: ${if (info.hasAudio) "Present" else "Silent"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Text("Trim end: ${effectiveEnd.toInt()}s / ${maxSec.toInt()}s", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Slider(
                            value = effectiveEnd,
                            onValueChange = { trimEndSeconds = it },
                            valueRange = 1f..maxSec,
                            colors = SliderDefaults.colors(
                                thumbColor = AgentYoutubeCrimson,
                                activeTrackColor = AgentYoutubeCrimson
                            )
                        )
                        Button(
                            onClick = { onTrimVideo(0L, (effectiveEnd * 1000f).toLong()) },
                            enabled = !studioState.busy,
                            colors = ButtonDefaults.buttonColors(containerColor = AgentYoutubeCrimson, contentColor = Color.White),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("studio_trim_video")
                        ) {
                            Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Export Trimmed MP4", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Verified Export Preview + Handoff to Chief
        val lastExport = studioState.lastExport
        if (lastExport != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, if (lastExport.valid) StatusSuccess.copy(alpha = 0.6f) else ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(18.dp))
                            Text(lastExport.summary, style = MaterialTheme.typography.titleSmall, color = StatusSuccess)
                        }
                        if (lastExport.mimeType.startsWith("image/")) {
                            AsyncImage(
                                model = File(lastExport.outputFilePath),
                                contentDescription = "Validated export preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                        Button(
                            onClick = { onSubmitToChief(headline, lastExport.summary, selectedFormat.targetPlatform) },
                            colors = ButtonDefaults.buttonColors(containerColor = AgentChiefCyan, contentColor = Color(0xFF001C24)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("studio_deliver_to_chief")
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Deliver Verified Asset to Chief", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Trend & Topic Opportunity Desk (explicitly separates AI_SUGGESTION vs MEASURED_API)
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.TrendingUp, contentDescription = null, tint = AgentChiefCyan, modifier = Modifier.size(20.dp))
                        Text("TOPIC OPPORTUNITY RESEARCH", style = MaterialTheme.typography.labelMedium, color = AgentChiefCyan)
                    }
                    Text(
                        "Official trend rankings require connected APIs. Suggestions below are clearly labeled AI_SUGGESTION.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlatformType.entries.forEach { p ->
                            val c = if (p == PlatformType.FACEBOOK) AgentFacebookBlue else AgentYoutubeCrimson
                            FilterChip(
                                selected = trendPlatform == p,
                                onClick = { trendPlatform = p },
                                label = { Text(p.displayName, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = c.copy(alpha = 0.2f),
                                    selectedLabelColor = c
                                )
                            )
                        }
                    }
                    OutlinedTextField(
                        value = trendNiche,
                        onValueChange = { trendNiche = it.take(80) },
                        label = { Text("Focus niche (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onDiscoverTrends(trendPlatform, trendNiche) },
                        enabled = !isResearchingTrends,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AgentChiefCyan, contentColor = Color(0xFF001C24)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("studio_discover_trends")
                    ) {
                        if (isResearchingTrends) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF001C24), strokeWidth = 2.dp)
                        } else {
                            Text("Research Topic Opportunities", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        items(trends.take(8), key = { it.docId }) { topic ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(6.dp), color = StatusWarning.copy(alpha = 0.14f)) {
                            Text(
                                text = topic.sourceType,
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusWarning,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(topic.platform, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                    Text(topic.topic, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    if (topic.rationale.isNotBlank()) {
                        Text(topic.rationale, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    if (topic.contentAngle.isNotBlank()) {
                        Text("Hook: ${topic.contentAngle}", style = MaterialTheme.typography.bodySmall, color = AgentChiefCyan)
                    }
                    Text("Competition: ${topic.competitionNote}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}
