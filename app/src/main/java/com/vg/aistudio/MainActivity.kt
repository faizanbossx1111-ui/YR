package com.vg.aistudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.vg.aistudio.ui.VGAIStudioTheme
import com.vg.aistudio.ui.VgiApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VGAIStudioTheme {
                var loadFullApp by remember { mutableStateOf(false) }
                if (!loadFullApp) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("VG AI Studio Ready", color = Color(0xFF00E5FF))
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
