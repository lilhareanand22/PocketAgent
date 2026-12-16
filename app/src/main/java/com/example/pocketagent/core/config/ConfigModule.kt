package com.example.pocketagent.core.config

import com.example.pocketagent.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides [AppConfig] to the whole app. This is the only place that reads the OpenAI
 * values from BuildConfig (a Konsist rule enforces it), so everything else depends on
 * [AppConfig] and can be tested with fake values.
 */
@Module
@InstallIn(SingletonComponent::class)
object ConfigModule {
    @Provides
    @Singleton
    fun provideAppConfig(): AppConfig =
        AppConfig(
            openAiApiKey = BuildConfig.OPENAI_API_KEY,
            openAiModel = BuildConfig.OPENAI_MODEL,
        )
}
