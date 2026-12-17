package com.example.pocketagent.core.network

import com.example.pocketagent.BuildConfig
import com.example.pocketagent.core.config.AppConfig
import com.example.pocketagent.data.remote.dummyjson.DummyJsonApi
import com.example.pocketagent.data.remote.openai.OpenAiApi
import com.example.pocketagent.domain.logging.AppLogger
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.sse.EventSource
import okhttp3.sse.EventSources
import retrofit2.Retrofit
import retrofit2.create
import javax.inject.Qualifier
import javax.inject.Singleton

/**
 * Marks the OpenAI-specific OkHttpClient and Retrofit. Hilt needs a qualifier because there is
 * more than one OkHttpClient: the base one, OpenAI's and DummyJSON's.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class OpenAi

/** Marks the DummyJSON client and Retrofit used by the agent's tools (Phase 4). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DummyJson

/** Marks the OpenAI client used for streamed (server-sent events) replies. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class OpenAiStreaming

/**
 * Provides the networking stack as app-wide singletons (design D4). Each provider only calls a
 * building function from NetworkFactory.kt, so the wiring here stays trivial.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideJson(): Json = createJson()

    @Provides
    @Singleton
    fun provideBaseOkHttpClient(): OkHttpClient = createBaseOkHttpClient()

    @Provides
    @Singleton
    @OpenAi
    fun provideOpenAiOkHttpClient(
        baseClient: OkHttpClient,
        authInterceptor: OpenAiAuthInterceptor,
        appLogger: AppLogger,
    ): OkHttpClient =
        createOpenAiOkHttpClient(
            baseClient = baseClient,
            authInterceptor = authInterceptor,
            // Release builds get no logging interceptor at all (spec ai-error-handling).
            loggingInterceptor = if (BuildConfig.DEBUG) createHttpLoggingInterceptor(appLogger) else null,
        )

    @Provides
    @Singleton
    @OpenAi
    fun provideOpenAiRetrofit(
        @OpenAi client: OkHttpClient,
        json: Json,
        appConfig: AppConfig,
    ): Retrofit = createRetrofit(appConfig.openAiBaseUrl, client, json)

    /** Retrofit generates the [OpenAiApi] implementation from the interface's annotations. */
    @Provides
    @Singleton
    fun provideOpenAiApi(
        @OpenAi retrofit: Retrofit,
    ): OpenAiApi = retrofit.create()

    @Provides
    @Singleton
    @OpenAiStreaming
    fun provideOpenAiStreamingOkHttpClient(
        @OpenAi client: OkHttpClient,
    ): OkHttpClient = createOpenAiStreamingOkHttpClient(client)

    /** Opens server-sent event streams on the streaming client. */
    @Provides
    @Singleton
    fun provideOpenAiEventSourceFactory(
        @OpenAiStreaming client: OkHttpClient,
    ): EventSource.Factory = EventSources.createFactory(client)

    @Provides
    @Singleton
    @DummyJson
    fun provideDummyJsonOkHttpClient(
        baseClient: OkHttpClient,
        appLogger: AppLogger,
    ): OkHttpClient =
        createDummyJsonOkHttpClient(
            baseClient = baseClient,
            loggingInterceptor =
                if (BuildConfig.DEBUG) createHttpLoggingInterceptor(appLogger, DUMMY_JSON_HTTP_LOG_TAG) else null,
        )

    @Provides
    @Singleton
    @DummyJson
    fun provideDummyJsonRetrofit(
        @DummyJson client: OkHttpClient,
        json: Json,
        appConfig: AppConfig,
    ): Retrofit = createRetrofit(appConfig.dummyJsonBaseUrl, client, json)

    @Provides
    @Singleton
    fun provideDummyJsonApi(
        @DummyJson retrofit: Retrofit,
    ): DummyJsonApi = retrofit.create()
}
