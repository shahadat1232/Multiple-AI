package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AgentCommandResult(
    val spokenReply: String,
    val taskTitle: String,
    val createDeliverable: Boolean,
    val deliverableTitle: String,
    val deliverableBody: String,
    val deliverableTags: String,
    val platform: PlatformType,
    val handoffToEditor: Boolean,
    val requestOwnerReport: Boolean
)

data class InspectionVerdict(
    val qualityState: QualityState,
    val score: Int,
    val notes: String,
    val revisionInstructions: String,
    val spokenVerdict: String
)

data class ApiValidationResult(
    val valid: Boolean,
    val resolvedModelId: String = "",
    val unauthorized: Boolean = false,
    val message: String
)

class InvalidApiKeyException(message: String) : Exception(message)

/**
 * Direct API-key-powered AI routing client backed by Android Keystore AES-GCM vault.
 * Supports Gemini API (via x-goog-api-key header) and OpenAI-compatible providers
 * including LLM.kiwi Auto (via Authorization Bearer header).
 * Never logs, prints, or exposes saved API keys.
 */
class AgentAiService(private val vault: SecureTokenVault) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun validateApiKey(
        provider: AiProviderType,
        apiKey: String,
        baseUrlOverride: String? = null
    ): ApiValidationResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.length < 12) {
            return@withContext ApiValidationResult(
                valid = false,
                message = "API key looks too short. Please paste a valid key."
            )
        }
        val baseUrl = baseUrlOverride?.trim()?.trimEnd('/')?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: provider.defaultBaseUrl

        try {
            when (provider) {
                AiProviderType.GEMINI -> {
                    val req = Request.Builder()
                        .url("$baseUrl/models")
                        .addHeader("x-goog-api-key", cleanKey)
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.code == 401 || resp.code == 403 || (resp.code == 400 && body.contains("API_KEY_INVALID", ignoreCase = true))) {
                            return@withContext ApiValidationResult(
                                valid = false,
                                unauthorized = true,
                                message = "Invalid Gemini API key. Check your key and try again."
                            )
                        }
                        if (!resp.isSuccessful) {
                            return@withContext ApiValidationResult(
                                valid = false,
                                message = "Validation failed (HTTP ${resp.code}): ${extractApiError(body)}"
                            )
                        }
                        val chosenModel = pickBestGeminiModel(body)
                        ApiValidationResult(
                            valid = true,
                            resolvedModelId = chosenModel,
                            message = "Connected to Gemini API ($chosenModel)."
                        )
                    }
                }

                AiProviderType.LLM_KIWI_AUTO, AiProviderType.OPENAI_COMPATIBLE -> {
                    val req = Request.Builder()
                        .url("$baseUrl/models")
                        .addHeader("Authorization", "Bearer $cleanKey")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.code == 401 || resp.code == 403) {
                            return@withContext ApiValidationResult(
                                valid = false,
                                unauthorized = true,
                                message = "Invalid API key (HTTP ${resp.code}). Please verify your key."
                            )
                        }
                        if (!resp.isSuccessful) {
                            return@withContext ApiValidationResult(
                                valid = false,
                                message = "Endpoint returned HTTP ${resp.code}: ${extractApiError(body)}"
                            )
                        }
                        val chosenModel = if (provider == AiProviderType.LLM_KIWI_AUTO) {
                            "auto"
                        } else {
                            pickBestOpenAiModel(body, provider.defaultModel)
                        }
                        ApiValidationResult(
                            valid = true,
                            resolvedModelId = chosenModel,
                            message = "Connected to ${provider.displayName} ($chosenModel)."
                        )
                    }
                }
            }
        } catch (e: Exception) {
            ApiValidationResult(
                valid = false,
                message = e.localizedMessage ?: "Network error while verifying API key."
            )
        }
    }

    private suspend fun executeJsonPrompt(
        systemPrompt: String,
        userPrompt: String,
        jsonInstruction: String
    ): String = withContext(Dispatchers.IO) {
        val cfg = vault.readAiConfig()
            ?: throw InvalidApiKeyException("No API key connected. Please configure your API key.")
        val apiKey = vault.readAiApiKey()
            ?: throw InvalidApiKeyException("Saved API key could not be decrypted. Please reconnect.")

        val combinedPrompt = "$userPrompt\n\nRespond strictly with valid raw JSON matching this shape (no markdown fences):\n$jsonInstruction"

        when (cfg.provider) {
            AiProviderType.GEMINI -> {
                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                    })
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", combinedPrompt)))
                    }))
                    put("generationConfig", JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("temperature", 0.4)
                    })
                }.toString().toRequestBody(jsonMediaType)

                val url = "${cfg.baseUrl}/models/${cfg.modelId}:generateContent"
                val req = Request.Builder()
                    .url(url)
                    .addHeader("x-goog-api-key", apiKey)
                    .post(payload)
                    .build()

                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403 || (resp.code == 400 && body.contains("API_KEY_INVALID", ignoreCase = true))) {
                        vault.markAiKeyInvalid()
                        throw InvalidApiKeyException("Saved API key was rejected by Gemini (HTTP ${resp.code}).")
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Gemini HTTP ${resp.code}: ${extractApiError(body)}")
                    }
                    val root = JSONObject(body)
                    val text = root.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        .orEmpty()
                    stripJsonFences(text)
                }
            }

            AiProviderType.LLM_KIWI_AUTO, AiProviderType.OPENAI_COMPATIBLE -> {
                val payload = JSONObject().apply {
                    put("model", cfg.modelId)
                    put("temperature", 0.4)
                    put("response_format", JSONObject().put("type", "json_object"))
                    put("messages", JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                        put(JSONObject().put("role", "user").put("content", combinedPrompt))
                    })
                }.toString().toRequestBody(jsonMediaType)

                val req = Request.Builder()
                    .url("${cfg.baseUrl}/chat/completions")
                    .addHeader("Authorization", "Bearer $apiKey")
                    .post(payload)
                    .build()

                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403) {
                        vault.markAiKeyInvalid()
                        throw InvalidApiKeyException("Saved API key was rejected (${resp.code}).")
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("${cfg.provider.displayName} HTTP ${resp.code}: ${extractApiError(body)}")
                    }
                    val text = JSONObject(body)
                        .optJSONArray("choices")
                        ?.optJSONObject(0)
                        ?.optJSONObject("message")
                        ?.optString("content")
                        .orEmpty()
                    stripJsonFences(text)
                }
            }
        }
    }

    suspend fun runAgentCommand(
        agentId: AgentId,
        language: VoiceLanguage,
        spokenCommand: String,
        contextSummary: String
    ): AgentCommandResult {
        val systemPrompt = AgentPermissionRegistry.systemPromptFor(agentId, language)
        val prompt = """
            Owner spoken command: "$spokenCommand"
            Current verified system state:
            $contextSummary

            Fulfill ONLY ${agentId.displayName}'s authorized permissions.
            If asked to act outside your domain, refuse politely in spokenReply and set createDeliverable=false.
            Never invent analytics numbers or claim an external upload succeeded.
        """.trimIndent()

        val schemaHint = """
            {"spokenReply":"1-3 sentences, no markdown","taskTitle":"concise title","createDeliverable":true|false,"deliverableTitle":"string","deliverableBody":"string","deliverableTags":"comma separated","platform":"FACEBOOK"|"YOUTUBE","handoffToEditor":true|false,"requestOwnerReport":true|false}
        """.trimIndent()

        val raw = executeJsonPrompt(systemPrompt, prompt, schemaHint)
        if (raw.isBlank()) throw IllegalStateException("AI provider returned an empty response.")
        val json = JSONObject(raw)
        val targetPlatform = when (agentId) {
            AgentId.FACEBOOK -> PlatformType.FACEBOOK
            AgentId.YOUTUBE -> PlatformType.YOUTUBE
            else -> PlatformType.safeParse(json.optString("platform", "FACEBOOK"))
        }
        return AgentCommandResult(
            spokenReply = json.optString("spokenReply", "Task processed.").trim(),
            taskTitle = json.optString("taskTitle", "Voice Task").trim(),
            createDeliverable = json.optBoolean("createDeliverable", false) && agentId != AgentId.CHIEF,
            deliverableTitle = json.optString("deliverableTitle", "").trim(),
            deliverableBody = json.optString("deliverableBody", "").trim(),
            deliverableTags = json.optString("deliverableTags", "").trim(),
            platform = targetPlatform,
            handoffToEditor = json.optBoolean("handoffToEditor", false),
            requestOwnerReport = json.optBoolean("requestOwnerReport", false)
        )
    }

    suspend fun runChiefInspection(
        deliverable: Deliverable,
        duplicateDetected: Boolean,
        mediaFileExists: Boolean,
        language: VoiceLanguage
    ): InspectionVerdict {
        AgentPermissionRegistry.requirePermission(AgentId.CHIEF, AgentTool.CHIEF_INSPECT_DELIVERABLE)
        val systemPrompt = AgentPermissionRegistry.systemPromptFor(AgentId.CHIEF, language)
        val prompt = """
            Inspect this content deliverable against all 12 quality gates:
            1. Content quality  2. Grammar/spelling  3. Factual accuracy  4. Copyright/licensing risk
            5. Platform community guidelines  6. Video/audio quality  7. Thumbnail quality
            8. Title & description quality  9. Correct platform format  10. Missing/corrupted files
            11. Duplicate content  12. Publishing schedule readiness

            Deliverable details:
            - Platform: ${deliverable.platform}
            - Source Agent: ${deliverable.sourceAgent}
            - Title: ${deliverable.title}
            - Body: ${deliverable.body}
            - Tags: ${deliverable.tags.orEmpty()}
            - Media attached path: ${deliverable.mediaFilePath.orEmpty()}
            - Media validated flag: ${deliverable.mediaValidated}
            - Physical media file exists on disk: $mediaFileExists
            - Duplicate content hash detected: $duplicateDetected
            - Prior revision count: ${deliverable.revisionCount}

            Rules:
            - If duplicateDetected is true, set qualityState to REJECTED.
            - If mediaFilePath is non-empty and mediaFileExists is false, set NEEDS_REVISION.
            - Only return APPROVED if genuinely ready for owner approval & publishing.
        """.trimIndent()

        val schemaHint = """
            {"qualityState":"APPROVED"|"NEEDS_REVISION"|"REJECTED","score":0-100,"notes":"summary","revisionInstructions":"instructions or empty","spokenVerdict":"1-2 sentences"}
        """.trimIndent()

        val raw = executeJsonPrompt(systemPrompt, prompt, schemaHint)
        if (raw.isBlank()) throw IllegalStateException("Chief Supervisor returned an empty inspection.")
        val json = JSONObject(raw)
        val state = when (json.optString("qualityState", "NEEDS_REVISION").uppercase()) {
            "APPROVED" -> if (duplicateDetected) QualityState.REJECTED else QualityState.APPROVED
            "REJECTED" -> QualityState.REJECTED
            else -> QualityState.NEEDS_REVISION
        }
        return InspectionVerdict(
            qualityState = state,
            score = json.optInt("score", 60).coerceIn(0, 100),
            notes = json.optString("notes", "Inspection completed.").trim(),
            revisionInstructions = json.optString("revisionInstructions", "").trim(),
            spokenVerdict = json.optString("spokenVerdict", "Inspection complete.").trim()
        )
    }

    suspend fun discoverContentOpportunities(
        platform: PlatformType,
        nicheHint: String,
        language: VoiceLanguage
    ): List<TrendDraft> {
        val agent = if (platform == PlatformType.YOUTUBE) AgentId.YOUTUBE else AgentId.FACEBOOK
        val systemPrompt = AgentPermissionRegistry.systemPromptFor(agent, language)
        val prompt = """
            Generate 4 practical content topic opportunities for ${platform.displayName}.
            Focus niche: ${nicheHint.ifBlank { "general audience growth, technology, productivity, and creator economy" }}
            Do NOT fabricate view counts, search volumes, or ranking numbers.
        """.trimIndent()

        val schemaHint = """
            {"topics":[{"topic":"string","rationale":"string","contentAngle":"string","competitionNote":"qualitative"}]}
        """.trimIndent()

        val raw = executeJsonPrompt(systemPrompt, prompt, schemaHint)
        if (raw.isBlank()) throw IllegalStateException("Model returned empty topic suggestions.")
        val arr = JSONObject(raw).optJSONArray("topics") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val topic = obj.optString("topic").trim()
                if (topic.isNotEmpty()) {
                    add(
                        TrendDraft(
                            topic = topic,
                            sourceType = "AI_SUGGESTION",
                            rationale = obj.optString("rationale", "").trim(),
                            contentAngle = obj.optString("contentAngle", "").trim(),
                            competitionNote = obj.optString("competitionNote", "Qualitative estimate").trim()
                        )
                    )
                }
            }
        }
    }

    suspend fun composeSpokenReport(
        language: VoiceLanguage,
        verifiedSnapshot: String
    ): String {
        AgentPermissionRegistry.requirePermission(AgentId.CHIEF, AgentTool.CHIEF_SPOKEN_REPORT)
        val systemPrompt = AgentPermissionRegistry.systemPromptFor(AgentId.CHIEF, language)
        val prompt = """
            Deliver a concise spoken executive briefing using ONLY these verified facts.
            Do NOT invent views, reach, impressions, watch time, or subscriber numbers.

            Verified snapshot:
            $verifiedSnapshot
        """.trimIndent()

        val raw = executeJsonPrompt(systemPrompt, prompt, """{"spokenReport":"2-4 crisp sentences"}""")
        if (raw.isBlank()) throw IllegalStateException("Chief Supervisor returned an empty report.")
        return JSONObject(raw).optString("spokenReport", "Executive briefing ready.").trim()
    }

    private fun pickBestGeminiModel(modelsJson: String): String {
        val available = mutableListOf<String>()
        val arr = runCatching { JSONObject(modelsJson).optJSONArray("models") }.getOrNull()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                val name = m.optString("name").removePrefix("models/")
                val methods = m.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                if (name.startsWith("gemini-") && methods.contains("generateContent")) {
                    available.add(name)
                }
            }
        }
        val preferred = listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash")
        return preferred.firstOrNull { it in available }
            ?: available.firstOrNull { "flash" in it }
            ?: available.firstOrNull()
            ?: AiProviderType.GEMINI.defaultModel
    }

    private fun pickBestOpenAiModel(modelsJson: String, fallback: String): String {
        val arr = runCatching { JSONObject(modelsJson).optJSONArray("data") }.getOrNull() ?: return fallback
        val ids = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank) }
        return ids.firstOrNull { it.contains("auto", ignoreCase = true) }
            ?: ids.firstOrNull { it.contains("gpt-4o-mini", ignoreCase = true) }
            ?: ids.firstOrNull()
            ?: fallback
    }

    private fun stripJsonFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        return trimmed
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    private fun extractApiError(raw: String): String = runCatching {
        val obj = JSONObject(raw)
        obj.optJSONObject("error")?.optString("message").orEmpty()
            .ifBlank { obj.optString("message").orEmpty() }
    }.getOrDefault("").ifBlank { raw.take(140).ifBlank { "Request rejected." } }
}
