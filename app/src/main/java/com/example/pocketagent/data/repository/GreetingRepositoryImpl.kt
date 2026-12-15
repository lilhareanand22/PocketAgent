package com.example.pocketagent.data.repository

import com.example.pocketagent.domain.logging.AppLogger
import com.example.pocketagent.domain.model.Greeting
import com.example.pocketagent.domain.repository.GreetingRepository

class GreetingRepositoryImpl(
    private val logger: AppLogger,
) : GreetingRepository {
    override suspend fun getGreeting(name: String): Greeting {
        logger.debug(TAG, "Building greeting")
        return Greeting(message = "Hello $name!")
    }

    private companion object {
        const val TAG = "GreetingRepository"
    }
}
