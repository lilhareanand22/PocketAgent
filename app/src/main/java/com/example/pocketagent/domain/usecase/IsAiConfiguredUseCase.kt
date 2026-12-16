package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.repository.AIRepository
import javax.inject.Inject

/** Tells the Chat screen whether to show the missing-key banner (spec ai-chat, "Missing API key state"). */
class IsAiConfiguredUseCase
    @Inject
    constructor(
        private val repository: AIRepository,
    ) {
        operator fun invoke(): Boolean = repository.isConfigured()
    }
