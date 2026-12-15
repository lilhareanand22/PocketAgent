package com.example.pocketagent.presentation.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.pocketagent.R
import kotlin.reflect.KClass

/**
 * The five bottom-navigation tabs, in display order (spec: app-navigation). The enum order
 * is the bar order, and the first entry is the start destination.
 *
 * [routeClass] lets the bar check which tab is selected by comparing it with the
 * current back-stack entry (`destination.hasRoute(routeClass)`).
 */
enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    @param:StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    CHAT(
        route = ChatRoute,
        routeClass = ChatRoute::class,
        labelRes = R.string.nav_chat,
        selectedIcon = Icons.AutoMirrored.Filled.Chat,
        unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
    ),
    AGENT(
        route = AgentRoute,
        routeClass = AgentRoute::class,
        labelRes = R.string.nav_agent,
        selectedIcon = Icons.Filled.SmartToy,
        unselectedIcon = Icons.Outlined.SmartToy,
    ),
    STRUCTURED_OUTPUT(
        route = StructuredOutputRoute,
        routeClass = StructuredOutputRoute::class,
        labelRes = R.string.nav_structured,
        selectedIcon = Icons.Filled.DataObject,
        unselectedIcon = Icons.Outlined.DataObject,
    ),
    GUARDRAILS(
        route = GuardrailsRoute,
        routeClass = GuardrailsRoute::class,
        labelRes = R.string.nav_guardrails,
        selectedIcon = Icons.Filled.Shield,
        unselectedIcon = Icons.Outlined.Shield,
    ),
    EVALUATION(
        route = EvaluationRoute,
        routeClass = EvaluationRoute::class,
        labelRes = R.string.nav_evaluation,
        selectedIcon = Icons.Filled.Science,
        unselectedIcon = Icons.Outlined.Science,
    ),
    ;

    companion object {
        val START = CHAT
    }
}
