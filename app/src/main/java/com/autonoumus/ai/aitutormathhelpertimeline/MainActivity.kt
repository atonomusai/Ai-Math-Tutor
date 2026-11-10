package com.autonoumus.ai.aitutormathhelpertimeline

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.autonoumus.ai.aitutormathhelpertimeline.core.designsystem.theme.AiTutorTheme
import com.autonoumus.ai.aitutormathhelpertimeline.navigation.AppNavHost
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The design is dark-only: light status and navigation bar icons on a black background.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            AiTutorTheme {
                AppNavHost()
            }
        }
    }
}
