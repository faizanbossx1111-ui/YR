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
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.charset.StandardCharsets

class ClaudeClient(
    context: Context,
    private val secureStore: SecureStore = SecureStore(context)
) {
    private val contentResolver = context.applicationContext.contentResolver

    suspend fun validateKey(apiKey: String): AiCallResult<Boolean> {
        val key = apiKey.trim()
        if (key.isEmpty()) return AiCallResult.Failure("Enter an Anthropic API key.")

        return safely {
            val reply = request(
                method = "GET",
                url = "$BASE_URL/models?limit=1",
                apiKey = key
            )
            if (reply.statusCode !in 200..299) return@safely httpFailure(reply, key)
            val json = parseJson(reply.body) ?: return@safely malformedResponse()
            val models = json.optJSONArray("data")
            if (models == null || models.length() == 0) {
                return@safely malformedResponse()
            }
            AiCallResult.Success(true)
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
        if (key.isEmpty()) return AiCallResult.Failure("Enter an Anthropic API key.")
        if (prompt.isBlank() && attachments.isEmpty()) {
            return AiCallResult.Failure("Enter a prompt or attach a file.")
        }

        return safely {
            val textContent = StringBuilder(prompt.trim())
            val imageParts = mutableListOf<JSONObject>()
            var attachmentBytes = 0L

            for (attachment in attachments) {
                val declaredMime = attachment.mimeType.trim().lowercase()
                val resolverMime = try {
                    contentResolver.getType(Uri.parse(attachment.uri))?.lowercase()
                } catch (_: Exception) {
                    null
                }
                val mimeType = when {
                    declaredMime.startsWith("image/") -> declaredMime
                    resolverMime?.startsWith("image/") == true -> resolverMime
                    else -> resolverMime?.takeIf { it.isNotBlank() } ?: declaredMime
                }
                if (mimeType.startsWith("image/")) {
                    if (mimeType !in SUPPORTED_IMAGE_TYPES) {
                        return@safely AiCallResult.Failure("Unsupported image type: $mimeType.")
                    }
                    val bytes = readAttachment(attachment, MAX_IMAGE_BYTES)
                    attachmentBytes += bytes.size
                    if (attachmentBytes > MAX_TOTAL_ATTACHMENT_BYTES) {
                        return@safely AiCallResult.Failure("Attachments exceed the 16 MB total size limit.")
                    }
                    imageParts += JSONObject()
                        .put("type", "image")
                        .put(
                            "source",
                            JSONObject()
                                .put("type", "base64")
                                .put("media_type", mimeType)
                                .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
                        )
                } else if (isTextMime(mimeType)) {
                    val bytes = readAttachment(attachment, MAX_TEXT_BYTES)
                    attachmentBytes += bytes.size
                    if (attachmentBytes > MAX_TOTAL_ATTACHMENT_BYTES) {
                        return@safely AiCallResult.Failure("Attachments exceed the 16 MB total size limit.")
                    }
                    val text = String(bytes, StandardCharsets.UTF_8)
                    textContent.append("\n\n[Attached file: ")
                        .append(attachment.displayName.take(MAX_DISPLAY_NAME_LENGTH))
                        .append("]\n")
                        .append(text)
                } else {
                    return@safely AiCallResult.Failure(
                        "Unsupported attachment type: ${mimeType.ifBlank { "unknown" }}. Use an image or text file."
                    )
                }
            }

            val requestedModel = model?.trim().takeUnless { it.isNullOrEmpty() || it == LEGACY_DEFAULT_MODEL }
            val selectedModel = requestedModel ?: DEFAULT_MODEL
            if (model?.trim() == LEGACY_DEFAULT_MODEL) {
                runCatching { secureStore.saveActiveClaudeModel(DEFAULT_MODEL) }
            }
            val content = JSONArray()
            if (textContent.isNotBlank()) content.put(JSONObject().put("type", "text").put("text", textContent.toString()))
            imageParts.forEach(content::put)
            if (content.length() == 0) return@safely AiCallResult.Failure("No readable content was found in the attachments.")
            val effort = thinkingLevel.lowercase().takeIf { it in SUPPORTED_EFFORTS } ?: "medium"
            val payload = JSONObject()
                .put("model", selectedModel)
                .put("max_tokens", MAX_OUTPUT_TOKENS)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
                .put("output_config", JSONObject().put("effort", effort))

            val reply = request(
                method = "POST",
                url = "$BASE_URL/messages",
                apiKey = key,
                body = payload.toString()
            )
            if (reply.statusCode !in 200..299) return@safely httpFailure(reply, key)

            val json = parseJson(reply.body) ?: return@safely malformedResponse()
            val contentBlocks = json.optJSONArray("content") ?: return@safely malformedResponse()
            val responseText = buildString {
                for (index in 0 until contentBlocks.length()) {
                    val block = contentBlocks.optJSONObject(index) ?: continue
                    if (block.optString("type") == "text") {
                        val value = block.optString("text")
                        if (value.isNotBlank()) {
                            if (isNotEmpty()) append('\n')
                            append(value)
                        }
                    }
                }
            }.trim()
            if (responseText.isEmpty()) {
                return@safely AiCallResult.Failure("Anthropic returned an empty response.")
            }

            val usage = json.optJSONObject("usage")
            AiCallResult.Success(
                AiTextResponse(
                    text = responseText,
                    model = json.optString("model").takeIf { it.isNotBlank() } ?: payload.getString("model"),
                    inputTokens = usage?.nullableInt("input_tokens"),
                    outputTokens = usage?.nullableInt("output_tokens")
                )
            )
        }
    }

    private suspend fun <T> safely(block: suspend () -> AiCallResult<T>): AiCallResult<T> = try {
        withContext(Dispatchers.IO) { block() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: AttachmentReadException) {
        AiCallResult.Failure("Could not read an attachment. Check that it is still available and within the size limit.")
    } catch (_: SocketTimeoutException) {
        AiCallResult.Failure("The Anthropic request timed out. Please try again.", networkError = true)
    } catch (_: IOException) {
        AiCallResult.Failure("Could not reach Anthropic. Check your internet connection and try again.", networkError = true)
    } catch (_: JSONException) {
        malformedResponse()
    } catch (_: Exception) {
        AiCallResult.Failure("The Anthropic request could not be completed.")
    }

    private fun request(method: String, url: String, apiKey: String, body: String? = null): HttpReply {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("anthropic-version", ANTHROPIC_VERSION)
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { output ->
                    output.write(body.toByteArray(StandardCharsets.UTF_8))
                }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.use { readResponse(it) } ?: ""
            return HttpReply(status, responseBody)
        } finally {
            connection.disconnect()
        }
    }

    private fun readAttachment(attachment: AttachmentItem, maximumBytes: Int): ByteArray {
        try {
            val uri = Uri.parse(attachment.uri)
            val input = contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open the selected attachment")
            return input.use { readLimited(it, maximumBytes) }
        } catch (_: Exception) {
            throw AttachmentReadException()
        }
    }

    private fun readResponse(input: java.io.InputStream): String =
        String(readLimited(input, MAX_RESPONSE_BYTES), StandardCharsets.UTF_8)

    private fun readLimited(input: java.io.InputStream, maximumBytes: Int): ByteArray {
        val output = ByteArrayOutputStream(minOf(maximumBytes, 8 * 1024))
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maximumBytes) throw IOException("Data exceeds the allowed size limit")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun httpFailure(reply: HttpReply, apiKey: String): AiCallResult.Failure {
        val providerMessage = parseJson(reply.body)
            ?.optJSONObject("error")
            ?.optString("message")
            ?.takeIf { it.isNotBlank() }
            ?.replace(apiKey, "[redacted]")
            ?.take(MAX_ERROR_LENGTH)
        val message = when (reply.statusCode) {
            400 -> providerMessage?.let { "Anthropic rejected the request: $it" } ?: "Anthropic rejected the request. Check the prompt, model, and attachments."
            401, 403 -> "Anthropic authentication failed. Check that the API key is valid and has permission."
            404 -> "The requested Anthropic model or endpoint was not found. Check the model name."
            429 -> "Anthropic rate limit or quota exceeded. Wait and try again."
            in 500..599 -> "Anthropic is temporarily unavailable. Try again later."
            else -> providerMessage?.let { "Anthropic request failed: $it" } ?: "Anthropic request failed with HTTP ${reply.statusCode}."
        }
        return AiCallResult.Failure(message, statusCode = reply.statusCode)
    }

    private fun parseJson(body: String): JSONObject? = try {
        if (body.isBlank()) null else JSONObject(body)
    } catch (_: JSONException) {
        null
    }

    private fun malformedResponse() = AiCallResult.Failure("Anthropic returned an invalid or incomplete response.")

    private fun JSONObject.nullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key).takeIf { it >= 0 }

    private fun isTextMime(mimeType: String): Boolean =
        mimeType.startsWith("text/") || mimeType in setOf("application/json", "application/xml", "application/yaml")

    private class AttachmentReadException : Exception()

    private data class HttpReply(val statusCode: Int, val body: String)

    companion object {
        private const val BASE_URL = "https://api.anthropic.com/v1"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private const val DEFAULT_MODEL = "claude-sonnet-5-6"
        private const val LEGACY_DEFAULT_MODEL = "claude-3-5-sonnet-latest"
        private const val MAX_OUTPUT_TOKENS = 4096
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 90_000
        private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
        private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
        private const val MAX_TEXT_BYTES = 1024 * 1024
        private const val MAX_TOTAL_ATTACHMENT_BYTES = 16 * 1024 * 1024
        private const val MAX_DISPLAY_NAME_LENGTH = 180
        private const val MAX_ERROR_LENGTH = 500
        private val SUPPORTED_IMAGE_TYPES = setOf("image/jpeg", "image/png", "image/gif", "image/webp")
        private val SUPPORTED_EFFORTS = setOf("low", "medium", "high")
    }
}
