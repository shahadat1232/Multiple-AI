package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE_ALIAS = "fourmind_oauth_vault_key"
private const val PREFS_NAME = "fourmind_secure_vault"

enum class AiProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val requiresBaseUrl: Boolean
) {
    GEMINI(
        displayName = "Gemini API",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash",
        requiresBaseUrl = false
    ),
    LLM_KIWI_AUTO(
        displayName = "LLM.kiwi Auto",
        defaultBaseUrl = "https://llm.kiwi/v1",
        defaultModel = "auto",
        requiresBaseUrl = true
    ),
    OPENAI_COMPATIBLE(
        displayName = "OpenAI / Custom",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        requiresBaseUrl = true
    );

    companion object {
        fun safeParse(raw: String?): AiProviderType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GEMINI
    }
}

data class SavedAiConfig(
    val provider: AiProviderType,
    val baseUrl: String,
    val modelId: String,
    val verified: Boolean
)

/**
 * Hardware/Keystore-backed AES-GCM encrypted vault for owner OAuth tokens and AI provider API keys.
 * Raw keys/tokens are encrypted at rest and are NEVER written to plain storage, logs, or UI.
 */
class SecureTokenVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(plainText.trim().toByteArray(Charsets.UTF_8))
        val combined = cipher.iv + encrypted
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String?): String? {
        if (encoded.isNullOrBlank()) return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= 12) return null
            val iv = combined.copyOfRange(0, 12)
            val data = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    // --- Social Platform OAuth Tokens ---
    fun storeToken(platform: PlatformType, rawToken: String) {
        prefs.edit().putString("tok_${platform.name}", encrypt(rawToken)).commit()
    }

    fun readToken(platform: PlatformType): String? =
        decrypt(prefs.getString("tok_${platform.name}", null))

    fun clearToken(platform: PlatformType) {
        prefs.edit().remove("tok_${platform.name}").commit()
    }

    fun hasToken(platform: PlatformType): Boolean = !readToken(platform).isNullOrBlank()

    // --- AI Provider API Key (never exposed in UI or logs) ---
    fun storeAiConnection(
        provider: AiProviderType,
        apiKey: String,
        baseUrl: String,
        modelId: String,
        verified: Boolean
    ) {
        prefs.edit()
            .putString("ai_api_key_enc", encrypt(apiKey))
            .putString("ai_provider_type", provider.name)
            .putString("ai_base_url", baseUrl.trim().trimEnd('/'))
            .putString("ai_model_id", modelId.trim())
            .putBoolean("ai_verified", verified)
            .commit()
    }

    fun readAiApiKey(): String? = decrypt(prefs.getString("ai_api_key_enc", null))

    fun hasAiApiKey(): Boolean = !readAiApiKey().isNullOrBlank()

    fun readAiConfig(): SavedAiConfig? {
        if (!hasAiApiKey()) return null
        val provider = AiProviderType.safeParse(prefs.getString("ai_provider_type", null))
        val baseUrl = prefs.getString("ai_base_url", null).orEmpty().ifBlank { provider.defaultBaseUrl }
        val modelId = prefs.getString("ai_model_id", null).orEmpty().ifBlank { provider.defaultModel }
        val verified = prefs.getBoolean("ai_verified", false)
        return SavedAiConfig(provider = provider, baseUrl = baseUrl, modelId = modelId, verified = verified)
    }

    fun markAiKeyInvalid() {
        prefs.edit().putBoolean("ai_verified", false).commit()
    }

    fun clearAiConnection() {
        prefs.edit()
            .remove("ai_api_key_enc")
            .remove("ai_provider_type")
            .remove("ai_base_url")
            .remove("ai_model_id")
            .remove("ai_verified")
            .commit()
    }
}

data class AccountVerificationResult(
    val status: ConnectionStatus,
    val accountName: String,
    val targetId: String,
    val message: String
)

data class PublishResult(
    val success: Boolean,
    val externalPostId: String? = null,
    val error: String? = null
)

/**
 * Official Meta Graph API & YouTube Data API v3 verification and publishing client.
 * Never fabricates responses or claims publishing succeeded without external API confirmation.
 */
