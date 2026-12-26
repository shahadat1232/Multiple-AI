package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AgentAiService
import com.example.data.AgentId
import com.example.data.AgentPermissionRegistry
import com.example.data.AgentProfile
import com.example.data.AgentState
import com.example.data.AgentTask
import com.example.data.AgentTool
import com.example.data.AiProviderType
import com.example.data.AuditLogEntry
import com.example.data.AutomationSettings
import com.example.data.ConnectionStatus
import com.example.data.Deliverable
import com.example.data.ExportFormat
import com.example.data.FourMindRepository
import com.example.data.InvalidApiKeyException
import com.example.data.PlatformApiClient
import com.example.data.PlatformConnection
import com.example.data.PlatformType
import com.example.data.QualityState
import com.example.data.SecureTokenVault
import com.example.data.StreamState
import com.example.data.TaskStatus
import com.example.data.TrendTopic
import com.example.data.VoiceLanguage
import com.example.media.MediaStudioEngine
import com.example.media.MediaValidationReport
import com.example.media.VideoInspectionInfo
import com.example.voice.VoiceCommandEngine
import com.example.voice.VoiceStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "FourMindViewModel"

sealed interface AiConnectionState {
    data object Checking : AiConnectionState
    data class NeedsSetup(
        val connecting: Boolean = false,
        val errorMessage: String? = null
    ) : AiConnectionState
    data class Connected(
        val provider: AiProviderType,
        val modelId: String,
        val baseUrl: String
    ) : AiConnectionState
}

data class StudioUiState(
    val busy: Boolean = false,
    val selectedImageUri: Uri? = null,
    val selectedVideoUri: Uri? = null,
    val videoInfo: VideoInspectionInfo? = null,
    val lastExport: MediaValidationReport? = null,
    val statusMessage: String? = null
)

