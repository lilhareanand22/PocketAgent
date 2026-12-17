package com.example.pocketagent.core.network

import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/*
 * Plain building functions for the networking stack (design D4). NetworkModule calls them
 * with production values; tests call the same functions with a MockWebServer URL and short
 * timeouts. So the code under test is exactly the code the app runs.
 */

/**
 * One shared JSON configuration for every API.
 * - ignoreUnknownKeys: OpenAI adds response fields over time; unknown ones must not break parsing.
 * - explicitNulls = false: null properties are left out of request bodies instead of sent as `null`.
 */
fun createJson(): Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

/**
 * The base client, without any API key. Each API derives its own client from it with
 * [OkHttpClient.newBuilder], which shares the connection pool and thread pool.
 */
fun createBaseOkHttpClient(timeouts: NetworkTimeouts = NetworkTimeouts()): OkHttpClient =
    OkHttpClient
        .Builder()
        .connectTimeout(timeouts.connectMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(timeouts.writeMillis, TimeUnit.MILLISECONDS)
        .readTimeout(timeouts.readMillis, TimeUnit.MILLISECONDS)
        .callTimeout(timeouts.callMillis, TimeUnit.MILLISECONDS)
        .build()

/**
 * The OpenAI client: the base client plus the auth header and, in debug builds, logging.
 *
 * Order matters. Application interceptors run in the order they are added, so the auth
 * interceptor adds `Authorization` first and the logging interceptor then sees (and redacts)
 * the request exactly as it goes out.
 */
fun createOpenAiOkHttpClient(
    baseClient: OkHttpClient,
    authInterceptor: Interceptor,
    loggingInterceptor: Interceptor?,
): OkHttpClient =
    baseClient
        .newBuilder()
        .addInterceptor(authInterceptor)
        .apply { if (loggingInterceptor != null) addInterceptor(loggingInterceptor) }
        .build()

/**
 * The OpenAI client for streamed replies (Phase 3, design D3): the same auth and logging
 * interceptors and connection pool, but no whole-call timeout, because a streamed reply may
 * legitimately run longer than 90 s. The read timeout stays, so it now means "no data for
 * this long", which ends a stream that has gone silent.
 */
fun createOpenAiStreamingOkHttpClient(openAiClient: OkHttpClient): OkHttpClient =
    openAiClient
        .newBuilder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

/**
 * The DummyJSON client for the agent's tools (Phase 4, design D7): the base client plus, in debug
 * builds, logging. It has no auth interceptor, so the OpenAI key can never be sent to DummyJSON.
 */
fun createDummyJsonOkHttpClient(
    baseClient: OkHttpClient,
    loggingInterceptor: Interceptor?,
): OkHttpClient =
    baseClient
        .newBuilder()
        .apply { if (loggingInterceptor != null) addInterceptor(loggingInterceptor) }
        .build()

/** A Retrofit instance that turns JSON bodies into @Serializable classes with [json]. */
fun createRetrofit(
    baseUrl: String,
    client: OkHttpClient,
    json: Json,
): Retrofit =
    Retrofit
        .Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
