package com.vg.aistudio.ai

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.vg.aistudio.data.AttachmentItem
import com.vg.aistudio.data.SecureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

sealed class AiCallResult<out T> {
    data class Success<T>(val data: T) : AiCallResult<T>()
    data class Failure(
        val message: String,
        val statusCode: Int? = null,
        val networkError: Boolean = false
    ) : AiCallResult<Nothing>()
}

data class AiTextResponse(
    val text: String,
    val model: String,
    val inputTokens: Int? = null,
    val outputTokens: Int? = null
)

data class GeminiModel(
    val id: String,
    val displayName: String,
    val description: String?,
    val supportsThinking: Boolean
)

internal data class AiAttachmentData(
    val displayName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val text: String? = null
)

/** Gemini generateContent client. All network and attachment I/O runs on Dispatchers.IO. */
class GeminiClient(
    context: Context,
    private val secureStore: SecureStore = SecureStore(context)
) {
    private val appContext = context.applicationContext

    suspend fun fetchAvailableModels(apiKey: String): AiCallResult<List<GeminiModel>> {
        val key = apiKey.trim()
        if (key.isEmpty()) return AiCallResult.Failure("A Gemini API key is required.")
        return try {
            when (val result = fetchModelsInternal(key)) {
                is AiCallResult.Success -> {
                    val best = result.data.sortedWith(modelComparator).firstOrNull()
                    if (best != null) secureStore.saveActiveGeminiModel(best.id)
                    result
                }
                is AiCallResult.Failure -> result
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            AiCallResult.Failure("Gemini model discovery failed because of a local storage or parsing error.")
        }
    }

    suspend fun generate(
        apiKey: String,
        prompt: String,
        model: String? = null,
        thinkingLevel: String = "medium",
        attachments: List<AttachmentItem> = emptyList()
    ): AiCallResult<AiTextResponse> {
        val key = apiKey.trim()
        if (key.isEmpty()) return AiCallResult.Failure("A Gemini API key is not configured.")
        if (prompt.isBlank() && attachments.isEmpty()) {
            return AiCallResult.Failure("Enter a prompt or attach a supported file.")
        }
        val selectedModel = (model?.trim()?.takeIf(String::isNotEmpty)
            ?: runCatching { secureStore.getActiveGeminiModel() }.getOrDefault(DEFAULT_MODEL))
            .removePrefix("models/")
        if (!MODEL_ID_PATTERN.matches(selectedModel)) {
            return AiCallResult.Failure("The selected Gemini model name is invalid.")
        }
        val level = thinkingLevel.lowercase(Locale.ROOT).takeIf { it in THINKING_LEVELS } ?: "medium"

        val first = generateOnce(key, selectedModel, prompt, level, attachments)
        if (first !is AiCallResult.Failure || (first.statusCode != 400 && first.statusCode != 404)) return first

        val refreshed = fetchModelsInternal(key)
        if (refreshed !is AiCallResult.Success) return first
        val fallback = refreshed.data.sortedWith(modelComparator)
            .firstOrNull { it.id != selectedModel && isCompatible(it, attachments) }
            ?: return first
        runCatching { secureStore.saveActiveGeminiModel(fallback.id) }
        return generateOnce(key, fallback.id, prompt, level, attachments)
    }

    private suspend fun generateOnce(
        apiKey: String,
        model: String,
        prompt: String,
        thinkingLevel: String,
        attachments: List<AttachmentItem>
    ): AiCallResult<AiTextResponse> {
        return try {
            val readResult = readAttachments(attachments)
            if (readResult is AiCallResult.Failure) return readResult
            val files = (readResult as AiCallResult.Success).data
            val parts = JSONArray()
            val text = buildString {
                if (prompt.isNotBlank()) append(prompt)
                for (file in files.filter { it.text != null }) {
                    if (isNotEmpty()) append("\n\n")
                    append("Attachment: ").append(file.displayName).append('\n')
                    append("```\n").append(file.text).append("\n```")
                }
            }
            if (text.isNotBlank()) parts.put(JSONObject().put("text", text))
            for (file in files.filter { it.text == null }) {
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", file.mimeType)
                            .put("data", Base64.encodeToString(file.bytes, Base64.NO_WRAP))
                    )
                )
            }
            val content = JSONObject().put("role", "user").put("parts", parts)
            val body = JSONObject().put("contents", JSONArray().put(content))
            val thinkingSupported = model.contains("2.5") || model.startsWith("gemini-3") || model.startsWith("gemini-4")
            val thinkingConfig = thinkingConfig(model, thinkingLevel, thinkingSupported)
            if (thinkingConfig != null) body.put("generationConfig", JSONObject().put("thinkingConfig", thinkingConfig))

            val response = request(
                method = "POST",
                url = "$GENERATE_BASE/$model:generateContent",
                apiKey = apiKey,
                body = body
            )
            if (response.statusCode !in 200..299) return failureFor(response, apiKey)
            val json = JSONObject(response.body)
            val candidates = json.optJSONArray("candidates")
                ?: return AiCallResult.Failure("Gemini returned a response without candidates.")
            val candidate = candidates.optJSONObject(0)
                ?: return AiCallResult.Failure("Gemini did not return a usable response.")
            val responseParts = candidate.optJSONObject("content")?.optJSONArray("parts")
                ?: return AiCallResult.Failure("Gemini returned a response without text content.")
            val answer = buildString {
                for (index in 0 until responseParts.length()) {
                    val part = responseParts.optJSONObject(index) ?: continue
                    part.optString("text").takeIf { it.isNotBlank() }?.let {
                        if (isNotEmpty()) append('\n')
                        append(it)
                    }
                }
            }.trim()
            if (answer.isEmpty()) {
                val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason")
                return AiCallResult.Failure(
                    if (!blockReason.isNullOrBlank()) "Gemini blocked this request ($blockReason)." else "Gemini returned an empty answer."
                )
            }
            val usage = json.optJSONObject("usageMetadata")
            AiCallResult.Success(
                AiTextResponse(
                    text = answer,
                    model = model,
                    inputTokens = usage?.optInt("promptTokenCount")?.takeIf { it > 0 },
                    outputTokens = usage?.optInt("candidatesTokenCount")?.takeIf { it > 0 }
                )
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: IOException) {
            AiCallResult.Failure("Network error while contacting Gemini: ${safeMessage(exception)}", networkError = true)
        } catch (_: JSONException) {
            AiCallResult.Failure("Gemini returned malformed or incomplete JSON.")
        } catch (exception: Exception) {
            AiCallResult.Failure("Gemini request failed: ${safeMessage(exception)}")
        }
    }

    private suspend fun fetchModelsInternal(apiKey: String): AiCallResult<List<GeminiModel>> {
        return try {
            val models = ArrayList<GeminiModel>()
            var pageToken: String? = null
            var pageCount = 0
            do {
                val query = pageToken?.let { "?pageToken=${URLEncoder.encode(it, Charsets.UTF_8.name())}" }.orEmpty()
                val response = request("GET", "$MODELS_URL$query", apiKey, null)
                if (response.statusCode !in 200..299) return failureFor(response, apiKey)
                val json = JSONObject(response.body)
                val items = json.optJSONArray("models") ?: JSONArray()
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    val methods = item.optJSONArray("supportedGenerationMethods") ?: JSONArray()
                    var supportsGenerateContent = false
                    for (methodIndex in 0 until methods.length()) {
                        if (methods.optString(methodIndex) == "generateContent") supportsGenerateContent = true
                    }
                    val rawName = item.optString("name")
                    val id = (item.optString("baseModelId").takeIf(String::isNotBlank)
                        ?: rawName.removePrefix("models/")).removePrefix("models/")
                    if (!supportsGenerateContent || id.isBlank() || !MODEL_ID_PATTERN.matches(id) || isExcludedModel(id)) continue
                    val inferredThinking = id.contains("2.5") || id.startsWith("gemini-3") || id.startsWith("gemini-4")
                    models += GeminiModel(
                        id = id,
                        displayName = item.optString("displayName").takeIf(String::isNotBlank) ?: id,
                        description = item.optString("description").takeIf(String::isNotBlank),
                        supportsThinking = item.optBoolean("thinking", inferredThinking) || inferredThinking
                    )
                }
                pageToken = json.optString("nextPageToken").takeIf(String::isNotBlank)
                pageCount++
            } while (pageToken != null && pageCount < MAX_MODEL_PAGES)
            if (models.isEmpty()) AiCallResult.Failure("No Gemini models supporting generateContent were available for this key.")
            else AiCallResult.Success(models.distinctBy { it.id })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: IOException) {
            AiCallResult.Failure("Network error while fetching Gemini models: ${safeMessage(exception)}", networkError = true)
        } catch (_: JSONException) {
            AiCallResult.Failure("Gemini returned malformed model-list JSON.")
        } catch (exception: Exception) {
            AiCallResult.Failure("Gemini model discovery failed: ${safeMessage(exception)}")
        }
    }

    private suspend fun request(
        method: String,
        url: String,
        apiKey: String,
        body: JSONObject?
    ): HttpReply = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = method
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("x-goog-api-key", apiKey)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { String(readLimited(it, MAX_RESPONSE_BYTES), Charsets.UTF_8) }.orEmpty()
            HttpReply(status, text)
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun readAttachments(items: List<AttachmentItem>): AiCallResult<List<AiAttachmentData>> =
        withContext(Dispatchers.IO) {
            try {
                val output = ArrayList<AiAttachmentData>(items.size)
                var totalBytes = 0L
                for (item in items) {
                    val uri = Uri.parse(item.uri)
                    val mime = (item.mimeType.takeIf(String::isNotBlank)
                        ?: appContext.contentResolver.getType(uri).orEmpty()).lowercase(Locale.ROOT)
                    val name = item.displayName.takeIf(String::isNotBlank) ?: "attachment"
                    val stream = appContext.contentResolver.openInputStream(uri)
                        ?: return@withContext AiCallResult.Failure("Could not open attachment: $name")
                    val maxRemaining = (MAX_TOTAL_ATTACHMENT_BYTES - totalBytes).coerceAtLeast(0L)
                    val bytes = stream.use { readLimited(it, minOf(MAX_SINGLE_ATTACHMENT_BYTES, maxRemaining).toInt()) }
                    totalBytes += bytes.size
                    if (totalBytes > MAX_TOTAL_ATTACHMENT_BYTES) {
                        return@withContext AiCallResult.Failure("Attachments exceed Gemini's safe inline request size limit.")
                    }
                    if (mime.startsWith("image/")) {
                        if (mime !in SUPPORTED_IMAGE_MIME_TYPES) {
                            return@withContext AiCallResult.Failure("Gemini image attachments must be PNG, JPEG, WEBP, HEIC, or HEIF.")
                        }
                        output += AiAttachmentData(name, mime, bytes)
                    } else if (isTextAttachment(mime, name)) {
                        output += AiAttachmentData(name, "text/plain", bytes, bytes.toString(Charsets.UTF_8))
                    } else {
                        return@withContext AiCallResult.Failure("Unsupported attachment type for Gemini: $mime")
                    }
                }
                AiCallResult.Success(output)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                AiCallResult.Failure("Could not read an attachment: ${safeMessage(exception)}")
            }
        }

    private fun readLimited(input: java.io.InputStream, limit: Int): ByteArray {
        if (limit <= 0) throw IOException("Attachment size limit was exceeded.")
        val out = ByteArrayOutputStream(minOf(limit, 64 * 1024))
        val buffer = ByteArray(16 * 1024)
        var count = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            count += read
            if (count > limit) throw IOException("Attachment is larger than the supported limit.")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun thinkingConfig(model: String, level: String, enabled: Boolean): JSONObject? {
        if (!enabled) return null
        return when {
            model.startsWith("gemini-3") || model.startsWith("gemini-4") ->
                JSONObject().put("thinkingLevel", level.uppercase(Locale.ROOT))
            model.contains("2.5") -> JSONObject().put(
                "thinkingBudget",
                when (level) { "low" -> 1_024; "high" -> 16_384; else -> 8_192 }
            )
            else -> null
        }
    }

    private fun isCompatible(model: GeminiModel, attachments: List<AttachmentItem>): Boolean =
        attachments.none { it.mimeType.startsWith("image/") } || model.id.isNotBlank()

    private fun isExcludedModel(id: String): Boolean {
        val normalized = id.lowercase(Locale.ROOT)
        return listOf("live", "bidi", "embedding", "embed", "tts", "text-to-speech", "imagen", "image", "veo", "audio")
            .any(normalized::contains)
    }

    private fun isTextAttachment(mimeType: String, name: String): Boolean {
        if (mimeType.startsWith("text/") || mimeType in setOf("application/json", "application/xml", "application/javascript", "application/x-yaml")) return true
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension in TEXT_EXTENSIONS
    }

    private fun failureFor(reply: HttpReply, key: String): AiCallResult.Failure {
        val detail = try {
            JSONObject(reply.body).optJSONObject("error")?.optString("message")
                ?: JSONObject(reply.body).optString("message")
        } catch (_: Exception) { null }
        val safeDetail = detail?.takeIf(String::isNotBlank)?.replace(key, "[redacted]")?.take(500)
        val message = when (reply.statusCode) {
            400 -> "Gemini rejected the request (HTTP 400). ${safeDetail.orEmpty()}".trim()
            401 -> "Gemini did not accept the API key (HTTP 401)."
            403 -> "Gemini access is forbidden for this key or model (HTTP 403)."
            404 -> "The requested Gemini model or endpoint was not found (HTTP 404)."
            429 -> "Gemini rate limit or quota was reached (HTTP 429)."
            in 500..599 -> "Gemini service error (HTTP ${reply.statusCode}). Please retry later."
            else -> "Gemini request failed (HTTP ${reply.statusCode}). ${safeDetail.orEmpty()}".trim()
        }
        return AiCallResult.Failure(message, statusCode = reply.statusCode)
    }

    private fun safeMessage(exception: Exception): String =
        exception.message?.takeIf(String::isNotBlank)?.take(240) ?: "unexpected error"

    private data class HttpReply(val statusCode: Int, val body: String)

    companion object {
        private const val API_ROOT = "https://generativelanguage.googleapis.com/v1beta"
        private const val MODELS_URL = "$API_ROOT/models"
        private const val GENERATE_BASE = "$API_ROOT/models"
        private const val DEFAULT_MODEL = "gemini-2.0-flash"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        private const val MAX_MODEL_PAGES = 10
        private const val MAX_SINGLE_ATTACHMENT_BYTES = 8 * 1024 * 1024L
        private const val MAX_TOTAL_ATTACHMENT_BYTES = 12 * 1024 * 1024L
        private val THINKING_LEVELS = setOf("low", "medium", "high")
        private val MODEL_ID_PATTERN = Regex("[A-Za-z0-9._-]{1,160}")
        private val SUPPORTED_IMAGE_MIME_TYPES = setOf("image/png", "image/jpeg", "image/webp", "image/heic", "image/heif")
        private val TEXT_EXTENSIONS = setOf(
            "txt", "md", "markdown", "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "json", "xml", "html", "css", "yaml", "yml", "toml", "gradle", "sh", "bash", "sql", "csv", "log", "c", "h", "cpp", "hpp", "rs", "go", "rb", "php", "swift", "dart"
        )
        private val modelComparator = compareByDescending<GeminiModel> { modelScore(it.id) }
            .thenBy { it.id }

        private fun modelScore(id: String): Int {
            val normalized = id.lowercase(Locale.ROOT)
            val version = Regex("gemini-(\\d+)(?:\\.(\\d+))?").find(normalized)
            val major = version?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val minor = version?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
            val quality = when {
                "ultra" in normalized -> 1_000
                "pro" in normalized -> 700
                "flash" in normalized -> 200
                else -> 100
            }
            val previewPenalty = if ("preview" in normalized || "experimental" in normalized) 40 else 0
            return major * 100 + minor * 10 + quality - previewPenalty
        }
    }
}
