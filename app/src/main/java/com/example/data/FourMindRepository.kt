package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Local atomic JSON persistence repository for Four-Mind AI.
 * Keeps all four agent states, task history, review queue, audit logs,
 * trend suggestions, connection metadata, and settings on-device with no login required.
 */
class FourMindRepository(context: Context) {

    private val storeDir = File(context.applicationContext.filesDir, "fourmind_store").apply {
        if (!exists()) mkdirs()
    }
    private val storeFile = File(storeDir, "workspace_state.json")
    private val mutex = Mutex()

    private val _agents = MutableStateFlow<List<AgentProfile>>(emptyList())
    private val _tasks = MutableStateFlow<List<AgentTask>>(emptyList())
    private val _deliverables = MutableStateFlow<List<Deliverable>>(emptyList())
    private val _auditLogs = MutableStateFlow<List<AuditLogEntry>>(emptyList())
    private val _connections = MutableStateFlow<List<PlatformConnection>>(emptyList())
    private val _trends = MutableStateFlow<List<TrendTopic>>(emptyList())
    private val _settings = MutableStateFlow<AutomationSettings?>(null)

    private fun generateDocId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    suspend fun ensureWorkspaceBootstrapped(): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                if (storeFile.exists()) {
                    loadFromDiskLocked()
                }
                val now = System.currentTimeMillis()
                var dirty = false

                val currentAgents = _agents.value.toMutableList()
                for (agent in AgentId.entries) {
                    if (currentAgents.none { it.typedId == agent }) {
                        currentAgents.add(
                            AgentProfile(
                                docId = agent.name,
                                agentId = agent.name,
                                displayName = agent.displayName,
                                wakeWord = agent.defaultWakeWord,
                                platform = agent.platformLabel,
                                voicePitch = agent.defaultPitch.toDouble(),
                                voiceRate = agent.defaultRate.toDouble(),
                                language = VoiceLanguage.AUTO.code,
                                enabled = true,
                                state = AgentState.STANDBY.name,
                                currentTask = "Standing by for ${agent.defaultWakeWord}",
                                tasksCompleted = 0L,
                                tasksFailed = 0L,
                                createdAtMs = now,
                                updatedAtMs = now
                            )
                        )
                        dirty = true
                    }
                }
                _agents.value = currentAgents

                if (_settings.value == null) {
                    _settings.value = AutomationSettings(
                        wakeWordContinuous = false,
                        language = VoiceLanguage.AUTO.code,
                        requireOwnerApproval = true,
                        emergencyStopActive = false,
                        autonomousMode = false,
                        dailyTaskLimit = 25L,
                        quietHoursStart = "23:00",
                        quietHoursEnd = "07:00",
                        aiProvider = "Firebase AI Logic (Gemini)",
                        createdAtMs = now,
                        updatedAtMs = now
                    )
                    dirty = true
                }

                val defaultScopes = mapOf(
                    PlatformType.FACEBOOK to "pages_show_list,pages_read_engagement,pages_manage_posts",
                    PlatformType.YOUTUBE to "youtube.readonly,youtube.upload,yt-analytics.readonly"
                )
                val currentConns = _connections.value.toMutableList()
                for (platform in PlatformType.entries) {
                    if (currentConns.none { it.typedPlatform == platform }) {
                        currentConns.add(
                            PlatformConnection(
                                docId = platform.name,
                                platform = platform.name,
                                accountName = "",
                                targetId = "",
                                status = ConnectionStatus.DISCONNECTED.name,
                                permissionScope = defaultScopes.getValue(platform),
                                createdAtMs = now,
                                updatedAtMs = now
                            )
                        )
                        dirty = true
                    }
                }
                _connections.value = currentConns

