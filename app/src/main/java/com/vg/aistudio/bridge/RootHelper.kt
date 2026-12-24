package com.vg.aistudio.bridge

import com.vg.aistudio.data.SecureStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Result of a local shell or Termux command. */
data class CommandResult(
    val command: String,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val usedRoot: Boolean,
    val requestId: String? = null,
    val errCode: Int? = null,
    val errorMessage: String? = null
) {
    val isSuccess: Boolean get() = exitCode == 0 && (errCode == null || errCode == -1)
}

/** Root detection and bounded root command execution. All process I/O runs off the main thread. */
class RootHelper(private val secureStore: SecureStore) {

    /** Returns true only when an su executable grants a root shell in the current session. */
    suspend fun isRooted(): Boolean = withContext(Dispatchers.IO) {
        try {
            val su = findSuBinary() ?: return@withContext false
            val result = runProcess(listOf(su, "-c", "id"), ROOT_CHECK_TIMEOUT_MILLIS)
            result.exitCode == 0 && ROOT_UID_PATTERN.containsMatchIn(result.stdout)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Executes one command through `su -c` only when rootMode is enabled and root is available.
     * It returns an error result instead of throwing for disabled root, non-root devices,
     * timeouts, and ordinary process failures.
     */
    suspend fun executeRootCommand(command: String): CommandResult = withContext(Dispatchers.IO) {
        if (command.isBlank()) {
            return@withContext failure(command, "The command is empty.", ROOT_DISABLED_EXIT_CODE)
        }

        val rootModeEnabled = try {
            secureStore.getRootMode()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (!rootModeEnabled) {
            return@withContext failure(
                command,
                "Root execution is disabled in VG AI Studio settings.",
                ROOT_DISABLED_EXIT_CODE
            )
        }

        val safety = CommandSafety(secureStore).inspect(command)
        if (!safety.allowed) {
            return@withContext failure(
                command,
                safety.reason ?: "The command was blocked by the safety checker.",
                COMMAND_BLOCKED_EXIT_CODE
            )
        }

        try {
            val su = findSuBinary() ?: return@withContext failure(
                command,
                "No su executable was found. Root execution is unavailable on this device.",
                ROOT_UNAVAILABLE_EXIT_CODE
            )
            val rootCheck = runProcess(listOf(su, "-c", "id"), ROOT_CHECK_TIMEOUT_MILLIS)
            if (rootCheck.exitCode != 0 || !ROOT_UID_PATTERN.containsMatchIn(rootCheck.stdout)) {
                val details = rootCheck.stderr.ifBlank { rootCheck.stdout }.trim()
                return@withContext failure(
                    command,
                    if (details.isBlank()) {
                        "Root access was denied or is unavailable. No command was executed."
                    } else {
                        "Root access was denied or unavailable: $details"
                    },
                    ROOT_UNAVAILABLE_EXIT_CODE
                )
            }

            val result = runProcess(listOf(su, "-c", command), COMMAND_TIMEOUT_MILLIS)
            CommandResult(
                command = command,
                stdout = result.stdout,
                stderr = result.stderr,
                exitCode = result.exitCode,
                usedRoot = true,
                errorMessage = if (result.timedOut) "Root command timed out." else null
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            failure(
                command,
                exception.message?.take(MAX_ERROR_LENGTH) ?: "The root command could not be started.",
                ROOT_EXECUTION_ERROR_EXIT_CODE
            )
        }
    }

    private fun findSuBinary(): String? {
        val pathDirectories = System.getenv("PATH")
            .orEmpty()
            .split(File.pathSeparatorChar)
            .filter(String::isNotBlank)
        val candidates = ROOT_SU_PATHS + pathDirectories.map { "$it/su" }
        return candidates.firstOrNull { candidate ->
            try {
                val file = File(candidate)
                file.isFile && file.canExecute()
            } catch (_: SecurityException) {
                false
            }
        }
    }

    private suspend fun runProcess(arguments: List<String>, timeoutMillis: Long): ProcessOutput =
        withContext(Dispatchers.IO) {
            var process: Process? = null
            try {
                process = ProcessBuilder(arguments).redirectErrorStream(false).start()
                process.outputStream.close()
                val runningProcess = process
                val stdoutFuture = STREAM_READER.submit<String> {
                    runningProcess.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
                val stderrFuture = STREAM_READER.submit<String> {
                    runningProcess.errorStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }

                val completed = runningProcess.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
                if (!completed) {
                    runningProcess.destroy()
                    if (!runningProcess.waitFor(500, TimeUnit.MILLISECONDS)) runningProcess.destroyForcibly()
                }
                val stdout = readOutput(stdoutFuture)
                val stderr = readOutput(stderrFuture)
                ProcessOutput(
                    stdout = stdout,
                    stderr = stderr,
                    exitCode = if (completed) runningProcess.exitValue() else PROCESS_TIMEOUT_EXIT_CODE,
                    timedOut = !completed
                )
            } catch (cancelled: CancellationException) {
                process?.destroyForcibly()
                throw cancelled
            } catch (exception: Exception) {
                process?.destroyForcibly()
                throw exception
            }
        }

    private fun readOutput(future: Future<String>): String = try {
        future.get(STREAM_DRAIN_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS).take(MAX_OUTPUT_LENGTH)
    } catch (_: TimeoutException) {
        future.cancel(true)
        "[Output capture timed out or was unavailable.]"
    }

    private fun failure(command: String, message: String, exitCode: Int) = CommandResult(
        command = command,
        stdout = "",
        stderr = message,
        exitCode = exitCode,
        usedRoot = false,
        errorMessage = message
    )

    private data class ProcessOutput(
        val stdout: String,
        val stderr: String,
        val exitCode: Int,
        val timedOut: Boolean
    )

    companion object {
        private const val ROOT_CHECK_TIMEOUT_MILLIS = 5_000L
        private const val COMMAND_TIMEOUT_MILLIS = 120_000L
        private const val STREAM_DRAIN_TIMEOUT_MILLIS = 3_000L
        private const val MAX_OUTPUT_LENGTH = 1_000_000
        private const val MAX_ERROR_LENGTH = 2_000
        private const val PROCESS_TIMEOUT_EXIT_CODE = 124
        private const val COMMAND_BLOCKED_EXIT_CODE = 125
        private const val ROOT_DISABLED_EXIT_CODE = 126
        private const val ROOT_UNAVAILABLE_EXIT_CODE = 127
        private const val ROOT_EXECUTION_ERROR_EXIT_CODE = 1
        private val ROOT_UID_PATTERN = Regex("(?:^|\\s)uid=0(?:\\(|\\s|$)")
        private val ROOT_SU_PATHS = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/system/sbin/su",
            "/vendor/bin/su",
            "/su/bin/su"
        )
        private val STREAM_READER = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "VG-RootOutput").apply { isDaemon = true }
        }
    }
}
