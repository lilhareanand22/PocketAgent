package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.Greeting
import com.example.pocketagent.domain.repository.GreetingRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class GetGreetingUseCaseTest {
    private class FakeGreetingRepository : GreetingRepository {
        val requestedNames = mutableListOf<String>()

        override suspend fun getGreeting(name: String): Greeting {
            requestedNames += name
            return Greeting("fake $name")
        }
    }

    @Test
    fun returnsGreetingFromRepository() =
        runTest {
            val repository = FakeGreetingRepository()
            val getGreeting = GetGreetingUseCase(repository)

            val result = getGreeting("Android")

            assertEquals(Greeting("fake Android"), result)
            assertEquals(listOf("Android"), repository.requestedNames)
        }
}
