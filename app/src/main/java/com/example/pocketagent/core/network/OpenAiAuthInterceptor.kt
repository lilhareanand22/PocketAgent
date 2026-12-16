package com.example.pocketagent.core.network

import com.example.pocketagent.core.config.AppConfig
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject

/**
 * Adds `Authorization: Bearer <key>` to every request made by the OpenAI client.
 *
 * Only the OpenAI client has this interceptor (design D4), so the key can never be sent to
 * another host, such as DummyJSON in Phase 4. With no key configured the request goes out
 * unchanged; the repository (Phase 2, task 4) stops before that ever happens.
 */
class OpenAiAuthInterceptor
    @Inject
    constructor(
        private val appConfig: AppConfig,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (!appConfig.hasOpenAiApiKey) return chain.proceed(request)

            val authorized =
                request
                    .newBuilder()
                    // header() replaces any existing value instead of adding a second one.
                    .header(AUTHORIZATION_HEADER, "Bearer ${appConfig.openAiApiKey}")
                    .build()
            return chain.proceed(authorized)
        }

        companion object {
            const val AUTHORIZATION_HEADER = "Authorization"
        }
    }
