package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.Greeting
import com.example.pocketagent.domain.repository.GreetingRepository

/** One use case = one public operation, updated text
 * called like a function: `getGreeting("Android")`. */
class GetGreetingUseCase(
    private val repository: GreetingRepository,
) {
    suspend operator fun invoke(name: String): Greeting = repository.getGreeting(name)
}
