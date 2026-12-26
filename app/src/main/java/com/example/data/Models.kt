package com.example.data

enum class AgentId(
    val displayName: String,
    val shortName: String,
    val defaultWakeWord: String,
    val platformLabel: String,
    val roleSummary: String,
    val defaultPitch: Float,
    val defaultRate: Float,
    val boundaryRule: String
) {
    FACEBOOK(
        displayName = "Facebook Manager",
        shortName = "FACEBOOK",
        defaultWakeWord = "Hey Facebook",
        platformLabel = "Facebook Page",
        roleSummary = "Marketing strategy, captions, trending ideas, post planning, and Page analytics.",
        defaultPitch = 1.05f,
        defaultRate = 1.02f,
        boundaryRule = "Facebook services only. Cannot touch YouTube or publish directly without Chief."
    ),
    YOUTUBE(
        displayName = "YouTube Manager",
        shortName = "YOUTUBE",
        defaultWakeWord = "Hey YouTube",
        platformLabel = "YouTube Channel",
        roleSummary = "Video ideas, titles, descriptions, tags, thumbnail concepts, and channel analytics.",
        defaultPitch = 0.96f,
        defaultRate = 1.05f,
        boundaryRule = "YouTube services only. Cannot alter original media files or publish without Chief."
    ),
    EDITOR(
        displayName = "Creative Editor",
        shortName = "EDITOR",
        defaultWakeWord = "Hey Editor",
        platformLabel = "Production Studio",
        roleSummary = "Video trimming, image resizing, overlays, subtitles prep, and output quality validation.",
        defaultPitch = 1.12f,
        defaultRate = 0.98f,
        boundaryRule = "Production only. Never publishes directly; delivers verified files to Chief."
    ),
    CHIEF(
        displayName = "Chief Supervisor",
        shortName = "CHIEF",
        defaultWakeWord = "Hey Chief",
        platformLabel = "Quality & Publish",
        roleSummary = "12-point inspection, revision loop, owner approvals, verified publishing, and voice reports.",
        defaultPitch = 0.88f,
        defaultRate = 0.94f,
        boundaryRule = "Exclusive publishing authority. Requires verified OAuth and owner approval."
    );

    companion object {
        fun safeParse(raw: String?): AgentId =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CHIEF
    }
}

enum class AgentState(val label: String) {
    STANDBY("STANDBY"),
    LISTENING("LISTENING"),
    THINKING("THINKING"),
    EXECUTING("EXECUTING"),
    REVIEWING("REVIEWING"),
    WAITING_FOR_APPROVAL("APPROVAL"),
    COMPLETED("COMPLETED"),
    ERROR("ERROR");

    companion object {
        fun safeParse(raw: String?): AgentState =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: STANDBY
    }
}

enum class QualityState(val label: String) {
    PENDING_REVIEW("PENDING REVIEW"),
    APPROVED("APPROVED"),
    NEEDS_REVISION("NEEDS REVISION"),
    REJECTED("REJECTED"),
    PUBLISHING("PUBLISHING"),
    PUBLISHED("PUBLISHED"),
    FAILED("FAILED");

    companion object {
        fun safeParse(raw: String?): QualityState =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING_REVIEW
    }
}

enum class TaskStatus(val label: String) {
    QUEUED("QUEUED"),
    RUNNING("RUNNING"),
    NEEDS_REVISION("NEEDS REVISION"),
    WAITING_FOR_APPROVAL("AWAITING APPROVAL"),
    COMPLETED("COMPLETED"),
    FAILED("FAILED"),
    CANCELLED("CANCELLED");

    companion object {
        fun safeParse(raw: String?): TaskStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QUEUED
    }
}

enum class PlatformType(val displayName: String) {
    FACEBOOK("Facebook"),
    YOUTUBE("YouTube");

    companion object {
        fun safeParse(raw: String?): PlatformType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FACEBOOK
    }
}

enum class ConnectionStatus(val label: String) {
    DISCONNECTED("DISCONNECTED"),
    CONNECTED("CONNECTED"),
    EXPIRED("EXPIRED"),
    ERROR("ERROR");

    companion object {
        fun safeParse(raw: String?): ConnectionStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DISCONNECTED
    }
}

enum class VoiceLanguage(val code: String, val label: String, val bcp47: String) {
    AUTO("auto", "Banglish / Auto", "en-US"),
    ENGLISH("en", "English", "en-US"),
    BANGLA("bn", "বাংলা (Bangla)", "bn-BD");

