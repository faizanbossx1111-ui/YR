package com.vg.aistudio.bridge

import android.util.Base64
import com.vg.aistudio.data.SecureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed class GitHubResult<out T> {
    data class Success<T>(val data: T) : GitHubResult<T>()

    data class Failure(
        val message: String,
        val statusCode: Int? = null,
        val documentationUrl: String? = null
    ) : GitHubResult<Nothing>()
}

data class GitHubUser(
    val username: String,
    val avatarUrl: String?
)

data class GitHubRepository(
    val name: String,
    val fullName: String,
    val description: String?,
    val isPrivate: Boolean,
    val htmlUrl: String,
    val defaultBranch: String?,
    val ownerLogin: String?
)

data class GitHubCommit(
    val sha: String,
    val message: String,
    val htmlUrl: String?,
    val contentSha: String?
)

data class GitHubPages(
    val url: String?,
    val status: String?,
    val buildType: String?,
    val sourceBranch: String?,
    val sourcePath: String?
)

data class GitHubWorkflowDispatch(
    val workflowFileName: String,
    val ref: String,
    val accepted: Boolean
)

data class GitHubWorkflowRun(
    val id: Long,
    val name: String?,
    val event: String?,
    val status: String?,
    val conclusion: String?,
    val htmlUrl: String?,
    val createdAt: String?,
    val updatedAt: String?,
    val headBranch: String?,
    val headSha: String?
)

/** Minimal GitHub REST client. Network I/O is performed on Dispatchers.IO. */
class GitHubClient(private val secureStore: SecureStore) {
    suspend fun verifyToken(): GitHubResult<GitHubUser> = safely {
        val response = request("GET", "/user")
        if (!response.isSuccessful) return@safely response.failure()

        val json = JSONObject(response.body)
        val username = json.requiredString("login")
        val user = GitHubUser(username, json.optNullableString("avatar_url"))
        secureStore.saveGithubUsername(username)
        GitHubResult.Success(user)
    }

    suspend fun listRepos(): GitHubResult<List<GitHubRepository>> = safely {
        val repositories = ArrayList<GitHubRepository>()
        var page = 1
        while (page <= MAX_REPOSITORY_PAGES) {
            val response = request("GET", "/user/repos?sort=updated&per_page=100&page=$page")
            if (!response.isSuccessful) return@safely response.failure()

            val json = JSONArray(response.body)
            for (index in 0 until json.length()) {
                repositories += json.getJSONObject(index).toRepository()
            }
            if (json.length() < REPOSITORIES_PER_PAGE) break
            page += 1
        }
        GitHubResult.Success(repositories)
    }

    suspend fun createRepo(
        name: String,
        description: String,
        isPrivate: Boolean
    ): GitHubResult<GitHubRepository> = safely {
        val payload = JSONObject()
            .put("name", name.requireNonBlank())
            .put("description", description)
            .put("private", isPrivate)
        val response = request("POST", "/user/repos", payload)
        if (!response.isSuccessful) return@safely response.failure()
        GitHubResult.Success(JSONObject(response.body).toRepository())
    }

