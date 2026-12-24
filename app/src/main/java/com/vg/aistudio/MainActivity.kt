package com.vg.aistudio

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vg.aistudio.ui.VGAIStudioTheme
import com.vg.aistudio.ui.VgiApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val trace = Log.getStackTraceString(throwable)
            runOnUiThread {
                val tv = TextView(this).apply {
                    setBackgroundColor(Color.parseColor("#0B0E14"))
                    setTextColor(Color.parseColor("#FF6B6B"))
                    textSize = 11f
                    setPadding(32, 64, 32, 64)
                    setTextIsSelectable(true)
                    text = "CRASH (${thread.name}):\n\n$trace"
                }
                setContentView(ScrollView(this).apply { addView(tv) })
            }
        }

        setContent {
            VGAIStudioTheme {
                var loadFullApp by remember { mutableStateOf(false) }
                if (!loadFullApp) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("VG AI Studio Ready", color = androidx.compose.ui.graphics.Color(0xFF00E5FF))
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { loadFullApp = true }) {
                                Text("Open Full App")
                            }
                        }
                    }
                } else {
                    VgiApp()
                }
            }
        }
    }
}
