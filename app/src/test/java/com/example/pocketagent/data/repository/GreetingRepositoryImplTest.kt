package com.example.pocketagent.data.repository

import com.example.pocketagent.domain.logging.AppLogger
import com.example.pocketagent.domain.model.Greeting
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingRepositoryImplTest {
    private class RecordingLogger : AppLogger {
        val debugMessages = mutableListOf<String>()

        override fun debug(
            tag: String,
            message: String,
        ) {
            debugMessages += message
        }

        override fun error(
            tag: String,
            message: String,
            throwable: Throwable?,
        ) = Unit
    }

    @Test
    fun buildsGreetingForName() =
        runTest {
            val logger = RecordingLogger()

            val result = GreetingRepositoryImpl(logger).getGreeting("Android")

            assertEquals(Greeting("Hello Android!"), result)
            assertEquals(1, logger.debugMessages.size)
        }
}
