package com.vg.aistudio.ai

import android.content.Context
import android.net.Uri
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

class DeepSeekClient(
    context: Context,
    private val secureStore: SecureStore = SecureStore(context)
) {
    private val contentResolver = context.applicationContext.contentResolver

    suspend fun validateKey(apiKey: String): AiCallResult<Boolean> {
        val key = apiKey.trim()
        if (key.isEmpty()) return AiCallResult.Failure("Enter a DeepSeek API key.")

        return safely {
            val reply = request("GET", "$BASE_URL/models", key)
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
        if (key.isEmpty()) return AiCallResult.Failure("Enter a DeepSeek API key.")
        if (prompt.isBlank() && attachments.isEmpty()) {
            return AiCallResult.Failure("Enter a prompt or attach a text file.")
        }

        return safely {
            val selectedModel = model?.trim()?.takeIf { it.isNotEmpty() } ?: run {
                if (thinkingLevel.equals("low", ignoreCase = true)) CHAT_MODEL else REASONER_MODEL
            }
            if (selectedModel !in SUPPORTED_MODELS) {
                return@safely AiCallResult.Failure(
                    "Unsupported DeepSeek model. Choose deepseek-chat or deepseek-reasoner."
                )
            }

            val completePrompt = StringBuilder(prompt.trim())
            var totalAttachmentBytes = 0L
            for (attachment in attachments) {
                val declaredMime = attachment.mimeType.trim().lowercase()
                val resolverMime = try {
                    contentResolver.getType(Uri.parse(attachment.uri))?.lowercase()
                } catch (_: Exception) {
                    null
                }
                if (declaredMime.startsWith("image/") || resolverMime?.startsWith("image/") == true) {
                    return@safely AiCallResult.Failure(
                        "DeepSeek does not support image attachments. Remove the image or use a text-only file."
                    )
                }
                val mimeType = declaredMime.takeIf { it.isNotBlank() } ?: resolverMime.orEmpty()
                if (!isTextMime(mimeType)) {
                    return@safely AiCallResult.Failure(
                        "Unsupported attachment type: ${mimeType.ifBlank { "unknown" }}. DeepSeek supports text files only."
                    )
                }

                val bytes = readAttachment(attachment)
                totalAttachmentBytes += bytes.size
                if (totalAttachmentBytes > MAX_TOTAL_ATTACHMENT_BYTES) {
                    return@safely AiCallResult.Failure("Attachments exceed the 4 MB total size limit.")
                }
                completePrompt.append("\n\n[Attached file: ")
                    .append(attachment.displayName.take(MAX_DISPLAY_NAME_LENGTH))
                    .append("]\n")
                    .append(String(bytes, StandardCharsets.UTF_8))
            }

            val payload = JSONObject()
                .put("model", selectedModel)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", completePrompt.toString())))
                .put("stream", false)
            if (selectedModel == REASONER_MODEL) {
                val effort = when (thinkingLevel.lowercase()) {
                    "low" -> "low"
                    "high" -> "max"
                    else -> "high"
                }
                payload.put("reasoning_effort", effort)
            }

            val reply = request(
                method = "POST",
                url = "$BASE_URL/chat/completions",
                apiKey = key,
                body = payload.toString()
            )
            if (reply.statusCode !in 200..299) return@safely httpFailure(reply, key)

            val json = parseJson(reply.body) ?: return@safely malformedResponse()
            val choices = json.optJSONArray("choices") ?: return@safely malformedResponse()
            val firstChoice = choices.optJSONObject(0) ?: return@safely malformedResponse()
            val message = firstChoice.optJSONObject("message") ?: return@safely malformedResponse()
            val responseText = message.optString("content").trim()
            if (responseText.isEmpty()) {
                return@safely AiCallResult.Failure("DeepSeek returned an empty response.")
            }

            val usage = json.optJSONObject("usage")
            AiCallResult.Success(
                AiTextResponse(
                    text = responseText,
                    model = json.optString("model").takeIf { it.isNotBlank() } ?: selectedModel,
                    inputTokens = usage?.nullableInt("prompt_tokens"),
                    outputTokens = usage?.nullableInt("completion_tokens")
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
        AiCallResult.Failure("The DeepSeek request timed out. Please try again.", networkError = true)
    } catch (_: IOException) {
        AiCallResult.Failure("Could not reach DeepSeek. Check your internet connection and try again.", networkError = true)
    } catch (_: JSONException) {
        malformedResponse()
    } catch (_: Exception) {
        AiCallResult.Failure("The DeepSeek request could not be completed.")
    }

    private fun request(method: String, url: String, apiKey: String, body: String? = null): HttpReply {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $apiKey")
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

    private fun readAttachment(attachment: AttachmentItem): ByteArray {
        try {
            val uri = Uri.parse(attachment.uri)
            val input = contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open the selected attachment")
            return input.use { readLimited(it, MAX_TEXT_BYTES) }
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
            400 -> providerMessage?.let { "DeepSeek rejected the request: $it" } ?: "DeepSeek rejected the request. Check the prompt and model."
            401, 403 -> "DeepSeek authentication failed. Check that the API key is valid and has permission."
            404 -> "The DeepSeek model or endpoint was not found. Check the model name."
            429 -> "DeepSeek rate limit or quota exceeded. Wait and try again."
            in 500..599 -> "DeepSeek is temporarily unavailable. Try again later."
            else -> providerMessage?.let { "DeepSeek request failed: $it" } ?: "DeepSeek request failed with HTTP ${reply.statusCode}."
        }
        return AiCallResult.Failure(message, statusCode = reply.statusCode)
    }

    private fun parseJson(body: String): JSONObject? = try {
        if (body.isBlank()) null else JSONObject(body)
    } catch (_: JSONException) {
        null
    }

    private fun malformedResponse() = AiCallResult.Failure("DeepSeek returned an invalid or incomplete response.")

    private fun JSONObject.nullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key).takeIf { it >= 0 }

    private fun isTextMime(mimeType: String): Boolean =
        mimeType.startsWith("text/") || mimeType in setOf("application/json", "application/xml", "application/yaml")

    private class AttachmentReadException : Exception()

    private data class HttpReply(val statusCode: Int, val body: String)

    companion object {
        private const val BASE_URL = "https://api.deepseek.com"
        private const val CHAT_MODEL = "deepseek-chat"
        private const val REASONER_MODEL = "deepseek-reasoner"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 90_000
        private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
        private const val MAX_TEXT_BYTES = 1024 * 1024
        private const val MAX_TOTAL_ATTACHMENT_BYTES = 4 * 1024 * 1024
        private const val MAX_DISPLAY_NAME_LENGTH = 180
        private const val MAX_ERROR_LENGTH = 500
        private val SUPPORTED_MODELS = setOf(CHAT_MODEL, REASONER_MODEL)
    }
}
