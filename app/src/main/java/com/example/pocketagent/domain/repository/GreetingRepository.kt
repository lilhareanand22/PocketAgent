package com.example.pocketagent.domain.repository

import com.example.pocketagent.domain.model.Greeting

/** Contract owned by the domain layer; the data layer provides the implementation. */
interface GreetingRepository {
    suspend fun getGreeting(name: String): Greeting
}