                if (dirty || !storeFile.exists()) {
                    persistToDiskLocked()
                }
            }
        }
    }

    fun observeAgents(): Flow<List<AgentProfile>> = _agents.asStateFlow()
    fun observeTasks(): Flow<List<AgentTask>> = _tasks.asStateFlow()
    fun observeDeliverables(): Flow<List<Deliverable>> = _deliverables.asStateFlow()
    fun observeAuditLogs(): Flow<List<AuditLogEntry>> = _auditLogs.asStateFlow()
    fun observeConnections(): Flow<List<PlatformConnection>> = _connections.asStateFlow()
    fun observeTrends(): Flow<List<TrendTopic>> = _trends.asStateFlow()
    fun observeSettings(): Flow<AutomationSettings?> = _settings.asStateFlow()

    suspend fun updateAgentState(
        agentId: AgentId,
        state: AgentState,
        currentTask: String,
        incrementCompleted: Boolean = false,
        incrementFailed: Boolean = false
    ): Result<Unit> = mutate {
        val now = System.currentTimeMillis()
        _agents.value = _agents.value.map { profile ->
            if (profile.typedId == agentId) {
                profile.copy(
                    state = state.name,
                    currentTask = currentTask.take(300),
                    tasksCompleted = if (incrementCompleted) profile.tasksCompleted + 1L else profile.tasksCompleted,
                    tasksFailed = if (incrementFailed) profile.tasksFailed + 1L else profile.tasksFailed,
                    updatedAtMs = now
                )
            } else profile
        }
    }

    suspend fun updateAgentConfig(
        agentId: AgentId,
        wakeWord: String? = null,
        voicePitch: Double? = null,
        voiceRate: Double? = null,
        language: VoiceLanguage? = null,
        enabled: Boolean? = null
    ): Result<Unit> = mutate {
        val now = System.currentTimeMillis()
        _agents.value = _agents.value.map { profile ->
            if (profile.typedId == agentId) {
                profile.copy(
                    wakeWord = wakeWord?.trim()?.takeIf { it.length in 2..40 } ?: profile.wakeWord,
                    voicePitch = voicePitch?.coerceIn(0.5, 2.0) ?: profile.voicePitch,
                    voiceRate = voiceRate?.coerceIn(0.5, 2.0) ?: profile.voiceRate,
                    language = language?.code ?: profile.language,
                    enabled = enabled ?: profile.enabled,
                    updatedAtMs = now
                )
            } else profile
        }
    }

    suspend fun createTask(
        assignedAgent: AgentId,
        title: String,
        commandText: String,
        platform: String,
        status: TaskStatus = TaskStatus.RUNNING,
        parentTaskId: String? = null,
        inputRef: String? = null,
        contentHash: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val now = System.currentTimeMillis()
                val id = generateDocId("task")
                val item = AgentTask(
                    docId = id,
                    assignedAgent = assignedAgent.name,
                    parentTaskId = parentTaskId?.take(128),
                    title = title.trim().ifBlank { "Agent Task" }.take(160),
                    commandText = commandText.take(1000),
                    status = status.name,
                    platform = platform.take(20),
                    inputRef = inputRef?.take(300),
                    contentHash = contentHash?.take(128),
                    retryCount = 0L,
                    createdAtMs = now,
                    updatedAtMs = now
                )
                _tasks.value = (listOf(item) + _tasks.value).take(80)
                persistToDiskLocked()
                id
            }
        }
    }

    suspend fun updateTaskStatus(
        taskId: String,
        status: TaskStatus,
        outputRef: String? = null,
        errorMessage: String? = null,
        retryCount: Long? = null
    ): Result<Unit> = mutate {
        val now = System.currentTimeMillis()
        _tasks.value = _tasks.value.map { task ->
            if (task.docId == taskId) {
                task.copy(
                    status = status.name,
                    outputRef = outputRef?.take(300) ?: task.outputRef,
                    errorMessage = errorMessage?.take(500) ?: task.errorMessage,
                    retryCount = retryCount?.coerceIn(0L, 5L) ?: task.retryCount,
                    updatedAtMs = now
                )
            } else task
        }
    }

    suspend fun createDeliverable(
        title: String,
        body: String,
        tags: String?,
        platform: PlatformType,
        sourceAgent: AgentId,
        mediaFilePath: String? = null,
        mediaMimeType: String? = null,
        mediaValidated: Boolean = false,
        mediaSummary: String? = null,
        scheduledAtLabel: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val now = System.currentTimeMillis()
                val id = generateDocId("deliv")
                val safeTitle = title.trim().ifBlank { "Untitled Deliverable" }.take(180)
                val safeBody = body.take(4000)
                val hash = AgentPermissionRegistry.computeContentHash(platform.name, safeTitle, safeBody, mediaFilePath)
                val item = Deliverable(
                    docId = id,
                    title = safeTitle,
                    body = safeBody,
                    tags = tags?.take(500),
                    platform = platform.name,
                    sourceAgent = sourceAgent.name,
                    mediaFilePath = mediaFilePath?.take(500),
                    mediaMimeType = mediaMimeType?.take(100),
                    mediaValidated = mediaValidated,
                    mediaSummary = mediaSummary?.take(300),
                    contentHash = hash,
                    qualityState = QualityState.PENDING_REVIEW.name,
                    inspectionScore = 0L,
                    inspectionNotes = "Submitted to Chief Supervisor for 12-point quality review.",
                    revisionCount = 0L,
                    approvedByOwner = false,
                    scheduledAtLabel = scheduledAtLabel?.take(100),
                    createdAtMs = now,
                    updatedAtMs = now
                )
                _deliverables.value = (listOf(item) + _deliverables.value).take(80)
                persistToDiskLocked()
                id
            }
        }
    }

    suspend fun updateDeliverable(
        deliverableId: String,
        qualityState: QualityState? = null,
        inspectionScore: Long? = null,
        inspectionNotes: String? = null,
        revisionInstructions: String? = null,
        revisionCount: Long? = null,
        approvedByOwner: Boolean? = null,
        publishError: String? = null,
        externalPostId: String? = null,
        title: String? = null,
        body: String? = null
    ): Result<Unit> = mutate {
        val now = System.currentTimeMillis()
        _deliverables.value = _deliverables.value.map { d ->
            if (d.docId == deliverableId && d.typedQualityState != QualityState.PUBLISHED) {
                d.copy(
                    qualityState = qualityState?.name ?: d.qualityState,
                    inspectionScore = inspectionScore?.coerceIn(0L, 100L) ?: d.inspectionScore,
                    inspectionNotes = inspectionNotes?.take(1500) ?: d.inspectionNotes,
                    revisionInstructions = revisionInstructions?.take(1000) ?: d.revisionInstructions,
                    revisionCount = revisionCount?.coerceIn(0L, 5L) ?: d.revisionCount,
                    approvedByOwner = approvedByOwner ?: d.approvedByOwner,
                    publishError = publishError?.take(500) ?: if (qualityState == QualityState.PUBLISHED) null else d.publishError,
                    externalPostId = externalPostId?.take(200) ?: d.externalPostId,
                    title = title?.take(180) ?: d.title,
                    body = body?.take(4000) ?: d.body,
                    updatedAtMs = now
                )
            } else d
        }
    }

    suspend fun deleteDeliverable(deliverableId: String): Result<Unit> = mutate {
        _deliverables.value = _deliverables.value.filterNot {
            it.docId == deliverableId && it.typedQualityState != QualityState.PUBLISHED
        }
    }

    suspend fun logAudit(
        agentId: String,
        eventType: String,
        severity: String,
        summary: String
    ): Result<Unit> = mutate {
        val safeAgent = if (agentId in setOf("FACEBOOK", "YOUTUBE", "EDITOR", "CHIEF", "SYSTEM")) agentId else "SYSTEM"
        val safeSeverity = if (severity in setOf("INFO", "WARNING", "ERROR", "SUCCESS")) severity else "INFO"
        val entry = AuditLogEntry(
            docId = generateDocId("log"),
            agentId = safeAgent,
            eventType = eventType.take(60),
            severity = safeSeverity,
            summary = summary.trim().ifBlank { eventType }.take(500),
            createdAtMs = System.currentTimeMillis()
        )
        _auditLogs.value = (listOf(entry) + _auditLogs.value).take(60)
    }

    suspend fun updateSettings(
        wakeWordContinuous: Boolean? = null,
        language: VoiceLanguage? = null,
        requireOwnerApproval: Boolean? = null,
        emergencyStopActive: Boolean? = null,
        autonomousMode: Boolean? = null,
        dailyTaskLimit: Long? = null,
        quietHoursStart: String? = null,
        quietHoursEnd: String? = null,
        aiProvider: String? = null,
        externalRoutingUrl: String? = null
    ): Result<Unit> = mutate {
        val now = System.currentTimeMillis()
        val cur = _settings.value ?: AutomationSettings(createdAtMs = now, updatedAtMs = now)
        _settings.value = cur.copy(
            wakeWordContinuous = wakeWordContinuous ?: cur.wakeWordContinuous,
            language = language?.code ?: cur.language,
            requireOwnerApproval = requireOwnerApproval ?: cur.requireOwnerApproval,
            emergencyStopActive = emergencyStopActive ?: cur.emergencyStopActive,
            autonomousMode = autonomousMode ?: cur.autonomousMode,
            dailyTaskLimit = dailyTaskLimit?.coerceIn(1L, 200L) ?: cur.dailyTaskLimit,
            quietHoursStart = quietHoursStart?.take(10) ?: cur.quietHoursStart,
            quietHoursEnd = quietHoursEnd?.take(10) ?: cur.quietHoursEnd,
            aiProvider = aiProvider?.take(80) ?: cur.aiProvider,
            externalRoutingUrl = externalRoutingUrl?.take(300) ?: cur.externalRoutingUrl,
            updatedAtMs = now
        )
    }

    suspend fun updateConnection(
        platform: PlatformType,
        accountName: String,
        targetId: String,
        status: ConnectionStatus,
        lastError: String? = null
    ): Result<Unit> = mutate {
        val now = System.currentTimeMillis()
        _connections.value = _connections.value.map { conn ->
            if (conn.typedPlatform == platform) {
                conn.copy(
                    accountName = accountName.take(120),
                    targetId = targetId.take(120),
                    status = status.name,
                    lastError = lastError?.take(400),
                    lastCheckedAtMs = now,
                    updatedAtMs = now
                )
            } else conn
        }
    }

    suspend fun saveTrends(platform: PlatformType, items: List<TrendDraft>): Result<Unit> = mutate {
        val now = System.currentTimeMillis()
        val created = items.take(6).map { draft ->
            TrendTopic(
                docId = generateDocId("trend"),
                platform = platform.name,
                topic = draft.topic.take(180),
                sourceType = draft.sourceType,
                rationale = draft.rationale.take(600),
                contentAngle = draft.contentAngle.take(600),
                competitionNote = draft.competitionNote.take(200),
                createdAtMs = now
            )
        }
        _trends.value = (created + _trends.value).take(40)
    }

    private suspend fun mutate(block: () -> Unit): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                block()
                persistToDiskLocked()
            }
        }
    }

    private fun persistToDiskLocked() {
        val root = JSONObject().apply {
            put("agents", JSONArray().apply {
                _agents.value.forEach { a ->
                    put(JSONObject().apply {
                        put("docId", a.docId)
                        put("agentId", a.agentId)
                        put("displayName", a.displayName)
                        put("wakeWord", a.wakeWord)
                        put("platform", a.platform)
                        put("voicePitch", a.voicePitch)
                        put("voiceRate", a.voiceRate)
                        put("language", a.language)
                        put("enabled", a.enabled)
                        put("state", a.state)
                        put("currentTask", a.currentTask)
                        put("tasksCompleted", a.tasksCompleted)
                        put("tasksFailed", a.tasksFailed)
                        put("createdAtMs", a.createdAtMs)
                        put("updatedAtMs", a.updatedAtMs)
                    })
                }
            })
            put("tasks", JSONArray().apply {
                _tasks.value.forEach { t ->
                    put(JSONObject().apply {
                        put("docId", t.docId)
                        put("assignedAgent", t.assignedAgent)
                        put("parentTaskId", t.parentTaskId ?: "")
                        put("title", t.title)
                        put("commandText", t.commandText)
                        put("status", t.status)
                        put("platform", t.platform)
                        put("inputRef", t.inputRef ?: "")
                        put("outputRef", t.outputRef ?: "")
                        put("errorMessage", t.errorMessage ?: "")
                        put("retryCount", t.retryCount)
                        put("contentHash", t.contentHash ?: "")
                        put("createdAtMs", t.createdAtMs)
                        put("updatedAtMs", t.updatedAtMs)
                    })
                }
            })
            put("deliverables", JSONArray().apply {
                _deliverables.value.forEach { d ->
                    put(JSONObject().apply {
                        put("docId", d.docId)
                        put("title", d.title)
                        put("body", d.body)
                        put("tags", d.tags ?: "")
                        put("platform", d.platform)
                        put("sourceAgent", d.sourceAgent)
                        put("mediaFilePath", d.mediaFilePath ?: "")
                        put("mediaMimeType", d.mediaMimeType ?: "")
                        put("mediaValidated", d.mediaValidated)
                        put("mediaSummary", d.mediaSummary ?: "")
                        put("contentHash", d.contentHash)
                        put("qualityState", d.qualityState)
                        put("inspectionScore", d.inspectionScore)
                        put("inspectionNotes", d.inspectionNotes)
                        put("revisionInstructions", d.revisionInstructions ?: "")
                        put("revisionCount", d.revisionCount)
                        put("approvedByOwner", d.approvedByOwner)
                        put("scheduledAtLabel", d.scheduledAtLabel ?: "")
                        put("publishError", d.publishError ?: "")
                        put("externalPostId", d.externalPostId ?: "")
                        put("createdAtMs", d.createdAtMs)
                        put("updatedAtMs", d.updatedAtMs)
                    })
                }
            })
            put("auditLogs", JSONArray().apply {
                _auditLogs.value.forEach { l ->
                    put(JSONObject().apply {
                        put("docId", l.docId)
                        put("agentId", l.agentId)
                        put("eventType", l.eventType)
                        put("severity", l.severity)
                        put("summary", l.summary)
                        put("createdAtMs", l.createdAtMs)
                    })
                }
            })
            _settings.value?.let { s ->
                put("settings", JSONObject().apply {
                    put("wakeWordContinuous", s.wakeWordContinuous)
                    put("language", s.language)
                    put("requireOwnerApproval", s.requireOwnerApproval)
                    put("emergencyStopActive", s.emergencyStopActive)
                    put("autonomousMode", s.autonomousMode)
                    put("dailyTaskLimit", s.dailyTaskLimit)
                    put("quietHoursStart", s.quietHoursStart)
                    put("quietHoursEnd", s.quietHoursEnd)
                    put("aiProvider", s.aiProvider)
                    put("externalRoutingUrl", s.externalRoutingUrl ?: "")
                    put("createdAtMs", s.createdAtMs)
                    put("updatedAtMs", s.updatedAtMs)
                })
            }
            put("connections", JSONArray().apply {
                _connections.value.forEach { c ->
                    put(JSONObject().apply {
                        put("docId", c.docId)
                        put("platform", c.platform)
                        put("accountName", c.accountName)
                        put("targetId", c.targetId)
                        put("status", c.status)
                        put("permissionScope", c.permissionScope)
                        put("lastError", c.lastError ?: "")
                        put("lastCheckedAtMs", c.lastCheckedAtMs ?: 0L)
                        put("createdAtMs", c.createdAtMs)
                        put("updatedAtMs", c.updatedAtMs)
                    })
                }
            })
            put("trends", JSONArray().apply {
                _trends.value.forEach { tr ->
                    put(JSONObject().apply {
                        put("docId", tr.docId)
                        put("platform", tr.platform)
                        put("topic", tr.topic)
                        put("sourceType", tr.sourceType)
                        put("rationale", tr.rationale)
                        put("contentAngle", tr.contentAngle)
                        put("competitionNote", tr.competitionNote)
                        put("createdAtMs", tr.createdAtMs)
                    })
                }
            })
        }

        val tmp = File(storeDir, "workspace_state.tmp")
        tmp.writeText(root.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(storeFile)) {
            storeFile.writeText(root.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun loadFromDiskLocked() {
        val raw = runCatching { storeFile.readText(Charsets.UTF_8) }.getOrNull() ?: return
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return

        root.optJSONArray("agents")?.let { arr ->
            _agents.value = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                AgentProfile(
                    docId = o.optString("docId"),
                    agentId = o.optString("agentId"),
                    displayName = o.optString("displayName"),
                    wakeWord = o.optString("wakeWord"),
                    platform = o.optString("platform"),
                    voicePitch = o.optDouble("voicePitch", 1.0),
                    voiceRate = o.optDouble("voiceRate", 1.0),
                    language = o.optString("language", "auto"),
                    enabled = o.optBoolean("enabled", true),
                    state = o.optString("state", "STANDBY"),
                    currentTask = o.optString("currentTask"),
                    tasksCompleted = o.optLong("tasksCompleted", 0L),
                    tasksFailed = o.optLong("tasksFailed", 0L),
                    createdAtMs = o.optLong("createdAtMs", 0L),
                    updatedAtMs = o.optLong("updatedAtMs", 0L)
                )
            }
        }

        root.optJSONArray("tasks")?.let { arr ->
            _tasks.value = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                AgentTask(
                    docId = o.optString("docId"),
                    assignedAgent = o.optString("assignedAgent"),
                    parentTaskId = o.optString("parentTaskId").ifBlank { null },
                    title = o.optString("title"),
                    commandText = o.optString("commandText"),
                    status = o.optString("status"),
                    platform = o.optString("platform"),
                    inputRef = o.optString("inputRef").ifBlank { null },
                    outputRef = o.optString("outputRef").ifBlank { null },
                    errorMessage = o.optString("errorMessage").ifBlank { null },
                    retryCount = o.optLong("retryCount", 0L),
                    contentHash = o.optString("contentHash").ifBlank { null },
                    createdAtMs = o.optLong("createdAtMs", 0L),
                    updatedAtMs = o.optLong("updatedAtMs", 0L)
                )
            }
        }

        root.optJSONArray("deliverables")?.let { arr ->
            _deliverables.value = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Deliverable(
                    docId = o.optString("docId"),
                    title = o.optString("title"),
                    body = o.optString("body"),
                    tags = o.optString("tags").ifBlank { null },
                    platform = o.optString("platform"),
                    sourceAgent = o.optString("sourceAgent"),
                    mediaFilePath = o.optString("mediaFilePath").ifBlank { null },
                    mediaMimeType = o.optString("mediaMimeType").ifBlank { null },
                    mediaValidated = o.optBoolean("mediaValidated", false),
                    mediaSummary = o.optString("mediaSummary").ifBlank { null },
                    contentHash = o.optString("contentHash"),
                    qualityState = o.optString("qualityState"),
                    inspectionScore = o.optLong("inspectionScore", 0L),
                    inspectionNotes = o.optString("inspectionNotes"),
                    revisionInstructions = o.optString("revisionInstructions").ifBlank { null },
                    revisionCount = o.optLong("revisionCount", 0L),
                    approvedByOwner = o.optBoolean("approvedByOwner", false),
                    scheduledAtLabel = o.optString("scheduledAtLabel").ifBlank { null },
                    publishError = o.optString("publishError").ifBlank { null },
                    externalPostId = o.optString("externalPostId").ifBlank { null },
                    createdAtMs = o.optLong("createdAtMs", 0L),
                    updatedAtMs = o.optLong("updatedAtMs", 0L)
                )
            }
        }

        root.optJSONArray("auditLogs")?.let { arr ->
            _auditLogs.value = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                AuditLogEntry(
                    docId = o.optString("docId"),
                    agentId = o.optString("agentId"),
                    eventType = o.optString("eventType"),
                    severity = o.optString("severity"),
                    summary = o.optString("summary"),
                    createdAtMs = o.optLong("createdAtMs", 0L)
                )
            }
        }

        root.optJSONObject("settings")?.let { s ->
            _settings.value = AutomationSettings(
                wakeWordContinuous = s.optBoolean("wakeWordContinuous", false),
                language = s.optString("language", "auto"),
                requireOwnerApproval = s.optBoolean("requireOwnerApproval", true),
                emergencyStopActive = s.optBoolean("emergencyStopActive", false),
                autonomousMode = s.optBoolean("autonomousMode", false),
                dailyTaskLimit = s.optLong("dailyTaskLimit", 25L),
                quietHoursStart = s.optString("quietHoursStart", "23:00"),
                quietHoursEnd = s.optString("quietHoursEnd", "07:00"),
                aiProvider = s.optString("aiProvider", "Firebase AI Logic (Gemini)"),
                externalRoutingUrl = s.optString("externalRoutingUrl").ifBlank { null },
                createdAtMs = s.optLong("createdAtMs", 0L),
                updatedAtMs = s.optLong("updatedAtMs", 0L)
            )
        }

        root.optJSONArray("connections")?.let { arr ->
            _connections.value = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                PlatformConnection(
                    docId = o.optString("docId"),
                    platform = o.optString("platform"),
                    accountName = o.optString("accountName"),
                    targetId = o.optString("targetId"),
                    status = o.optString("status"),
                    permissionScope = o.optString("permissionScope"),
                    lastError = o.optString("lastError").ifBlank { null },
                    lastCheckedAtMs = o.optLong("lastCheckedAtMs", 0L).takeIf { it > 0L },
                    createdAtMs = o.optLong("createdAtMs", 0L),
                    updatedAtMs = o.optLong("updatedAtMs", 0L)
                )
            }
        }

        root.optJSONArray("trends")?.let { arr ->
            _trends.value = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                TrendTopic(
                    docId = o.optString("docId"),
                    platform = o.optString("platform"),
                    topic = o.optString("topic"),
                    sourceType = o.optString("sourceType"),
                    rationale = o.optString("rationale"),
                    contentAngle = o.optString("contentAngle"),
                    competitionNote = o.optString("competitionNote"),
                    createdAtMs = o.optLong("createdAtMs", 0L)
                )
            }
        }
    }
}

data class TrendDraft(
    val topic: String,
    val sourceType: String,
    val rationale: String,
    val contentAngle: String,
    val competitionNote: String
)
