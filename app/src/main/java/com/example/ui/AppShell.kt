package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AgentId
import com.example.data.AgentProfile
import com.example.data.FourMindRepository
import com.example.data.StreamState
import com.example.ui.screens.AgentDetailSheet
import com.example.ui.screens.CommandScreen
import com.example.ui.screens.ControlScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.setup.ApiKeySetupScreen
import com.example.ui.theme.AgentChiefCyan
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.AiConnectionState
import com.example.viewmodel.FourMindViewModel

enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    COMMAND("Command", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq),
    REVIEW("Review", Icons.Rounded.FactCheck, Icons.Outlined.FactCheck),
    STUDIO("Studio", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    CONTROL("Control", Icons.Rounded.Tune, Icons.Outlined.Tune)
}

@Composable
fun FourMindAppShell() {
    val context = LocalContext.current

    val viewModel: FourMindViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                FourMindViewModel(
                    appContext = context.applicationContext,
                    repository = FourMindRepository(context.applicationContext)
                )
            }
        }
    )

    val aiConnectionState by viewModel.aiConnectionState.collectAsStateWithLifecycle()
    val isUpdatingAiKey by viewModel.isUpdatingAiKey.collectAsStateWithLifecycle()
    val isBootstrapping by viewModel.isBootstrapping.collectAsStateWithLifecycle()
    val agentsState by viewModel.agentsState.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val deliverablesState by viewModel.deliverablesState.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val connectionsState by viewModel.connectionsState.collectAsStateWithLifecycle()
    val trendsState by viewModel.trendsState.collectAsStateWithLifecycle()
    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
    val voiceStatus by viewModel.voiceStatus.collectAsStateWithLifecycle()
    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val isResearchingTrends by viewModel.isResearchingTrends.collectAsStateWithLifecycle()
    val inspectingId by viewModel.inspectingId.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppTab.COMMAND) }
    var detailAgentId by remember { mutableStateOf<AgentId?>(null) }
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Safe back navigation from secondary tabs to Command
    BackHandler(enabled = currentTab != AppTab.COMMAND) {
        currentTab = AppTab.COMMAND
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        } else {
            viewModel.stopAudioOnly()
        }
        pendingMicAction = null
    }

    fun runWithMicPermission(action: () -> Unit) {
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            action()
        } else {
            pendingMicAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val agents = (agentsState as? StreamState.Ready)?.data.orEmpty()
    val tasks = (tasksState as? StreamState.Ready)?.data.orEmpty()
    val deliverables = (deliverablesState as? StreamState.Ready)?.data.orEmpty()
    val auditLogs = (auditLogsState as? StreamState.Ready)?.data.orEmpty()
    val connections = (connectionsState as? StreamState.Ready)?.data.orEmpty()
    val trends = (trendsState as? StreamState.Ready)?.data.orEmpty()
    val settings = (settingsState as? StreamState.Ready)?.data

    when (val connState = aiConnectionState) {
        AiConnectionState.Checking -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF0A0D16), ObsidianVoid, Color(0xFF06080F))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AgentChiefCyan)
            }
            return
        }

        is AiConnectionState.NeedsSetup -> {
            ApiKeySetupScreen(
                isConnecting = connState.connecting,
                errorMessage = connState.errorMessage,
                onConnect = { provider, apiKey, baseUrl ->
                    viewModel.connectAiProvider(provider, apiKey, baseUrl)
                }
            )
            return
        }

        is AiConnectionState.Connected -> {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF0A0D16), ObsidianVoid, Color(0xFF06080F))
                        )
                    )
            ) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AgentChiefCyan,
                                    selectedTextColor = AgentChiefCyan,
                                    indicatorColor = AgentChiefCyan.copy(alpha = 0.16f),
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = ObsidianSurface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = AgentChiefCyan,
                                    selectedTextColor = AgentChiefCyan,
                                    indicatorColor = AgentChiefCyan.copy(alpha = 0.16f),
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    if (isBootstrapping && agents.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AgentChiefCyan)
                        }
                    } else {
                        when (currentTab) {
                            AppTab.COMMAND -> CommandScreen(
                                agents = agents,
                                settings = settings,
                                connections = connections,
                                deliverables = deliverables,
                                auditLogs = auditLogs,
                                voiceStatus = voiceStatus,
                                onTapAgentMic = { id -> runWithMicPermission { viewModel.startListeningToAgent(id) } },
                                onOpenAgentDetail = { id -> detailAgentId = id },
                                onToggleWakeWord = { enable ->
                                    if (enable) runWithMicPermission { viewModel.toggleGlobalWakeWord(true) }
                                    else viewModel.toggleGlobalWakeWord(false)
                                },
                                onStopAllTasks = { viewModel.stopAllTasks() },
                                onToggleEmergencyStop = { viewModel.toggleEmergencyStop(it) },
                                onPlayChiefReport = { viewModel.speakExecutiveBriefing() }
                            )

                            AppTab.REVIEW -> ReviewScreen(
                                deliverables = deliverables,
                                connections = connections,
                                inspectingId = inspectingId,
                                emergencyStopActive = settings?.emergencyStopActive == true,
                                onInspect = { viewModel.inspectDeliverable(it) },
                                onApprove = { viewModel.approveDeliverableByOwner(it) },
                                onRequestRevision = { d, note -> viewModel.requestRevision(d, note) },
                                onReject = { viewModel.rejectDeliverable(it) },
                                onPublish = { viewModel.publishDeliverable(it) },
                                onDelete = { viewModel.deleteDraft(it) },
                                onSpeakSummary = { viewModel.speakExecutiveBriefing() }
                            )

                            AppTab.STUDIO -> StudioScreen(
                                studioState = studioState,
                                trends = trends,
                                isResearchingTrends = isResearchingTrends,
                                onPickImage = { viewModel.setSelectedImage(it) },
                                onPickVideo = { viewModel.setSelectedVideo(it) },
                                onExportImage = { fmt, h, b -> viewModel.exportStudioImage(fmt, h, b) },
                                onTrimVideo = { s, e -> viewModel.exportTrimmedVideo(s, e) },
                                onSubmitToChief = { t, c, p -> viewModel.submitStudioExportToChief(t, c, p) },
                                onDiscoverTrends = { p, n -> viewModel.discoverTrends(p, n) }
                            )

                            AppTab.CONTROL -> ControlScreen(
                                agents = agents,
                                settings = settings,
                                connections = connections,
                                auditLogs = auditLogs,
                                connectedAiProvider = connState.provider,
                                connectedAiModel = connState.modelId,
                                connectedAiBaseUrl = connState.baseUrl,
                                isUpdatingAiKey = isUpdatingAiKey,
                                onChangeAiKey = { provider, key, url, cb ->
                                    viewModel.connectAiProvider(provider, key, url, cb)
                                },
                                onDisconnectAiKey = { viewModel.disconnectAiProvider() },
                                onUpdateAgent = { id, w, p, r, l, e -> viewModel.updateAgentSettings(id, w, p, r, l, e) },
                                onTestVoice = { viewModel.testAgentVoice(it) },
                                onUpdateSettings = { l, a, m, lim, url -> viewModel.updateAutomationSettings(l, a, m, lim, url) },
                                onVerifyConnection = { p, tok -> viewModel.verifyPlatformConnection(p, tok) },
                                onDisconnectConnection = { viewModel.disconnectPlatform(it) },
                                onToggleEmergencyStop = { viewModel.toggleEmergencyStop(it) }
                            )
                        }
                    }
                }
            }
        }
            }
        }
    }

    detailAgentId?.let { id ->
        val profile = agents.firstOrNull { it.typedId == id } ?: AgentProfile(
            agentId = id.name,
            displayName = id.displayName,
            wakeWord = id.defaultWakeWord,
            platform = id.platformLabel
        )
        AgentDetailSheet(
            profile = profile,
            tasks = tasks,
            onDismiss = { detailAgentId = null },
            onSpeakNow = { target -> runWithMicPermission { viewModel.startListeningToAgent(target) } },
            onTestVoice = { viewModel.testAgentVoice(it) },
            onQuickVoiceAction = { target, cmd -> viewModel.dispatchVoiceCommand(target, cmd) }
        )
    }
}
