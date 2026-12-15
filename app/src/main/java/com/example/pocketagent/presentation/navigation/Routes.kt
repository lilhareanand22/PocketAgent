package com.example.pocketagent.presentation.navigation

import kotlinx.serialization.Serializable

/*
 * Type-safe navigation routes (design D2). Each destination is a @Serializable object, so
 * Navigation Compose builds the route string itself and the compiler catches typos.
 * A destination that needs arguments later (for example, a product id) becomes a
 * @Serializable data class with properties instead of an object.
 */

@Serializable
data object ChatRoute

@Serializable
data object AgentRoute

@Serializable
data object StructuredOutputRoute

@Serializable
data object GuardrailsRoute

@Serializable
data object EvaluationRoute