    companion object {
        fun safeParse(raw: String?): VoiceLanguage =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

enum class ExportFormat(
    val label: String,
    val width: Int,
    val height: Int,
    val targetPlatform: PlatformType
) {
    YOUTUBE_THUMBNAIL("YouTube 16:9", 1280, 720, PlatformType.YOUTUBE),
    FACEBOOK_SQUARE("Facebook 1:1", 1080, 1080, PlatformType.FACEBOOK),
    FACEBOOK_PORTRAIT("Facebook 4:5", 1080, 1350, PlatformType.FACEBOOK),
    VERTICAL_REEL("Reel / Short 9:16", 1080, 1920, PlatformType.YOUTUBE)
}

data class AgentProfile(
    val docId: String = "",
    val agentId: String = AgentId.CHIEF.name,
    val displayName: String = "",
    val wakeWord: String = "",
    val platform: String = "",
    val voicePitch: Double = 1.0,
    val voiceRate: Double = 1.0,
    val language: String = "auto",
    val enabled: Boolean = true,
    val state: String = AgentState.STANDBY.name,
    val currentTask: String = "Ready for voice command",
    val tasksCompleted: Long = 0L,
    val tasksFailed: Long = 0L,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val typedId: AgentId get() = AgentId.safeParse(agentId)
    val typedState: AgentState get() = AgentState.safeParse(state)
    val typedLanguage: VoiceLanguage get() = VoiceLanguage.safeParse(language)
}

data class AgentTask(
    val docId: String = "",
    val assignedAgent: String = AgentId.CHIEF.name,
    val parentTaskId: String? = null,
    val title: String = "",
    val commandText: String = "",
    val status: String = TaskStatus.QUEUED.name,
    val platform: String = "SYSTEM",
    val inputRef: String? = null,
    val outputRef: String? = null,
    val errorMessage: String? = null,
    val retryCount: Long = 0L,
    val contentHash: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val typedAgent: AgentId get() = AgentId.safeParse(assignedAgent)
    val typedStatus: TaskStatus get() = TaskStatus.safeParse(status)
}

data class Deliverable(
    val docId: String = "",
    val title: String = "",
    val body: String = "",
    val tags: String? = null,
    val platform: String = PlatformType.FACEBOOK.name,
    val sourceAgent: String = AgentId.FACEBOOK.name,
    val mediaFilePath: String? = null,
    val mediaMimeType: String? = null,
    val mediaValidated: Boolean = false,
    val mediaSummary: String? = null,
    val contentHash: String = "",
    val qualityState: String = QualityState.PENDING_REVIEW.name,
    val inspectionScore: Long = 0L,
    val inspectionNotes: String = "",
    val revisionInstructions: String? = null,
    val revisionCount: Long = 0L,
    val approvedByOwner: Boolean = false,
    val scheduledAtLabel: String? = null,
    val publishError: String? = null,
    val externalPostId: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val typedPlatform: PlatformType get() = PlatformType.safeParse(platform)
    val typedSourceAgent: AgentId get() = AgentId.safeParse(sourceAgent)
    val typedQualityState: QualityState get() = QualityState.safeParse(qualityState)
}

data class AuditLogEntry(
    val docId: String = "",
    val agentId: String = "SYSTEM",
    val eventType: String = "SYSTEM",
    val severity: String = "INFO",
    val summary: String = "",
    val createdAtMs: Long = 0L
)

data class AutomationSettings(
    val wakeWordContinuous: Boolean = false,
    val language: String = "auto",
    val requireOwnerApproval: Boolean = true,
    val emergencyStopActive: Boolean = false,
    val autonomousMode: Boolean = false,
    val dailyTaskLimit: Long = 25L,
    val quietHoursStart: String = "23:00",
    val quietHoursEnd: String = "07:00",
    val aiProvider: String = "Firebase AI Logic (Gemini)",
    val externalRoutingUrl: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val typedLanguage: VoiceLanguage get() = VoiceLanguage.safeParse(language)
}

data class PlatformConnection(
    val docId: String = "",
    val platform: String = PlatformType.FACEBOOK.name,
    val accountName: String = "",
    val targetId: String = "",
    val status: String = ConnectionStatus.DISCONNECTED.name,
    val permissionScope: String = "",
    val lastError: String? = null,
    val lastCheckedAtMs: Long? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    val typedPlatform: PlatformType get() = PlatformType.safeParse(platform)
    val typedStatus: ConnectionStatus get() = ConnectionStatus.safeParse(status)
}

data class TrendTopic(
    val docId: String = "",
    val platform: String = PlatformType.YOUTUBE.name,
    val topic: String = "",
    val sourceType: String = "AI_SUGGESTION",
    val rationale: String = "",
    val contentAngle: String = "",
    val competitionNote: String = "",
    val createdAtMs: Long = 0L
) {
    val typedPlatform: PlatformType get() = PlatformType.safeParse(platform)
}

sealed interface StreamState<out T> {
    data object Loading : StreamState<Nothing>
    data class Ready<T>(val data: T) : StreamState<T>
    data class Error(val message: String) : StreamState<Nothing>
}