class PlatformApiClient(private val vault: SecureTokenVault) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun verifyConnection(platform: PlatformType, tokenOverride: String? = null): AccountVerificationResult =
        withContext(Dispatchers.IO) {
            val token = tokenOverride?.trim()?.takeIf { it.isNotEmpty() } ?: vault.readToken(platform)
            if (token.isNullOrBlank()) {
                return@withContext AccountVerificationResult(
                    status = ConnectionStatus.DISCONNECTED,
                    accountName = "",
                    targetId = "",
                    message = "No OAuth access token configured for ${platform.displayName}."
                )
            }

            try {
                when (platform) {
                    PlatformType.FACEBOOK -> {
                        val req = Request.Builder()
                            .url("https://graph.facebook.com/v21.0/me?fields=id,name")
                            .addHeader("Authorization", "Bearer $token")
                            .get()
                            .build()
                        client.newCall(req).execute().use { resp ->
                            val body = resp.body?.string().orEmpty()
                            if (!resp.isSuccessful) {
                                val status = if (resp.code == 401) ConnectionStatus.EXPIRED else ConnectionStatus.ERROR
                                return@withContext AccountVerificationResult(
                                    status = status,
                                    accountName = "",
                                    targetId = "",
                                    message = "Meta API HTTP ${resp.code}: ${extractErrorMessage(body)}"
                                )
                            }
                            val json = JSONObject(body)
                            val id = json.optString("id")
                            val name = json.optString("name")
                            if (id.isBlank()) {
                                return@withContext AccountVerificationResult(
                                    status = ConnectionStatus.ERROR,
                                    accountName = "",
                                    targetId = "",
                                    message = "Meta API response did not include an account ID."
                                )
                            }
                            if (tokenOverride != null) vault.storeToken(platform, token)
                            AccountVerificationResult(
                                status = ConnectionStatus.CONNECTED,
                                accountName = name.ifBlank { "Facebook Account" },
                                targetId = id,
                                message = "Verified with Meta Graph API."
                            )
                        }
                    }

                    PlatformType.YOUTUBE -> {
                        val req = Request.Builder()
                            .url("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true")
                            .addHeader("Authorization", "Bearer $token")
                            .get()
                            .build()
                        client.newCall(req).execute().use { resp ->
                            val body = resp.body?.string().orEmpty()
                            if (!resp.isSuccessful) {
                                val status = if (resp.code == 401) ConnectionStatus.EXPIRED else ConnectionStatus.ERROR
                                return@withContext AccountVerificationResult(
                                    status = status,
                                    accountName = "",
                                    targetId = "",
                                    message = "YouTube API HTTP ${resp.code}: ${extractErrorMessage(body)}"
                                )
                            }
                            val items = JSONObject(body).optJSONArray("items")
                            val first = if (items != null && items.length() > 0) items.optJSONObject(0) else null
                            val id = first?.optString("id").orEmpty()
                            val title = first?.optJSONObject("snippet")?.optString("title").orEmpty()
                            if (id.isBlank()) {
                                return@withContext AccountVerificationResult(
                                    status = ConnectionStatus.ERROR,
                                    accountName = "",
                                    targetId = "",
                                    message = "No YouTube channel found for this OAuth token."
                                )
                            }
                            if (tokenOverride != null) vault.storeToken(platform, token)
                            AccountVerificationResult(
                                status = ConnectionStatus.CONNECTED,
                                accountName = title.ifBlank { "YouTube Channel" },
                                targetId = id,
                                message = "Verified with YouTube Data API v3."
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                AccountVerificationResult(
                    status = ConnectionStatus.ERROR,
                    accountName = "",
                    targetId = "",
                    message = e.localizedMessage ?: "Network verification failed."
                )
            }
        }

    suspend fun publishFacebookTextPost(pageId: String, message: String): PublishResult =
        withContext(Dispatchers.IO) {
            val token = vault.readToken(PlatformType.FACEBOOK)
                ?: return@withContext PublishResult(false, error = "Facebook OAuth token not connected.")
            if (pageId.isBlank()) {
                return@withContext PublishResult(false, error = "Target Facebook Page ID is missing.")
            }
            try {
                val payload = JSONObject().put("message", message).toString()
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val req = Request.Builder()
                    .url("https://graph.facebook.com/v21.0/$pageId/feed")
                    .addHeader("Authorization", "Bearer $token")
                    .post(payload)
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext PublishResult(false, error = "Meta API HTTP ${resp.code}: ${extractErrorMessage(body)}")
                    }
                    val postId = JSONObject(body).optString("id")
                    if (postId.isBlank()) {
                        PublishResult(false, error = "Meta API did not confirm a published post ID.")
                    } else {
                        PublishResult(true, externalPostId = postId)
                    }
                }
            } catch (e: Exception) {
                PublishResult(false, error = e.localizedMessage ?: "Publish network failure.")
            }
        }

    fun disconnect(platform: PlatformType) {
        vault.clearToken(platform)
    }

    private fun extractErrorMessage(raw: String): String = runCatching {
        JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
    }.getOrDefault("").ifBlank { raw.take(140).ifBlank { "Request rejected." } }
}