    /**
     * Updates an existing file or creates a new one. Strict, canonical Base64 (with optional
     * conventional padding) is sent as-is; all other input is UTF-8 encoded as text. Consequently,
     * text consisting only of a valid Base64 string is inherently ambiguous and is treated as Base64.
     */
    suspend fun pushFile(
        owner: String,
        repo: String,
        branch: String,
        path: String,
        contentBase64OrText: String,
        commitMessage: String
    ): GitHubResult<GitHubCommit> = safely {
        owner.requireNonBlank()
        repo.requireNonBlank()
        branch.requireNonBlank()
        path.requireNonBlank()
        commitMessage.requireNonBlank()

        val filePath = encodePath(path)
        val repositoryPath = "/repos/${encodePathSegment(owner)}/${encodePathSegment(repo)}"
        val contentsPath = "$repositoryPath/contents/$filePath?ref=${encodeQueryValue(branch)}"
        val existing = request("GET", contentsPath)
        val existingSha = when {
            existing.isSuccessful -> JSONObject(existing.body).requiredString("sha")
            existing.statusCode == HttpURLConnection.HTTP_NOT_FOUND -> null
            else -> return@safely existing.failure()
        }

        val encodedContent = strictBase64OrNull(contentBase64OrText)
            ?: Base64.encodeToString(contentBase64OrText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val payload = JSONObject()
            .put("message", commitMessage)
            .put("content", encodedContent)
            .put("branch", branch)
        if (existingSha != null) payload.put("sha", existingSha)

        val response = request("PUT", "$repositoryPath/contents/$filePath", payload)
        if (!response.isSuccessful) return@safely response.failure()
        val result = JSONObject(response.body)
        val commitJson = result.optJSONObject("commit")
            ?: throw JSONException("GitHub response did not contain a commit")
        val contentJson = result.optJSONObject("content")
        GitHubResult.Success(
            GitHubCommit(
                sha = commitJson.requiredString("sha"),
                message = commitJson.optString("message", commitMessage),
                htmlUrl = commitJson.optNullableString("html_url"),
                contentSha = contentJson?.optNullableString("sha")
            )
        )
    }

    suspend fun enablePages(
        owner: String,
        repo: String,
        branch: String
    ): GitHubResult<GitHubPages> = safely {
        owner.requireNonBlank()
        repo.requireNonBlank()
        branch.requireNonBlank()
        val path = "/repos/${encodePathSegment(owner)}/${encodePathSegment(repo)}/pages"
        val payload = JSONObject().put("source", JSONObject().put("branch", branch).put("path", "/"))
        val existing = request("GET", path)
        val response = when {
            existing.isSuccessful -> request("PUT", path, payload)
            existing.statusCode == HttpURLConnection.HTTP_NOT_FOUND -> request("POST", path, payload)
            else -> return@safely existing.failure()
        }
        if (!response.isSuccessful) return@safely response.failure()
        val json = JSONObject(response.body)
        val source = json.optJSONObject("source")
        GitHubResult.Success(
            GitHubPages(
                url = json.optNullableString("html_url"),
                status = json.optNullableString("status"),
                buildType = json.optNullableString("build_type"),
                sourceBranch = source?.optNullableString("branch"),
                sourcePath = source?.optNullableString("path")
            )
        )
    }

    suspend fun triggerWorkflow(
        owner: String,
        repo: String,
        workflowFileName: String,
        ref: String
    ): GitHubResult<GitHubWorkflowDispatch> = safely {
        owner.requireNonBlank()
        repo.requireNonBlank()
        workflowFileName.requireNonBlank()
        ref.requireNonBlank()
        val path = "/repos/${encodePathSegment(owner)}/${encodePathSegment(repo)}" +
            "/actions/workflows/${encodePath(workflowFileName)}/dispatches"
        val response = request("POST", path, JSONObject().put("ref", ref))
        if (!response.isSuccessful) return@safely response.failure()
        // GitHub documents HTTP 204 with an empty body as successful workflow dispatch.
        GitHubResult.Success(GitHubWorkflowDispatch(workflowFileName, ref, accepted = true))
    }

    suspend fun getWorkflowRuns(owner: String, repo: String): GitHubResult<List<GitHubWorkflowRun>> = safely {
        owner.requireNonBlank()
        repo.requireNonBlank()
        val path = "/repos/${encodePathSegment(owner)}/${encodePathSegment(repo)}" +
            "/actions/runs?per_page=10"
        val response = request("GET", path)
        if (!response.isSuccessful) return@safely response.failure()

        val runsJson = JSONObject(response.body).optJSONArray("workflow_runs")
            ?: throw JSONException("GitHub response did not contain workflow_runs")
        val runs = ArrayList<GitHubWorkflowRun>(runsJson.length())
        for (index in 0 until runsJson.length()) {
            val run = runsJson.getJSONObject(index)
            runs += GitHubWorkflowRun(
                id = run.optLong("id", -1L).takeIf { it >= 0L }
                    ?: throw JSONException("GitHub response contained an invalid workflow run ID"),
                name = run.optNullableString("name"),
                event = run.optNullableString("event"),
                status = run.optNullableString("status"),
                conclusion = run.optNullableString("conclusion"),
                htmlUrl = run.optNullableString("html_url"),
                createdAt = run.optNullableString("created_at"),
                updatedAt = run.optNullableString("updated_at"),
                headBranch = run.optNullableString("head_branch"),
                headSha = run.optNullableString("head_sha")
            )
        }
        GitHubResult.Success(runs)
    }

    private suspend fun request(method: String, path: String, payload: JSONObject? = null): ApiReply =
        withContext(Dispatchers.IO) {
            val token = secureStore.getGithubToken()?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw MissingTokenException()
            val connection = (URL(API_BASE_URL + path).openConnection() as HttpURLConnection)
            try {
                connection.requestMethod = method
                connection.connectTimeout = CONNECT_TIMEOUT_MILLIS
                connection.readTimeout = READ_TIMEOUT_MILLIS
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("Accept", ACCEPT_HEADER)
                connection.setRequestProperty("User-Agent", USER_AGENT)
                connection.setRequestProperty("X-GitHub-Api-Version", API_VERSION)
                connection.setRequestProperty("Authorization", "Bearer $token")
                if (payload != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                        writer.write(payload.toString())
                    }
                }

                val statusCode = connection.responseCode
                val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                ApiReply(statusCode, body, token)
            } finally {
                connection.disconnect()
            }
        }

