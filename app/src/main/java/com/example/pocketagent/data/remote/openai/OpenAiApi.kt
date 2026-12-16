package com.example.pocketagent.data.remote.openai

import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Retrofit description of the OpenAI endpoints the app calls. Retrofit generates the
 * implementation; the path is relative to `AppConfig.openAiBaseUrl` (`https://api.openai.com/v1/`).
 *
 * Because the function is `suspend`, Retrofit runs the call on OkHttp's own threads and resumes
 * the caller when it finishes, so callers need no `withContext(Dispatchers.IO)`. A non-2xx status
 * is thrown as `retrofit2.HttpException`; OpenAiErrorMapper turns that into a domain error.
 */
interface OpenAiApi {
    @POST("chat/completions")
    suspend fun createChatCompletion(
        @Body request: ChatCompletionRequest,
    ): ChatCompletionResponse
}
