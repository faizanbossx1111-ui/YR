package com.vg.aistudio

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.vg.aistudio.ui.VGAIStudioTheme
import com.vg.aistudio.ui.VgiApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val logView = TextView(this).apply {
            setBackgroundColor(Color.parseColor("#0B0E14"))
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 13f
            setPadding(40, 80, 40, 80)
            setTextIsSelectable(true)
            text = "VG AI Studio starting...\n"
        }
        setContentView(ScrollView(this).apply { addView(logView) })

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val trace = Log.getStackTraceString(throwable)
            runOnUiThread {
                logView.setTextColor(Color.parseColor("#FF6B6B"))
                logView.text = "CRASH REPORT (${thread.name}):\n\n$trace"
                setContentView(ScrollView(this).apply { addView(logView) })
            }
        }

        // Launch Compose UI after first frame so window never freezes on splash
        window.decorView.post {
            try {
                logView.append("Launching Compose UI...\n")
                setContent {
                    VGAIStudioTheme {
                        VgiApp()
                    }
                }
            } catch (e: Throwable) {
                logView.setTextColor(Color.parseColor("#FF6B6B"))
                logView.text = "STARTUP ERROR:\n\n${Log.getStackTraceString(e)}"
                setContentView(ScrollView(this).apply { addView(logView) })
            }
        }
    }
}
