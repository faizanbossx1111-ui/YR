package com.vg.aistudio

import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.vg.aistudio.ui.VGAIStudioTheme
import com.vg.aistudio.ui.VgiApp

/** Entry point hosting the Jetpack Compose VG AI Studio interface. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Show exact crash stack trace on screen instead of closing
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val trace = android.util.Log.getStackTraceString(throwable)
            runOnUiThread {
                val tv = TextView(this).apply {
                    text = "CRASH REPORT:\n\n$trace"
                    textSize = 11f
                    setPadding(32, 64, 32, 64)
                    setTextIsSelectable(true)
                }
                setContentView(ScrollView(this).apply { addView(tv) })
            }
            if (thread.name != "main") {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }

        try {
            setContent {
                VGAIStudioTheme {
                    VgiApp()
                }
            }
        } catch (e: Throwable) {
            val trace = android.util.Log.getStackTraceString(e)
            val tv = TextView(this).apply {
                text = "STARTUP ERROR:\n\n$trace"
                textSize = 11f
                setPadding(32, 64, 32, 64)
                setTextIsSelectable(true)
            }
            setContentView(ScrollView(this).apply { addView(tv) })
        }
    }
}
