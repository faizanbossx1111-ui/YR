package com.vg.aistudio.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed class ModelDiscoveryResult {
    data class Success(val models: List<DiscoveredModel>) : ModelDiscoveryResult()
    data class Failure(val state: ProviderValidationState, val message: String) : ModelDiscoveryResult()
}

class ModelDiscoveryService {

    suspend fun fetchModels(
        provider: AiProviderType,
        apiKey: String
    ): ModelDiscoveryResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext ModelDiscoveryResult.Failure(
                ProviderValidationState.MISSING_KEY,
                "${provider.displayName} API key is missing."
            )
        }
        try {
            when (provider) {
                AiProviderType.GEMINI -> fetchGeminiModels(apiKey)
                AiProviderType.CLAUDE -> fetchClaudeModels(apiKey)
                AiProviderType.DEEPSEEK -> fetchDeepSeekModels(apiKey)
            }
        } catch (e: IOException) {
            ModelDiscoveryResult.Failure(
                ProviderValidationState.NETWORK_ERROR,
                "Network error while contacting ${provider.displayName}: ${e.localizedMessage ?: "Unknown"}"
            )
        } catch (e: Exception) {
            ModelDiscoveryResult.Failure(
                ProviderValidationState.INVALID,
                "Failed to parse ${provider.displayName} models: ${e.localizedMessage ?: "Unknown"}"
            )
        }
    }

    private fun fetchGeminiModels(apiKey: String): ModelDiscoveryResult {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey")
        val (code, body) = executeGet(url)
        if (code != 200) return mapHttpFailure(AiProviderType.GEMINI, code, body)

        val root = JSONObject(body)
        val array = root.optJSONArray("models") ?: return ModelDiscoveryResult.Success(emptyList())
        val models = mutableListOf<DiscoveredModel>()

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val methods = obj.optJSONArray("supportedGenerationMethods")
            val supportsGenerate = (0 until (methods?.length() ?: 0))
                .any { methods?.optString(it) == "generateContent" }
            if (!supportsGenerate) continue

            val rawName = obj.optString("name", "")
            val id = rawName.removePrefix("models/").trim()
            if (id.isBlank()) continue

            val display = obj.optString("displayName", id).ifBlank { id }
            models.add(
                DiscoveredModel(
                    id = id,
                    displayName = display,
                    provider = AiProviderType.GEMINI,
                    supportsVision = true,
                    supportsReasoning = id.contains("pro", ignoreCase = true) ||
                        id.contains("thinking", ignoreCase = true)
                )
            )
        }
        return ModelDiscoveryResult.Success(models)
    }

    private fun fetchClaudeModels(apiKey: String): ModelDiscoveryResult {
        val url = URL("https://api.anthropic.com/v1/models")
        val (code, body) = executeGet(
            url,
            headers = mapOf(
                "x-api-key" to apiKey,
                "anthropic-version" to "2023-06-01"
            )
        )
        if (code != 200) return mapHttpFailure(AiProviderType.CLAUDE, code, body)

        val root = JSONObject(body)
        val array = root.optJSONArray("data") ?: return ModelDiscoveryResult.Success(emptyList())
        val models = mutableListOf<DiscoveredModel>()

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            if (id.isBlank()) continue
            val display = obj.optString("display_name", id).ifBlank { id }
            models.add(
                DiscoveredModel(
                    id = id,
                    displayName = display,
                    provider = AiProviderType.CLAUDE,
                    supportsVision = true,
                    supportsReasoning = id.contains("opus", ignoreCase = true) ||
                        id.contains("sonnet", ignoreCase = true)
                )
            )
        }
        return ModelDiscoveryResult.Success(models)
    }

    private fun fetchDeepSeekModels(apiKey: String): ModelDiscoveryResult {
        val url = URL("https://api.deepseek.com/models")
        val (code, body) = executeGet(
            url,
            headers = mapOf("Authorization" to "Bearer $apiKey")
        )
        if (code != 200) return mapHttpFailure(AiProviderType.DEEPSEEK, code, body)

        val root = JSONObject(body)
        val array = root.optJSONArray("data") ?: return ModelDiscoveryResult.Success(emptyList())
        val models = mutableListOf<DiscoveredModel>()

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            if (id.isBlank()) continue
            models.add(
                DiscoveredModel(
                    id = id,
                    displayName = id,
                    provider = AiProviderType.DEEPSEEK,
                    supportsVision = false,
                    supportsReasoning = id.contains("reasoner", ignoreCase = true)
                )
            )
        }
        return ModelDiscoveryResult.Success(models)
    }

    private fun executeGet(
        url: URL,
        headers: Map<String, String> = emptyMap()
    ): Pair<Int, String> {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to body
        } finally {
            conn.disconnect()
        }
    }

    private fun mapHttpFailure(
        provider: AiProviderType,
        code: Int,
        body: String
    ): ModelDiscoveryResult.Failure = when (code) {
        401, 403 -> ModelDiscoveryResult.Failure(
            ProviderValidationState.INVALID,
            "${provider.displayName} API key is invalid or unauthorized (HTTP $code)."
        )
        429 -> ModelDiscoveryResult.Failure(
            ProviderValidationState.RATE_LIMITED,
            "${provider.displayName} rate limit or quota reached (HTTP 429)."
        )
        else -> ModelDiscoveryResult.Failure(
            ProviderValidationState.NETWORK_ERROR,
            "${provider.displayName} returned HTTP $code: ${body.take(120)}"
        )
    }
}
