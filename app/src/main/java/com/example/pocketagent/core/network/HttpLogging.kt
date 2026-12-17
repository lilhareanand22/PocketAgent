package com.example.pocketagent.core.network

import com.example.pocketagent.domain.logging.AppLogger
import okhttp3.logging.HttpLoggingInterceptor

/** Logcat tag for OpenAI HTTP traffic: filter logcat with `tag:OpenAI-HTTP` to watch it. */
const val OPENAI_HTTP_LOG_TAG = "OpenAI-HTTP"

/** Logcat tag for the agent tools' DummyJSON traffic (Phase 4). */
const val DUMMY_JSON_HTTP_LOG_TAG = "DummyJSON-HTTP"

/**
 * HTTP logging for learning (design D5): Level.BODY shows the real request and response JSON.
 *
 * Safety:
 * - `redactHeader` replaces the `Authorization` value with "██", so the key is never logged.
 * - Lines go through [AppLogger], the app's only logging path (a Konsist rule enforces it).
 * - NetworkModule only adds this interceptor to debug builds; release builds log nothing.
 */
fun createHttpLoggingInterceptor(
    logger: AppLogger,
    tag: String = OPENAI_HTTP_LOG_TAG,
): HttpLoggingInterceptor =
    HttpLoggingInterceptor { message -> logger.debug(tag, message) }.apply {
        redactHeader(OpenAiAuthInterceptor.AUTHORIZATION_HEADER)
        level = HttpLoggingInterceptor.Level.BODY
    }
