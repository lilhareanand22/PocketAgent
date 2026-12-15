package com.example.pocketagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.pocketagent.presentation.navigation.PocketAgentApp
import com.example.pocketagent.presentation.theme.PocketAgentTheme
import dagger.hilt.android.AndroidEntryPoint

/** The only Activity. @AndroidEntryPoint lets Hilt supply the screens' ViewModels. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PocketAgentTheme {
                PocketAgentApp()
            }
        }
    }
}
