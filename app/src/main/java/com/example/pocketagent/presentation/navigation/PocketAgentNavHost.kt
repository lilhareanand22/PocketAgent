package com.example.pocketagent.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.example.pocketagent.presentation.agent.AgentScreen
import com.example.pocketagent.presentation.chat.ChatScreen
import com.example.pocketagent.presentation.evaluation.EvaluationScreen
import com.example.pocketagent.presentation.guardrails.GuardrailsScreen
import com.example.pocketagent.presentation.structuredoutput.StructuredOutputScreen

/**
 * Maps each type-safe route to its screen. Each `composable<Route>` gets its own
 * NavBackStackEntry, and `hiltViewModel()` scopes the screen's ViewModel to that entry.
 * That is why a tab's state survives being switched away from and back to.
 */
@Composable
fun PocketAgentNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.START.route,
        modifier = modifier,
    ) {
        composable<ChatRoute> { ChatScreen() }
        composable<AgentRoute> { AgentScreen() }
        composable<StructuredOutputRoute> { StructuredOutputScreen() }
        composable<GuardrailsRoute> { GuardrailsScreen() }
        composable<EvaluationRoute> { EvaluationScreen() }
    }
}