class FourMindViewModel(
    appContext: Context,
    private val repository: FourMindRepository
) : ViewModel() {

    private val tokenVault = SecureTokenVault(appContext)
    private val aiService = AgentAiService(tokenVault)
    private val apiClient = PlatformApiClient(tokenVault)
    private val mediaEngine = MediaStudioEngine(appContext)

    private val activeJobs = mutableMapOf<AgentId, Job>()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _aiConnectionState = MutableStateFlow<AiConnectionState>(AiConnectionState.Checking)
    val aiConnectionState: StateFlow<AiConnectionState> = _aiConnectionState.asStateFlow()

    private val _isUpdatingAiKey = MutableStateFlow(false)
    val isUpdatingAiKey: StateFlow<Boolean> = _isUpdatingAiKey.asStateFlow()

    private val _studioState = MutableStateFlow(StudioUiState())
    val studioState: StateFlow<StudioUiState> = _studioState.asStateFlow()

    private val _isBootstrapping = MutableStateFlow(true)
    val isBootstrapping: StateFlow<Boolean> = _isBootstrapping.asStateFlow()

    private val _isResearchingTrends = MutableStateFlow(false)
    val isResearchingTrends: StateFlow<Boolean> = _isResearchingTrends.asStateFlow()

    private val _inspectingId = MutableStateFlow<String?>(null)
    val inspectingId: StateFlow<String?> = _inspectingId.asStateFlow()

    val agentsState: StateFlow<StreamState<List<AgentProfile>>> =
        repository.observeAgents().toStreamState("Failed to load agents")

    val tasksState: StateFlow<StreamState<List<AgentTask>>> =
        repository.observeTasks().toStreamState("Failed to load tasks")

    val deliverablesState: StateFlow<StreamState<List<Deliverable>>> =
        repository.observeDeliverables().toStreamState("Failed to load review queue")

    val auditLogsState: StateFlow<StreamState<List<AuditLogEntry>>> =
        repository.observeAuditLogs().toStreamState("Failed to load audit log")

    val connectionsState: StateFlow<StreamState<List<PlatformConnection>>> =
        repository.observeConnections().toStreamState("Failed to load platform connections")

    val trendsState: StateFlow<StreamState<List<TrendTopic>>> =
        repository.observeTrends().toStreamState("Failed to load trend opportunities")

    val settingsState: StateFlow<StreamState<AutomationSettings?>> =
        repository.observeSettings().toStreamState("Failed to load settings")

    val voiceEngine = VoiceCommandEngine(
        context = appContext,
        onWakeWordDetected = { agentId, remainder ->
            handleWakeWord(agentId, remainder)
        },
        onDirectCommand = { agentId, command ->
            dispatchVoiceCommand(agentId, command)
        },
        onVoiceError = { message ->
            _events.tryEmit(message)
        }
    )

    val voiceStatus: StateFlow<VoiceStatus> = voiceEngine.status

    init {
        viewModelScope.launch {
            val boot = repository.ensureWorkspaceBootstrapped()
            if (boot.isFailure) {
                _events.tryEmit("Workspace setup error: ${boot.exceptionOrNull()?.localizedMessage}")
            }
            _isBootstrapping.value = false
        }

        checkSavedAiConnection()

        // Sync wake words and language into the local voice engine as profiles update
        viewModelScope.launch {
            agentsState.collect { st ->
                if (st is StreamState.Ready) {
                    val map = AgentId.entries.associateWith { id ->
                        st.data.firstOrNull { it.typedId == id }?.wakeWord ?: id.defaultWakeWord
                    }
                    val lang = currentSettings()?.typedLanguage ?: VoiceLanguage.AUTO
                    voiceEngine.updateWakeWords(map, lang)
                }
            }
        }
    }

    private fun checkSavedAiConnection() {
        val saved = tokenVault.readAiConfig()
        val rawKey = tokenVault.readAiApiKey()
        if (saved != null && saved.verified && !rawKey.isNullOrBlank()) {
            // Enter main interface immediately without re-prompting the user
            _aiConnectionState.value = AiConnectionState.Connected(
                provider = saved.provider,
                modelId = saved.modelId,
                baseUrl = saved.baseUrl
            )
            // Silently re-verify in background; only redirect if provider rejects the key (401/403)
            viewModelScope.launch {
                val res = aiService.validateApiKey(saved.provider, rawKey, saved.baseUrl)
                if (res.unauthorized) {
                    handleInvalidAiKey(res.message)
                } else if (res.valid && res.resolvedModelId.isNotBlank() && res.resolvedModelId != saved.modelId) {
                    tokenVault.storeAiConnection(
                        provider = saved.provider,
                        apiKey = rawKey,
                        baseUrl = saved.baseUrl,
                        modelId = res.resolvedModelId,
                        verified = true
                    )
                    _aiConnectionState.value = AiConnectionState.Connected(
                        provider = saved.provider,
                        modelId = res.resolvedModelId,
                        baseUrl = saved.baseUrl
                    )
                }
            }
        } else {
            _aiConnectionState.value = AiConnectionState.NeedsSetup(
                errorMessage = if (saved != null) "Your saved API key is invalid. Please enter a valid key." else null
            )
        }
    }

    fun connectAiProvider(
        provider: AiProviderType,
        apiKey: String,
        baseUrl: String,
        onResult: ((Boolean, String) -> Unit)? = null
    ) {
        val trimmedKey = apiKey.trim()
        val resolvedBaseUrl = baseUrl.trim().trimEnd('/').takeIf {
            provider.requiresBaseUrl && (it.startsWith("https://") || it.startsWith("http://"))
        } ?: provider.defaultBaseUrl

        val isSettingsUpdate = onResult != null
        viewModelScope.launch {
            if (isSettingsUpdate) {
                _isUpdatingAiKey.value = true
            } else {
                _aiConnectionState.value = AiConnectionState.NeedsSetup(connecting = true, errorMessage = null)
            }

            try {
                val res = aiService.validateApiKey(provider, trimmedKey, resolvedBaseUrl)
                if (res.valid) {
                    val modelId = res.resolvedModelId.ifBlank { provider.defaultModel }
                    tokenVault.storeAiConnection(
                        provider = provider,
                        apiKey = trimmedKey,
                        baseUrl = resolvedBaseUrl,
                        modelId = modelId,
                        verified = true
                    )
                    repository.updateSettings(
                        aiProvider = "${provider.displayName} ($modelId)",
                        externalRoutingUrl = resolvedBaseUrl
                    )
                    repository.logAudit(
                        "SYSTEM",
                        "AI_PROVIDER_CONNECTED",
                        "SUCCESS",
                        "Validated & encrypted ${provider.displayName} key in Android Keystore (model: $modelId)."
                    )
                    _aiConnectionState.value = AiConnectionState.Connected(
                        provider = provider,
                        modelId = modelId,
                        baseUrl = resolvedBaseUrl
                    )
                    val okMsg = "Connected to ${provider.displayName} ($modelId)."
                    _events.tryEmit(okMsg)
                    onResult?.invoke(true, okMsg)
                } else {
                    if (isSettingsUpdate) {
                        onResult?.invoke(false, res.message)
                    } else {
                        _aiConnectionState.value = AiConnectionState.NeedsSetup(
                            connecting = false,
                            errorMessage = res.message
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Connection failed. Please verify your network and API key."
                if (isSettingsUpdate) {
                    onResult?.invoke(false, msg)
                } else {
                    _aiConnectionState.value = AiConnectionState.NeedsSetup(
                        connecting = false,
                        errorMessage = msg
                    )
                }
            } finally {
                if (isSettingsUpdate) {
                    _isUpdatingAiKey.value = false
                }
            }
        }
    }

    fun disconnectAiProvider() {
        stopAllTasks()
        tokenVault.clearAiConnection()
        viewModelScope.launch {
            repository.updateSettings(aiProvider = "Not connected", externalRoutingUrl = "")
            repository.logAudit(
                "SYSTEM",
                "AI_PROVIDER_DISCONNECTED",
                "INFO",
                "Encrypted AI API key removed from device Keystore."
            )
            _aiConnectionState.value = AiConnectionState.NeedsSetup()
            _events.tryEmit("AI API key removed. Enter a new key to reconnect.")
        }
    }

    private fun handleInvalidAiKey(reason: String) {
        tokenVault.markAiKeyInvalid()
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        viewModelScope.launch {
            repository.logAudit(
                "SYSTEM",
                "AI_KEY_INVALID",
                "ERROR",
                "Provider rejected saved API key. Redirected to setup."
            )
        }
        _aiConnectionState.value = AiConnectionState.NeedsSetup(
            connecting = false,
            errorMessage = reason
        )
    }

    private fun <T> Flow<T>.toStreamState(fallbackError: String): StateFlow<StreamState<T>> =
        this.map<T, StreamState<T>> { StreamState.Ready(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(StreamState.Error(error.localizedMessage ?: fallbackError))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = StreamState.Loading
            )

    private fun currentAgents(): List<AgentProfile> =
        (agentsState.value as? StreamState.Ready)?.data.orEmpty()

    private fun currentSettings(): AutomationSettings? =
        (settingsState.value as? StreamState.Ready)?.data

    private fun currentDeliverables(): List<Deliverable> =
        (deliverablesState.value as? StreamState.Ready)?.data.orEmpty()

    private fun currentConnections(): List<PlatformConnection> =
        (connectionsState.value as? StreamState.Ready)?.data.orEmpty()

    private fun agentProfile(id: AgentId): AgentProfile? =
        currentAgents().firstOrNull { it.typedId == id }

    private fun handleWakeWord(agentId: AgentId, remainder: String) {
        val profile = agentProfile(agentId)
        if (profile != null && !profile.enabled) {
            voiceEngine.speak(AgentId.CHIEF, "${agentId.displayName} is currently disabled.")
            _events.tryEmit("${agentId.displayName} is disabled.")
            return
        }
        if (remainder.isNotBlank()) {
            dispatchVoiceCommand(agentId, remainder)
        } else {
            viewModelScope.launch {
                repository.updateAgentState(agentId, AgentState.LISTENING, "Wake word heard — listening")
                repository.logAudit(agentId.name, "WAKE_WORD", "INFO", "Activated by wake word.")
            }
            voiceEngine.startDirectListening(agentId, profile?.typedLanguage ?: VoiceLanguage.AUTO)
        }
    }

    fun startListeningToAgent(agentId: AgentId) {
        val profile = agentProfile(agentId)
        if (profile != null && !profile.enabled) {
            _events.tryEmit("${agentId.displayName} is disabled in Control settings.")
            return
        }
        viewModelScope.launch {
            repository.updateAgentState(agentId, AgentState.LISTENING, "Listening for voice command")
        }
        voiceEngine.startDirectListening(agentId, profile?.typedLanguage ?: currentSettings()?.typedLanguage ?: VoiceLanguage.AUTO)
    }

    fun toggleGlobalWakeWord(enable: Boolean) {
        voiceEngine.setContinuousWakeWordMode(enable)
        viewModelScope.launch {
            repository.updateSettings(wakeWordContinuous = enable)
            repository.logAudit(
                "SYSTEM",
                if (enable) "MIC_WAKE_ON" else "MIC_WAKE_OFF",
                "INFO",
                if (enable) "Continuous wake-word standby enabled." else "Continuous microphone standby stopped."
            )
        }
    }

    fun stopAudioOnly() {
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        viewModelScope.launch {
            repository.updateSettings(wakeWordContinuous = false)
            AgentId.entries.forEach { id ->
                val st = agentProfile(id)?.typedState
                if (st == AgentState.LISTENING) {
                    repository.updateAgentState(id, AgentState.STANDBY, "Standing by")
                }
            }
        }
    }

    fun stopAllTasks() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        viewModelScope.launch {
            repository.updateSettings(wakeWordContinuous = false)
            AgentId.entries.forEach { id ->
                repository.updateAgentState(id, AgentState.STANDBY, "Stopped by owner")
            }
            repository.logAudit("SYSTEM", "STOP_ALL", "WARNING", "Owner stopped all active agent tasks and audio sessions.")
            _events.tryEmit("All active agent tasks stopped.")
        }
    }

    fun toggleEmergencyStop(activate: Boolean) {
        viewModelScope.launch {
            if (activate) {
                activeJobs[AgentId.CHIEF]?.cancel()
                voiceEngine.stopSpeaking()
            }
            repository.updateSettings(emergencyStopActive = activate)
            repository.logAudit(
                "CHIEF",
                if (activate) "EMERGENCY_STOP_ON" else "EMERGENCY_STOP_OFF",
                if (activate) "ERROR" else "INFO",
                if (activate) "Emergency Publishing Stop ACTIVATED. All publishing blocked." else "Emergency Publishing Stop cleared by owner."
            )
            _events.tryEmit(
                if (activate) "Emergency Publishing Stop active — publishing blocked." else "Emergency stop cleared."
            )
            voiceEngine.speak(
                AgentId.CHIEF,
                if (activate) "Emergency publishing stop activated. All outgoing posts are frozen."
                else "Emergency publishing stop cleared. Owner approval remains enforced."
            )
        }
    }

    /**
     * Central structured voice-command dispatcher for the four isolated agents.
     */
    fun dispatchVoiceCommand(agentId: AgentId, commandText: String) {
        val profile = agentProfile(agentId)
        if (profile != null && !profile.enabled) {
            _events.tryEmit("${agentId.displayName} is disabled.")
            return
        }
        val settings = currentSettings()
        if (settings?.emergencyStopActive == true && agentId != AgentId.CHIEF && commandText.contains("publish", ignoreCase = true)) {
            voiceEngine.speak(AgentId.CHIEF, "Publishing is blocked because Emergency Stop is active.")
            _events.tryEmit("Blocked by Emergency Publishing Stop.")
            return
        }

        activeJobs[agentId]?.cancel()
        val job = viewModelScope.launch {
            val lang = profile?.typedLanguage ?: settings?.typedLanguage ?: VoiceLanguage.AUTO
            val taskId = repository.createTask(
                assignedAgent = agentId,
                title = commandText.take(64).ifBlank { "${agentId.shortName} voice task" },
                commandText = commandText,
                platform = when (agentId) {
                    AgentId.FACEBOOK -> "FACEBOOK"
                    AgentId.YOUTUBE -> "YOUTUBE"
                    AgentId.EDITOR -> "MEDIA"
                    AgentId.CHIEF -> "SYSTEM"
                },
                status = TaskStatus.RUNNING
            ).getOrNull()

            try {
                repository.updateAgentState(agentId, AgentState.THINKING, commandText.take(120))
                val snapshot = buildVerifiedSnapshot()
                val result = aiService.runAgentCommand(agentId, lang, commandText, snapshot)

                if (result.requestOwnerReport && agentId == AgentId.CHIEF) {
                    repository.updateAgentState(AgentId.CHIEF, AgentState.EXECUTING, "Generating executive briefing")
                    val report = aiService.composeSpokenReport(lang, snapshot)
                    speakAs(AgentId.CHIEF, report, lang)
                    repository.updateAgentState(AgentId.CHIEF, AgentState.COMPLETED, "Briefing delivered", incrementCompleted = true)
                    taskId?.let { repository.updateTaskStatus(it, TaskStatus.COMPLETED, outputRef = "spoken_report") }
                    repository.logAudit("CHIEF", "SPOKEN_REPORT", "SUCCESS", "Delivered verified voice report.")
                    return@launch
                }

                var createdDeliverableId: String? = null
                if (result.createDeliverable && result.deliverableTitle.isNotBlank()) {
                    // Enforce permission boundary: Editor/FB/YT submit to Chief, never publish directly.
                    repository.updateAgentState(agentId, AgentState.EXECUTING, result.taskTitle)
                    createdDeliverableId = repository.createDeliverable(
                        title = result.deliverableTitle,
                        body = result.deliverableBody,
                        tags = result.deliverableTags.ifBlank { null },
                        platform = result.platform,
                        sourceAgent = agentId,
                        mediaValidated = false,
                        mediaSummary = if (result.handoffToEditor) "Media editing recommended in Studio." else null
                    ).getOrNull()
                    if (createdDeliverableId != null) {
                        repository.logAudit(
                            agentId.name,
                            "DELIVERABLE_SUBMITTED",
                            "INFO",
                            "${agentId.shortName} submitted '${result.deliverableTitle}' to Chief Supervisor."
                        )
                    }
                }

                repository.updateAgentState(
                    agentId,
                    if (createdDeliverableId != null) AgentState.WAITING_FOR_APPROVAL else AgentState.COMPLETED,
                    result.taskTitle,
                    incrementCompleted = true
                )
                taskId?.let {
                    repository.updateTaskStatus(
                        it,
                        if (createdDeliverableId != null) TaskStatus.WAITING_FOR_APPROVAL else TaskStatus.COMPLETED,
                        outputRef = createdDeliverableId
                    )
                }
                speakAs(agentId, result.spokenReply, lang)
                _events.tryEmit("${agentId.shortName}: ${result.taskTitle}")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Agent command timed out", e)
                val msg = "${agentId.shortName} request timed out. Please try again."
                repository.updateAgentState(agentId, AgentState.ERROR, msg, incrementFailed = true)
                taskId?.let { repository.updateTaskStatus(it, TaskStatus.FAILED, errorMessage = msg) }
                speakAs(agentId, msg, lang)
                _events.tryEmit(msg)
            } catch (e: InvalidApiKeyException) {
                val msg = e.message ?: "Saved API key is invalid. Please reconnect."
                taskId?.let { repository.updateTaskStatus(it, TaskStatus.FAILED, errorMessage = msg) }
                handleInvalidAiKey(msg)
                _events.tryEmit(msg)
            } catch (e: CancellationException) {
                taskId?.let { repository.updateTaskStatus(it, TaskStatus.CANCELLED) }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Agent command failed", e)
                val msg = e.localizedMessage ?: "Task execution error."
                repository.updateAgentState(agentId, AgentState.ERROR, msg, incrementFailed = true)
                taskId?.let { repository.updateTaskStatus(it, TaskStatus.FAILED, errorMessage = msg) }
                repository.logAudit(agentId.name, "TASK_ERROR", "ERROR", msg)
                speakAs(agentId, "${agentId.displayName} encountered an error.", lang)
                _events.tryEmit("${agentId.shortName} error: $msg")
            }
        }
        activeJobs[agentId] = job
    }

    fun speakExecutiveBriefing() {
        viewModelScope.launch {
            val lang = agentProfile(AgentId.CHIEF)?.typedLanguage ?: currentSettings()?.typedLanguage ?: VoiceLanguage.AUTO
            try {
                repository.updateAgentState(AgentId.CHIEF, AgentState.EXECUTING, "Preparing verified spoken report")
                val report = aiService.composeSpokenReport(lang, buildVerifiedSnapshot())
                repository.updateAgentState(AgentId.CHIEF, AgentState.COMPLETED, "Spoken briefing delivered", incrementCompleted = true)
                repository.logAudit("CHIEF", "SPOKEN_REPORT", "SUCCESS", report.take(200))
                speakAs(AgentId.CHIEF, report, lang)
                _events.tryEmit("Chief Supervisor briefing playing.")
            } catch (e: InvalidApiKeyException) {
                val msg = e.message ?: "Saved API key is invalid. Please reconnect."
                handleInvalidAiKey(msg)
                _events.tryEmit(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to generate briefing."
                repository.updateAgentState(AgentId.CHIEF, AgentState.ERROR, msg, incrementFailed = true)
                _events.tryEmit(msg)
            }
        }
    }

    fun inspectDeliverable(deliverable: Deliverable) {
        if (_inspectingId.value != null) return
        _inspectingId.value = deliverable.docId
        viewModelScope.launch {
            val lang = agentProfile(AgentId.CHIEF)?.typedLanguage ?: currentSettings()?.typedLanguage ?: VoiceLanguage.AUTO
            try {
                AgentPermissionRegistry.requirePermission(AgentId.CHIEF, AgentTool.CHIEF_INSPECT_DELIVERABLE)
                repository.updateAgentState(AgentId.CHIEF, AgentState.REVIEWING, "Inspecting ${deliverable.title}")

                val duplicateDetected = currentDeliverables().any {
                    it.docId != deliverable.docId &&
                        it.contentHash == deliverable.contentHash &&
                        it.typedQualityState in setOf(QualityState.PUBLISHED, QualityState.APPROVED)
                }
                val mediaExists = deliverable.mediaFilePath.isNullOrBlank() || File(deliverable.mediaFilePath).exists()

                val verdict = aiService.runChiefInspection(deliverable, duplicateDetected, mediaExists, lang)
                val nextRevisions = if (verdict.qualityState == QualityState.NEEDS_REVISION) {
                    (deliverable.revisionCount + 1L).coerceAtMost(5L)
                } else deliverable.revisionCount

                repository.updateDeliverable(
                    deliverableId = deliverable.docId,
                    qualityState = verdict.qualityState,
                    inspectionScore = verdict.score.toLong(),
                    inspectionNotes = verdict.notes,
                    revisionInstructions = verdict.revisionInstructions.ifBlank { null },
                    revisionCount = nextRevisions
                )
                repository.logAudit(
                    "CHIEF",
                    "INSPECTION_${verdict.qualityState.name}",
                    if (verdict.qualityState == QualityState.APPROVED) "SUCCESS" else "WARNING",
                    "${deliverable.title}: ${verdict.qualityState.name} (${verdict.score}/100)"
                )
                repository.updateAgentState(
                    AgentId.CHIEF,
                    if (verdict.qualityState == QualityState.APPROVED) AgentState.WAITING_FOR_APPROVAL else AgentState.COMPLETED,
                    "Verdict: ${verdict.qualityState.label}",
                    incrementCompleted = true
                )
                speakAs(AgentId.CHIEF, verdict.spokenVerdict, lang)
                _events.tryEmit("Chief verdict: ${verdict.qualityState.label} (${verdict.score}/100)")
            } catch (e: InvalidApiKeyException) {
                val msg = e.message ?: "Saved API key is invalid. Please reconnect."
                handleInvalidAiKey(msg)
                _events.tryEmit(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Inspection failed."
                repository.updateAgentState(AgentId.CHIEF, AgentState.ERROR, msg, incrementFailed = true)
                _events.tryEmit("Inspection error: $msg")
            } finally {
                _inspectingId.value = null
            }
        }
    }

    fun approveDeliverableByOwner(deliverable: Deliverable) {
        viewModelScope.launch {
            repository.updateDeliverable(
                deliverableId = deliverable.docId,
                qualityState = QualityState.APPROVED,
                approvedByOwner = true
            )
            repository.logAudit("CHIEF", "OWNER_APPROVED", "SUCCESS", "Owner approved '${deliverable.title}'.")
            _events.tryEmit("Approved '${deliverable.title}'. Ready for authorized publish.")
        }
    }

    fun rejectDeliverable(deliverable: Deliverable) {
        viewModelScope.launch {
            repository.updateDeliverable(
                deliverableId = deliverable.docId,
                qualityState = QualityState.REJECTED,
                approvedByOwner = false,
                revisionInstructions = "Rejected by owner."
            )
            repository.logAudit("CHIEF", "OWNER_REJECTED", "WARNING", "Owner rejected '${deliverable.title}'.")
            _events.tryEmit("Rejected '${deliverable.title}'.")
        }
    }

    fun requestRevision(deliverable: Deliverable, note: String) {
        viewModelScope.launch {
            val next = (deliverable.revisionCount + 1L).coerceAtMost(5L)
            repository.updateDeliverable(
                deliverableId = deliverable.docId,
                qualityState = QualityState.NEEDS_REVISION,
                approvedByOwner = false,
                revisionInstructions = note.ifBlank { "Please refine clarity, format, and media readiness." },
                revisionCount = next
            )
            repository.logAudit("CHIEF", "REVISION_REQUESTED", "WARNING", "Sent revision instructions to ${deliverable.sourceAgent}.")
            _events.tryEmit("Revision sent to ${deliverable.sourceAgent}.")
        }
    }

    fun publishDeliverable(deliverable: Deliverable) {
        viewModelScope.launch {
            val lang = agentProfile(AgentId.CHIEF)?.typedLanguage ?: currentSettings()?.typedLanguage ?: VoiceLanguage.AUTO
            try {
                AgentPermissionRegistry.requirePermission(AgentId.CHIEF, AgentTool.CHIEF_PUBLISH_VERIFIED)
                val settings = currentSettings()
                if (settings?.emergencyStopActive == true) {
                    val msg = "Blocked: Emergency Publishing Stop is active."
                    _events.tryEmit(msg)
                    speakAs(AgentId.CHIEF, msg, lang)
                    return@launch
                }
                if (settings?.requireOwnerApproval != false && !deliverable.approvedByOwner) {
                    val msg = "Owner approval is required before publishing."
                    _events.tryEmit(msg)
                    speakAs(AgentId.CHIEF, msg, lang)
                    return@launch
                }
                val dup = currentDeliverables().any {
                    it.docId != deliverable.docId &&
                        it.contentHash == deliverable.contentHash &&
                        it.typedQualityState == QualityState.PUBLISHED
                }
                if (dup) {
                    val msg = "Duplicate publishing prevented: identical content already published."
                    repository.updateDeliverable(deliverable.docId, qualityState = QualityState.REJECTED, publishError = msg)
                    _events.tryEmit(msg)
                    return@launch
                }

                val conn = currentConnections().firstOrNull { it.typedPlatform == deliverable.typedPlatform }
                if (conn == null || conn.typedStatus != ConnectionStatus.CONNECTED) {
                    val msg = "${deliverable.typedPlatform.displayName} OAuth account is not connected. Verify credentials in Control."
                    repository.updateDeliverable(deliverable.docId, qualityState = QualityState.FAILED, publishError = msg)
                    repository.logAudit("CHIEF", "PUBLISH_BLOCKED", "WARNING", msg)
                    speakAs(AgentId.CHIEF, "Publishing blocked. ${deliverable.typedPlatform.displayName} is not connected.", lang)
                    _events.tryEmit(msg)
                    return@launch
                }

                repository.updateDeliverable(deliverable.docId, qualityState = QualityState.PUBLISHING)
                repository.updateAgentState(AgentId.CHIEF, AgentState.EXECUTING, "Publishing to ${deliverable.typedPlatform.displayName}")

                val pubResult = when (deliverable.typedPlatform) {
                    PlatformType.FACEBOOK -> apiClient.publishFacebookTextPost(
                        pageId = conn.targetId,
                        message = "${deliverable.title}\n\n${deliverable.body}".trim()
                    )
                    PlatformType.YOUTUBE -> com.example.data.PublishResult(
                        success = false,
                        error = "YouTube resumable video upload requires a backend OAuth 2.0 server with a validated MP4 stream."
                    )
                }

                if (pubResult.success) {
                    repository.updateDeliverable(
                        deliverable.docId,
                        qualityState = QualityState.PUBLISHED,
                        externalPostId = pubResult.externalPostId,
                        publishError = null
                    )
                    repository.updateAgentState(AgentId.CHIEF, AgentState.COMPLETED, "Published verified post", incrementCompleted = true)
                    repository.logAudit("CHIEF", "PUBLISHED", "SUCCESS", "Confirmed external ID ${pubResult.externalPostId}.")
                    speakAs(AgentId.CHIEF, "Upload confirmed on ${deliverable.typedPlatform.displayName}.", lang)
                    _events.tryEmit("Published! ID: ${pubResult.externalPostId}")
                } else {
                    val err = pubResult.error ?: "External API rejected upload."
                    repository.updateDeliverable(deliverable.docId, qualityState = QualityState.FAILED, publishError = err)
                    repository.updateAgentState(AgentId.CHIEF, AgentState.ERROR, err, incrementFailed = true)
                    repository.logAudit("CHIEF", "PUBLISH_FAILED", "ERROR", err)
                    speakAs(AgentId.CHIEF, "Publishing failed. $err", lang)
                    _events.tryEmit(err)
                }
            } catch (e: Exception) {
                _events.tryEmit(e.localizedMessage ?: "Publishing failed.")
            }
        }
    }

    // --- Creative Editor Studio ---
    fun setSelectedImage(uri: Uri?) {
        _studioState.value = _studioState.value.copy(selectedImageUri = uri, statusMessage = null)
    }

    fun setSelectedVideo(uri: Uri?) {
        _studioState.value = _studioState.value.copy(selectedVideoUri = uri, videoInfo = null, statusMessage = null)
        if (uri != null) {
            viewModelScope.launch {
                val info = mediaEngine.inspectVideo(uri)
                if (info.isSuccess) {
                    _studioState.value = _studioState.value.copy(
                        videoInfo = info.getOrNull(),
                        statusMessage = "Video metadata verified."
                    )
                } else {
                    _studioState.value = _studioState.value.copy(
                        statusMessage = info.exceptionOrNull()?.localizedMessage ?: "Unable to read video."
                    )
                }
            }
        }
    }

    fun exportStudioImage(format: ExportFormat, headline: String, badge: String) {
        val uri = _studioState.value.selectedImageUri ?: run {
            _events.tryEmit("Pick an image first from the Photo Picker.")
            return
        }
        viewModelScope.launch {
            AgentPermissionRegistry.requirePermission(AgentId.EDITOR, AgentTool.MEDIA_IMAGE_EDIT)
            _studioState.value = _studioState.value.copy(busy = true, statusMessage = "Rendering ${format.label}...")
            repository.updateAgentState(AgentId.EDITOR, AgentState.EXECUTING, "Exporting ${format.label}")
            val res = mediaEngine.composeAndValidateImage(uri, format, headline, badge)
            res.onSuccess { report ->
                _studioState.value = _studioState.value.copy(
                    busy = false,
                    lastExport = report,
                    statusMessage = report.summary
                )
                repository.updateAgentState(AgentId.EDITOR, AgentState.COMPLETED, report.summary, incrementCompleted = true)
                repository.logAudit("EDITOR", "IMAGE_EXPORT", "SUCCESS", report.summary)
                _events.tryEmit(report.summary)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Image export failed."
                _studioState.value = _studioState.value.copy(busy = false, statusMessage = msg)
                repository.updateAgentState(AgentId.EDITOR, AgentState.ERROR, msg, incrementFailed = true)
                _events.tryEmit(msg)
            }
        }
    }

    fun exportTrimmedVideo(startMs: Long, endMs: Long) {
        val uri = _studioState.value.selectedVideoUri ?: run {
            _events.tryEmit("Pick a video first.")
            return
        }
        viewModelScope.launch {
            AgentPermissionRegistry.requirePermission(AgentId.EDITOR, AgentTool.MEDIA_VIDEO_INSPECT_TRIM)
            _studioState.value = _studioState.value.copy(busy = true, statusMessage = "Trimming & validating MP4...")
            repository.updateAgentState(AgentId.EDITOR, AgentState.EXECUTING, "Trimming video clip")
            val res = mediaEngine.trimAndValidateVideo(uri, startMs, endMs)
            res.onSuccess { report ->
                _studioState.value = _studioState.value.copy(
                    busy = false,
                    lastExport = report,
                    statusMessage = report.summary
                )
                repository.updateAgentState(AgentId.EDITOR, AgentState.COMPLETED, report.summary, incrementCompleted = true)
                repository.logAudit("EDITOR", "VIDEO_TRIM", "SUCCESS", report.summary)
                _events.tryEmit(report.summary)
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Video trim failed."
                _studioState.value = _studioState.value.copy(busy = false, statusMessage = msg)
                repository.updateAgentState(AgentId.EDITOR, AgentState.ERROR, msg, incrementFailed = true)
                _events.tryEmit(msg)
            }
        }
    }

    fun submitStudioExportToChief(title: String, caption: String, platform: PlatformType) {
        val export = _studioState.value.lastExport
        if (export == null || !export.valid) {
            _events.tryEmit("Export and validate a real media file before submitting to Chief.")
            return
        }
        viewModelScope.launch {
            AgentPermissionRegistry.requirePermission(AgentId.EDITOR, AgentTool.MEDIA_SUBMIT_TO_CHIEF)
            val res = repository.createDeliverable(
                title = title.ifBlank { "Studio Export • ${platform.displayName}" },
                body = caption.ifBlank { "Verified media asset prepared by Creative Editor." },
                tags = null,
                platform = platform,
                sourceAgent = AgentId.EDITOR,
                mediaFilePath = export.outputFilePath,
                mediaMimeType = export.mimeType,
                mediaValidated = true,
                mediaSummary = export.summary
            )
            if (res.isSuccess) {
                repository.updateAgentState(AgentId.EDITOR, AgentState.WAITING_FOR_APPROVAL, "Submitted to Chief Supervisor")
                repository.logAudit("EDITOR", "HANDOFF_TO_CHIEF", "INFO", "Delivered verified media (${export.summary}) to Chief.")
                speakAs(AgentId.EDITOR, "Finished asset verified and delivered to Chief Supervisor for review.")
                _events.tryEmit("Delivered to Chief Supervisor Review queue.")
            } else {
                _events.tryEmit("Failed to submit deliverable.")
            }
        }
    }

    fun discoverTrends(platform: PlatformType, nicheHint: String) {
        if (_isResearchingTrends.value) return
        _isResearchingTrends.value = true
        viewModelScope.launch {
            val lang = currentSettings()?.typedLanguage ?: VoiceLanguage.AUTO
            try {
                val agent = if (platform == PlatformType.YOUTUBE) AgentId.YOUTUBE else AgentId.FACEBOOK
                repository.updateAgentState(agent, AgentState.THINKING, "Researching topic opportunities")
                val drafts = aiService.discoverContentOpportunities(platform, nicheHint, lang)
                repository.saveTrends(platform, drafts)
                repository.updateAgentState(agent, AgentState.COMPLETED, "Saved ${drafts.size} topic suggestions", incrementCompleted = true)
                repository.logAudit(agent.name, "TREND_SUGGESTIONS", "SUCCESS", "Generated ${drafts.size} AI suggestions (non-API).")
                speakAs(agent, "I prepared ${drafts.size} content opportunities for ${platform.displayName}.")
                _events.tryEmit("Saved ${drafts.size} AI-labeled content opportunities.")
            } catch (e: InvalidApiKeyException) {
                val msg = e.message ?: "Saved API key is invalid. Please reconnect."
                handleInvalidAiKey(msg)
                _events.tryEmit(msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(e.localizedMessage ?: "Trend research failed.")
            } finally {
                _isResearchingTrends.value = false
            }
        }
    }

    // --- Settings & Account Verification ---
    fun updateAgentSettings(
        agentId: AgentId,
        wakeWord: String? = null,
        pitch: Double? = null,
        rate: Double? = null,
        language: VoiceLanguage? = null,
        enabled: Boolean? = null
    ) {
        viewModelScope.launch {
            repository.updateAgentConfig(agentId, wakeWord, pitch, rate, language, enabled)
            if (enabled == false) {
                activeJobs[agentId]?.cancel()
                repository.updateAgentState(agentId, AgentState.STANDBY, "Disabled by owner")
            }
        }
    }

    fun testAgentVoice(agentId: AgentId) {
        val profile = agentProfile(agentId)
        val lang = profile?.typedLanguage ?: VoiceLanguage.AUTO
        val sample = when (lang) {
            VoiceLanguage.BANGLA -> "আমি ${agentId.displayName}, আপনার নির্দেশের জন্য প্রস্তুত।"
            else -> "${agentId.displayName} online and standing by for ${profile?.wakeWord ?: agentId.defaultWakeWord}."
        }
        speakAs(agentId, sample, lang)
    }

    fun updateAutomationSettings(
        language: VoiceLanguage? = null,
        requireOwnerApproval: Boolean? = null,
        autonomousMode: Boolean? = null,
        dailyTaskLimit: Long? = null,
        externalRoutingUrl: String? = null
    ) {
        viewModelScope.launch {
            repository.updateSettings(
                language = language,
                requireOwnerApproval = requireOwnerApproval,
                autonomousMode = autonomousMode,
                dailyTaskLimit = dailyTaskLimit,
                externalRoutingUrl = externalRoutingUrl
            )
            _events.tryEmit("Automation settings saved.")
        }
    }

    fun verifyPlatformConnection(platform: PlatformType, oauthToken: String?) {
        viewModelScope.launch {
            val res = apiClient.verifyConnection(platform, oauthToken)
            repository.updateConnection(
                platform = platform,
                accountName = res.accountName,
                targetId = res.targetId,
                status = res.status,
                lastError = if (res.status == ConnectionStatus.CONNECTED) null else res.message
            )
            repository.logAudit(
                "SYSTEM",
                "OAUTH_${platform.name}_${res.status.name}",
                if (res.status == ConnectionStatus.CONNECTED) "SUCCESS" else "WARNING",
                res.message
            )
            _events.tryEmit(res.message)
        }
    }

    fun disconnectPlatform(platform: PlatformType) {
        apiClient.disconnect(platform)
        viewModelScope.launch {
            repository.updateConnection(
                platform = platform,
                accountName = "",
                targetId = "",
                status = ConnectionStatus.DISCONNECTED,
                lastError = null
            )
            repository.logAudit("SYSTEM", "OAUTH_${platform.name}_DISCONNECTED", "INFO", "Credentials cleared locally.")
            _events.tryEmit("${platform.displayName} disconnected.")
        }
    }

    fun deleteDraft(deliverable: Deliverable) {
        viewModelScope.launch {
            val res = repository.deleteDeliverable(deliverable.docId)
            if (res.isSuccess) _events.tryEmit("Draft removed.")
            else _events.tryEmit("Cannot delete published item.")
        }
    }

    private fun speakAs(agentId: AgentId, text: String, lang: VoiceLanguage = VoiceLanguage.AUTO) {
        val profile = agentProfile(agentId)
        voiceEngine.speak(
            agentId = agentId,
            text = text,
            pitch = (profile?.voicePitch ?: agentId.defaultPitch.toDouble()).toFloat(),
            rate = (profile?.voiceRate ?: agentId.defaultRate.toDouble()).toFloat(),
            language = lang
        )
    }

    private fun buildVerifiedSnapshot(): String {
        val delivs = currentDeliverables()
        val conns = currentConnections()
        val settings = currentSettings()
        val pending = delivs.count { it.typedQualityState == QualityState.PENDING_REVIEW }
        val needsRev = delivs.count { it.typedQualityState == QualityState.NEEDS_REVISION }
        val approved = delivs.count { it.typedQualityState == QualityState.APPROVED }
        val published = delivs.count { it.typedQualityState == QualityState.PUBLISHED }
        val failed = delivs.count { it.typedQualityState == QualityState.FAILED }
        val fbStatus = conns.firstOrNull { it.typedPlatform == PlatformType.FACEBOOK }?.status ?: "DISCONNECTED"
        val ytStatus = conns.firstOrNull { it.typedPlatform == PlatformType.YOUTUBE }?.status ?: "DISCONNECTED"
        return """
            Emergency Stop Active: ${settings?.emergencyStopActive ?: false}
            Owner Approval Required: ${settings?.requireOwnerApproval ?: true}
            Facebook API Connection: $fbStatus
            YouTube API Connection: $ytStatus
            Deliverables PENDING_REVIEW: $pending
            Deliverables NEEDS_REVISION: $needsRev
            Deliverables APPROVED: $approved
            Deliverables PUBLISHED: $published
            Deliverables FAILED: $failed
            Active Agents: ${currentAgents().count { it.enabled }} / 4
            Note: External analytics metrics (views/reach/watch time) are NOT available unless the respective official OAuth API is CONNECTED.
        """.trimIndent()
    }

    override fun onCleared() {
        super.onCleared()
        activeJobs.values.forEach { it.cancel() }
        voiceEngine.release()
    }
}
