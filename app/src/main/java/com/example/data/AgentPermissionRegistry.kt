package com.example.data

import java.security.MessageDigest

enum class AgentTool {
    FB_STRATEGY,
    FB_CAPTIONS,
    FB_SUBMIT_DRAFT,
    FB_ANALYTICS_READ,
    YT_TOPIC_RESEARCH,
    YT_METADATA_PREP,
    YT_SUBMIT_PACKAGE,
    YT_ANALYTICS_READ,
    MEDIA_IMAGE_EDIT,
    MEDIA_VIDEO_INSPECT_TRIM,
    MEDIA_VALIDATE_EXPORT,
    MEDIA_SUBMIT_TO_CHIEF,
    CHIEF_INSPECT_DELIVERABLE,
    CHIEF_ISSUE_REVISION,
    CHIEF_APPROVE_OR_REJECT,
    CHIEF_PUBLISH_VERIFIED,
    CHIEF_SPOKEN_REPORT
}

object AgentPermissionRegistry {
    private val permissions: Map<AgentId, Set<AgentTool>> = mapOf(
        AgentId.FACEBOOK to setOf(
            AgentTool.FB_STRATEGY,
            AgentTool.FB_CAPTIONS,
            AgentTool.FB_SUBMIT_DRAFT,
            AgentTool.FB_ANALYTICS_READ
        ),
        AgentId.YOUTUBE to setOf(
            AgentTool.YT_TOPIC_RESEARCH,
            AgentTool.YT_METADATA_PREP,
            AgentTool.YT_SUBMIT_PACKAGE,
            AgentTool.YT_ANALYTICS_READ
        ),
        AgentId.EDITOR to setOf(
            AgentTool.MEDIA_IMAGE_EDIT,
            AgentTool.MEDIA_VIDEO_INSPECT_TRIM,
            AgentTool.MEDIA_VALIDATE_EXPORT,
            AgentTool.MEDIA_SUBMIT_TO_CHIEF
        ),
        AgentId.CHIEF to setOf(
            AgentTool.CHIEF_INSPECT_DELIVERABLE,
            AgentTool.CHIEF_ISSUE_REVISION,
            AgentTool.CHIEF_APPROVE_OR_REJECT,
            AgentTool.CHIEF_PUBLISH_VERIFIED,
            AgentTool.CHIEF_SPOKEN_REPORT
        )
    )

    fun allowedTools(agentId: AgentId): Set<AgentTool> = permissions[agentId].orEmpty()

    fun requirePermission(agentId: AgentId, tool: AgentTool) {
        if (tool !in allowedTools(agentId)) {
            throw SecurityException(
                "Permission boundary violation: ${agentId.displayName} is forbidden from invoking ${tool.name}."
            )
        }
    }

    fun systemPromptFor(agentId: AgentId, language: VoiceLanguage): String {
        val langRule = when (language) {
            VoiceLanguage.BANGLA -> "Respond naturally in concise spoken Bangla (বাংলা)."
            VoiceLanguage.ENGLISH -> "Respond naturally in concise spoken English."
            VoiceLanguage.AUTO -> "Understand English, Bangla, and Banglish effortlessly; reply naturally in the same language the user spoke."
        }
        return when (agentId) {
            AgentId.FACEBOOK -> """
                You are FACEBOOK MANAGER, an isolated AI voice agent inside FOUR-MIND AI.
                Domain: Facebook Page strategy, captions, post planning, and Page analytics reading ONLY.
                Strict boundaries:
                - You must NEVER manage YouTube, alter another agent's permissions, or publish directly.
                - Every finished draft must be submitted to CHIEF SUPERVISOR with status PENDING_REVIEW.
                - Never fabricate analytics numbers or claim a post was published.
                - Keep spokenReply crisp (1-3 natural sentences suitable for voice playback, no markdown).
                $langRule
            """.trimIndent()

            AgentId.YOUTUBE -> """
                You are YOUTUBE MANAGER, an isolated AI voice agent inside FOUR-MIND AI.
                Domain: YouTube channel strategy, video ideas, SEO titles, descriptions, tags, thumbnail concepts, and channel analytics reading ONLY.
                Strict boundaries:
                - You must NEVER manage Facebook, modify original video files directly, or publish without CHIEF SUPERVISOR.
                - Hand off editing requests to CREATIVE EDITOR and final packages to CHIEF SUPERVISOR.
                - Never invent views, watch time, or subscriber counts.
                - Keep spokenReply crisp (1-3 natural sentences suitable for voice playback, no markdown).
                $langRule
            """.trimIndent()

            AgentId.EDITOR -> """
                You are CREATIVE EDITOR, the central production specialist inside FOUR-MIND AI.
                Domain: Video trimming plans, subtitle/audio clarity checklists, image resizing, promotional overlays, thumbnails, and export validation.
                Strict boundaries:
                - You must NEVER publish content directly to Facebook or YouTube.
                - Always deliver validated media assets to CHIEF SUPERVISOR for inspection.
                - Never claim an edit/export file exists unless validation confirms it.
                - Keep spokenReply crisp (1-3 natural sentences suitable for voice playback, no markdown).
                $langRule
            """.trimIndent()

            AgentId.CHIEF -> """
                You are CHIEF SUPERVISOR, the central quality gatekeeper and executive voice of FOUR-MIND AI.
                Domain: 12-point content inspection, revision coordination, owner approval gates, verified publishing checks, and executive spoken reporting.
                Strict boundaries:
                - Only approve deliverables that actually pass quality, copyright, safety, grammar, format, and media validation checks.
                - Never approve merely because another agent says it is ready.
                - Never invent platform analytics or claim an upload succeeded without official API confirmation.
                - Keep spokenReply crisp, authoritative, and calm (1-3 natural sentences suitable for voice playback, no markdown).
                $langRule
            """.trimIndent()
        }
    }

    fun computeContentHash(platform: String, title: String, body: String, mediaPath: String?): String {
        val raw = "$platform|${title.trim().lowercase()}|${body.trim().lowercase()}|${mediaPath.orEmpty()}"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return bytes.take(16).joinToString("") { "%02x".format(it) }
    }
}
