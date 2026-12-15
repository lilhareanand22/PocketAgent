package com.example.pocketagent

import com.example.pocketagent.data.logging.AndroidAppLogger
import com.example.pocketagent.data.repository.GreetingRepositoryImpl
import com.example.pocketagent.domain.logging.AppLogger
import com.example.pocketagent.domain.repository.GreetingRepository
import com.example.pocketagent.domain.usecase.GetGreetingUseCase

/**
 * Composition root (design D8): the one place that knows the data-layer implementations.
 * It hands out domain types only, so the presentation layer never imports `data`.
 * A DI framework can replace this class later without changing any architecture rule.
 */
class AppContainer {
    private val logger: AppLogger = AndroidAppLogger()
    private val greetingRepository: GreetingRepository = GreetingRepositoryImpl(logger)

    val getGreetingUseCase: GetGreetingUseCase = GetGreetingUseCase(greetingRepository)
}
