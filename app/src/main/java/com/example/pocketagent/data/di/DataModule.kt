package com.example.pocketagent.data.di

import com.example.pocketagent.data.logging.AndroidAppLogger
import com.example.pocketagent.data.repository.AIRepositoryImpl
import com.example.pocketagent.domain.logging.AppLogger
import com.example.pocketagent.domain.repository.AIRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds domain contracts to their data-layer implementations. It lives in `data`, so the
 * presentation layer still never imports a data class: it only asks Hilt for domain types.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    @Singleton
    abstract fun bindAppLogger(impl: AndroidAppLogger): AppLogger

    @Binds
    @Singleton
    abstract fun bindAIRepository(impl: AIRepositoryImpl): AIRepository
}
