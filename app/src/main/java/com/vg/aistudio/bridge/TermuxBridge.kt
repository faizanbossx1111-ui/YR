package com.vg.aistudio.bridge

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.vg.aistudio.data.SecureStore
import kotlinx.coroutines.Dispatchers
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Current Termux installation and external-command permission state. */
data class TermuxAvailability(
    val installed: Boolean,
    val runCommandPermissionGranted: Boolean,
    val message: String
) {
    val canRunCommands: Boolean get() = installed && runCommandPermissionGranted
}

/**
 * Sends commands to Termux and waits for its output callback. The callback is also
 * published through [TermuxEventBus] for independent UI and autonomous-loop collectors.
 */
class TermuxBridge(
    context: Context,
    private val secureStore: SecureStore = SecureStore(context)
) {
    private val appContext = context.applicationContext
    private val safety = CommandSafety(secureStore)
    private val rootHelper = RootHelper(secureStore)

    /** Checks package visibility/installation and the user-granted Termux RUN_COMMAND permission. */
    suspend fun checkAvailability(): TermuxAvailability = withContext(Dispatchers.IO) {
        val installed = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageInfo(
                    TERMUX_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }

        val permissionGranted = try {
            appContext.checkSelfPermission(RUN_COMMAND_PERMISSION) == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }

        val message = when {
            !installed -> "Termux is not installed or is not visible to this app. Install Termux and retry."
            !permissionGranted -> "Grant ‘Run commands in Termux environment’ to VG AI Studio in Android app permissions."
            else -> "Termux is installed and RUN_COMMAND permission is granted. Ensure allow-external-apps is enabled in Termux."
        }
        TermuxAvailability(installed, permissionGranted, message)
    }

    /**
     * Runs a command in Termux and waits up to [timeoutMillis] for its callback.
     * Set [requestRootExecution] only after the user explicitly asks for root execution.
     */
    suspend fun executeCommand(
        command: String,
        workDirectory: String? = null,
        requestRootExecution: Boolean = false,
        timeoutMillis: Long = DEFAULT_COMMAND_TIMEOUT_MILLIS
    ): CommandResult = withContext(Dispatchers.IO) {
        if (command.isBlank()) {
            return@withContext failure(command, "The command is empty.", INVALID_COMMAND_EXIT_CODE)
        }
        if (command.toByteArray(Charsets.UTF_8).size > MAX_COMMAND_BYTES) {
            return@withContext failure(
                command,
                "The command exceeds Termux's supported 128 KB argument limit.",
                INVALID_COMMAND_EXIT_CODE
            )
        }
        if (timeoutMillis <= 0L) {
            return@withContext failure(command, "The command timeout must be greater than zero.", INVALID_COMMAND_EXIT_CODE)
        }
        if (workDirectory?.contains('\u0000') == true) {
            return@withContext failure(command, "The working directory contains an invalid character.", INVALID_COMMAND_EXIT_CODE)
        }

        val decision = safety.inspect(command)
        if (!decision.allowed) {
            return@withContext failure(
                command,
                decision.reason ?: "The command was blocked by the safety checker.",
                COMMAND_BLOCKED_EXIT_CODE
            )
        }

        if (requestRootExecution) {
            val rootEnabled = try {
                secureStore.getRootMode()
            } catch (_: Exception) {
                false
            }
            if (!rootEnabled) {
                return@withContext failure(
                    command,
                    "Root execution was requested, but rootMode is disabled in settings.",
                    ROOT_DISABLED_EXIT_CODE
                )
            }
            return@withContext rootHelper.executeRootCommand(command)
        }

        val availability = checkAvailability()
        if (!availability.canRunCommands) {
            return@withContext failure(command, availability.message, TERMUX_UNAVAILABLE_EXIT_CODE)
        }

        val requestId = UUID.randomUUID().toString()
        val callbackTimeout = timeoutMillis.coerceAtMost(MAX_CALLBACK_TIMEOUT_MILLIS)
        try {
            coroutineScope {
                val callback = async(start = CoroutineStart.UNDISPATCHED) {
                    TermuxEventBus.results.first { it.requestId == requestId }
                }
                try {
                    val commandIntent = Intent(ACTION_RUN_COMMAND)
                        .setClassName(TERMUX_PACKAGE, TERMUX_RUN_COMMAND_SERVICE)
                        .putExtra(EXTRA_COMMAND_PATH, TERMUX_BASH_PATH)
                        .putExtra(EXTRA_ARGUMENTS, arrayOf("-lc", command))
                        .putExtra(EXTRA_BACKGROUND, true)
                        .putExtra(EXTRA_SESSION_ACTION, SESSION_ACTION_KEEP_CURRENT)
                        .putExtra(EXTRA_COMMAND_LABEL, "VG AI Studio command")
                        .putExtra(EXTRA_COMMAND_DESCRIPTION, "Command requested by VG AI Studio.")

                    if (workDirectory != null) commandIntent.putExtra(EXTRA_WORK_DIRECTORY, workDirectory)

                    val callbackIntent = Intent(appContext, TermuxResultService::class.java)
                        .setAction("${TermuxResultService.ACTION_RESULT}.$requestId")
                        .putExtra(TermuxResultService.EXTRA_REQUEST_ID, requestId)
                        .putExtra(TermuxResultService.EXTRA_COMMAND, command)
                    val flags = PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                    val pendingResult = PendingIntent.getService(
                        appContext,
                        nextRequestCode(),
                        callbackIntent,
                        flags
                    )
                    commandIntent.putExtra(EXTRA_PENDING_INTENT, pendingResult)

                    try {
                        appContext.startService(commandIntent)
                    } catch (securityException: SecurityException) {
                        callback.cancel()
                        return@coroutineScope failure(
                            command,
                            "Android denied the Termux service request: ${securityException.message ?: "permission denied"}",
                            TERMUX_UNAVAILABLE_EXIT_CODE,
                            requestId
                        )
                    } catch (exception: Exception) {
                        callback.cancel()
                        return@coroutineScope failure(
                            command,
                            exception.message?.take(MAX_ERROR_LENGTH)
                                ?: "Termux could not start the command. Bring VG AI Studio to the foreground and retry.",
                            TERMUX_UNAVAILABLE_EXIT_CODE,
                            requestId
                        )
                    }

                    val result = withTimeoutOrNull(callbackTimeout) { callback.await() }
                    result ?: failure(
                        command,
                        "Timed out waiting for Termux output. Check that Termux is running, allow-external-apps is enabled, and battery restrictions are not stopping it.",
                        COMMAND_TIMEOUT_EXIT_CODE,
                        requestId
                    )
                } finally {
                    callback.cancel()
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            failure(
                command,
                exception.message?.take(MAX_ERROR_LENGTH) ?: "Termux command execution failed.",
                TERMUX_UNAVAILABLE_EXIT_CODE,
                requestId
            )
        }
    }

    /** Runs the documented one-command Termux setup after the user grants external-command access. */
    suspend fun autoSetupTermux(timeoutMillis: Long = SETUP_TIMEOUT_MILLIS): CommandResult =
        executeCommand(
            command = TERMUX_SETUP_SCRIPT,
            workDirectory = null,
            requestRootExecution = false,
            timeoutMillis = timeoutMillis
        )

    private fun failure(
        command: String,
        message: String,
        exitCode: Int,
        requestId: String? = null
    ) = CommandResult(
        command = command,
        stdout = "",
        stderr = message,
        exitCode = exitCode,
        usedRoot = false,
        requestId = requestId,
        errCode = exitCode,
        errorMessage = message
    )

    private fun nextRequestCode(): Int {
        while (true) {
            val value = REQUEST_COUNTER.getAndIncrement()
            if (value > 0) return value
            REQUEST_COUNTER.compareAndSet(value + 1, FIRST_REQUEST_CODE)
        }
    }

    companion object {
        private const val TERMUX_PACKAGE = "com.termux"
        private const val TERMUX_RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
        private const val RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND"
        private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
        private const val TERMUX_BASH_PATH = "/data/data/com.termux/files/usr/bin/bash"
        private const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
        private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
        private const val EXTRA_WORK_DIRECTORY = "com.termux.RUN_COMMAND_WORKDIR"
        private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
        private const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
        private const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"
        private const val EXTRA_COMMAND_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
        private const val EXTRA_COMMAND_DESCRIPTION = "com.termux.RUN_COMMAND_COMMAND_DESCRIPTION"
        private const val SESSION_ACTION_KEEP_CURRENT = "0"

        private const val DEFAULT_COMMAND_TIMEOUT_MILLIS = 180_000L
        private const val MAX_CALLBACK_TIMEOUT_MILLIS = 30 * 60 * 1_000L
        private const val SETUP_TIMEOUT_MILLIS = 30 * 60 * 1_000L
        private const val MAX_COMMAND_BYTES = 128 * 1024
        private const val MAX_ERROR_LENGTH = 2_000
        private const val INVALID_COMMAND_EXIT_CODE = 2
        private const val COMMAND_BLOCKED_EXIT_CODE = 125
        private const val ROOT_DISABLED_EXIT_CODE = 126
        private const val TERMUX_UNAVAILABLE_EXIT_CODE = 127
        private const val COMMAND_TIMEOUT_EXIT_CODE = 124
        private const val FIRST_REQUEST_CODE = 10_000
        private val REQUEST_COUNTER = AtomicInteger(FIRST_REQUEST_CODE)

        private val TERMUX_SETUP_SCRIPT = """
            set -e
            mkdir -p "${'$'}HOME/.termux"
            touch "${'$'}HOME/.termux/termux.properties"
            if grep -q '^[[:space:]]*allow-external-apps[[:space:]]*=' "${'$'}HOME/.termux/termux.properties"; then
              sed -i 's/^[[:space:]]*allow-external-apps[[:space:]]*=.*/allow-external-apps = true/' "${'$'}HOME/.termux/termux.properties"
            else
              printf '\nallow-external-apps = true\n' >> "${'$'}HOME/.termux/termux.properties"
            fi
            pkg update -y
            pkg upgrade -y
            pkg install -y git python curl wget openssh zip unzip jq
            printf '\nVGI_TERMUX_READY\n'
            printf 'Termux external commands: enabled\n'
            printf 'Installed packages: git python curl wget openssh zip unzip jq\n'
            printf 'Verification: '
            command -v git python curl wget ssh zip unzip jq
        """.trimIndent()
    }
}
