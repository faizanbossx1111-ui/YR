package com.vg.aistudio.bridge

import android.app.Activity
import android.app.Service
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * In-process event stream for Termux results. Terminal and autonomous-loop consumers
 * should collect [results] independently so each receives each published event.
 */
object TermuxEventBus {
    private val mutableResults = MutableSharedFlow<CommandResult>(
        replay = REPLAY_COUNT,
        extraBufferCapacity = BUFFER_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    val results: SharedFlow<CommandResult> = mutableResults.asSharedFlow()

    /** Publishes a completed Termux command for all active collectors. */
    fun publish(result: CommandResult): Boolean = mutableResults.tryEmit(result)

    private const val REPLAY_COUNT = 64
    private const val BUFFER_CAPACITY = 128
}

/** Receives the PendingIntent callback from Termux RunCommandService and emits its result. */
class TermuxResultService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = try {
            parseResult(intent)
        } catch (exception: Exception) {
            CommandResult(
                command = intent?.getStringExtra(EXTRA_COMMAND).orEmpty(),
                stdout = "",
                stderr = "Unable to read Termux command result: ${exception.message ?: "unknown callback error"}",
                exitCode = CALLBACK_ERROR_EXIT_CODE,
                usedRoot = false,
                requestId = intent?.getStringExtra(EXTRA_REQUEST_ID),
                errCode = CALLBACK_ERROR_EXIT_CODE,
                errorMessage = "The Termux result callback was malformed."
            )
        }
        TermuxEventBus.publish(result)
        stopSelfResult(startId)
        return START_NOT_STICKY
    }

    private fun parseResult(intent: Intent?): CommandResult {
        val requestId = intent?.getStringExtra(EXTRA_REQUEST_ID)
        val command = intent?.getStringExtra(EXTRA_COMMAND).orEmpty()
        val outer = intent?.extras
        val resultBundle = outer?.getBundle(EXTRA_RESULT_BUNDLE) ?: outer
        val stdout = resultBundle?.getString(RESULT_STDOUT).orEmpty()
        val stderr = resultBundle?.getString(RESULT_STDERR).orEmpty()
        val exitCode = resultBundle?.getInt(RESULT_EXIT_CODE, CALLBACK_ERROR_EXIT_CODE)
            ?: CALLBACK_ERROR_EXIT_CODE
        val errCode = resultBundle?.let { bundle ->
            bundle.getInt(RESULT_ERROR_CODE, bundle.getInt(RESULT_ERROR_CODE_ALIAS, Activity.RESULT_OK))
        } ?: Activity.RESULT_OK
        val errorMessage = resultBundle?.getString(RESULT_ERROR_MESSAGE)

        return CommandResult(
            command = command,
            stdout = stdout,
            stderr = stderr,
            exitCode = exitCode,
            usedRoot = false,
            requestId = requestId,
            errCode = errCode,
            errorMessage = errorMessage
        )
    }

    companion object {
        const val EXTRA_REQUEST_ID = "com.vg.aistudio.bridge.extra.REQUEST_ID"
        const val EXTRA_COMMAND = "com.vg.aistudio.bridge.extra.COMMAND"
        const val ACTION_RESULT = "com.vg.aistudio.bridge.action.TERMUX_RESULT"

        private const val EXTRA_RESULT_BUNDLE = "result"
        private const val RESULT_STDOUT = "stdout"
        private const val RESULT_STDERR = "stderr"
        private const val RESULT_EXIT_CODE = "exitCode"
        private const val RESULT_ERROR_CODE = "err"
        private const val RESULT_ERROR_CODE_ALIAS = "errCode"
        private const val RESULT_ERROR_MESSAGE = "errmsg"
        private const val CALLBACK_ERROR_EXIT_CODE = 1
    }
}
