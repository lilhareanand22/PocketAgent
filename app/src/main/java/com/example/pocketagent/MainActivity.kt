package com.example.pocketagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.pocketagent.presentation.home.HomeScreen
import com.example.pocketagent.presentation.home.HomeViewModel
import com.example.pocketagent.ui.theme.PocketAgentTheme

class MainActivity : ComponentActivity() {
    private val appContainer by lazy { AppContainer() }

    private val homeViewModel: HomeViewModel by viewModels {
        viewModelFactory {
            initializer { HomeViewModel(appContainer.getGreetingUseCase) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PocketAgentTheme {
                HomeScreen(viewModel = homeViewModel)
            }
        }
    }
}
