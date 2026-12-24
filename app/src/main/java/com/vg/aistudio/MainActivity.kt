package com.vg.aistudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.vg.aistudio.ui.VGAIStudioTheme
import com.vg.aistudio.ui.VgiApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VGAIStudioTheme {
                VgiApp()
            }
        }
    }
}