    private suspend fun <T> safely(operation: suspend () -> GitHubResult<T>): GitHubResult<T> = try {
        operation()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: MissingTokenException) {
        GitHubResult.Failure("A GitHub token is not configured.")
    } catch (_: IllegalArgumentException) {
        GitHubResult.Failure("Invalid GitHub request parameters.")
    } catch (_: IOException) {
        GitHubResult.Failure("A network error occurred while contacting GitHub.")
    } catch (_: JSONException) {
        GitHubResult.Failure("GitHub returned an invalid or incomplete response.")
    } catch (_: Exception) {
        GitHubResult.Failure("An unexpected error occurred while communicating with GitHub.")
    }

    private data class ApiReply(val statusCode: Int, val body: String, private val token: String) {
        val isSuccessful: Boolean
            get() = statusCode in 200..299

        fun failure(): GitHubResult.Failure {
            var message = "GitHub API request failed (HTTP $statusCode)."
            var documentationUrl: String? = null
            if (body.isNotBlank()) {
                try {
                    val error = JSONObject(body)
                    error.optString("message").takeIf { it.isNotBlank() }?.let { message = it }
                    documentationUrl = error.optString("documentation_url").takeIf { it.isNotBlank() && it != "null" }
                } catch (_: JSONException) {
                    // Use the safe status-based message for non-JSON or malformed error bodies.
                }
            }
            message = message.replace(token, "[redacted]")
            documentationUrl = documentationUrl?.replace(token, "[redacted]")
            return GitHubResult.Failure(message, statusCode, documentationUrl)
        }
    }

    private class MissingTokenException : Exception()

    private fun JSONObject.toRepository(): GitHubRepository {
        val owner = optJSONObject("owner")
        return GitHubRepository(
            name = requiredString("name"),
            fullName = requiredString("full_name"),
            description = optNullableString("description"),
            isPrivate = getBoolean("private"),
            htmlUrl = requiredString("html_url"),
            defaultBranch = optNullableString("default_branch"),
            ownerLogin = owner?.optNullableString("login")
        )
    }

    private fun JSONObject.requiredString(key: String): String =
        optString(key).takeIf { it.isNotBlank() && it != "null" }
            ?: throw JSONException("Missing required field: $key")

    private fun JSONObject.optNullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }

    private fun String.requireNonBlank(): String =
        takeIf { it.isNotBlank() } ?: throw IllegalArgumentException()

    private fun strictBase64OrNull(value: String): String? {
        if (value.isEmpty() || !BASE64_PATTERN.matches(value) || value.length % 4 == 1) return null
        return try {
            val decoded = Base64.decode(value, Base64.NO_WRAP)
            val canonical = Base64.encodeToString(decoded, Base64.NO_WRAP)
            if (value == canonical || value == canonical.trimEnd('=')) value else null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun encodePath(value: String): String = value.split('/').joinToString("/") { encodePathSegment(it) }

    private fun encodePathSegment(value: String): String = percentEncode(value, encodeDotSegments = true)

    private fun encodeQueryValue(value: String): String = percentEncode(value, encodeDotSegments = false)

    private fun percentEncode(value: String, encodeDotSegments: Boolean): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val result = StringBuilder(bytes.size)
        val isDotSegment = value == "." || value == ".."
        for (byte in bytes) {
            val unsigned = byte.toInt() and 0xff
            val char = unsigned.toChar()
            val unreserved = (char in 'a'..'z') || (char in 'A'..'Z') ||
                (char in '0'..'9') || char == '-' || char == '_' || char == '~' ||
                (char == '.' && !(encodeDotSegments && isDotSegment))
            if (unreserved) {
                result.append(char)
            } else {
                result.append('%')
                result.append(HEX[unsigned ushr 4])
                result.append(HEX[unsigned and 0x0f])
            }
        }
        return result.toString()
    }

    private companion object {
        const val API_BASE_URL = "https://api.github.com"
        const val ACCEPT_HEADER = "application/vnd.github+json"
        const val API_VERSION = "2022-11-28"
        const val USER_AGENT = "VG-AI-Studio"
        const val CONNECT_TIMEOUT_MILLIS = 15_000
        const val READ_TIMEOUT_MILLIS = 20_000
        const val REPOSITORIES_PER_PAGE = 100
        const val MAX_REPOSITORY_PAGES = 100
        const val HEX = "0123456789ABCDEF"
        val BASE64_PATTERN = Regex("[A-Za-z0-9+/]*={0,2}")
    }
}
