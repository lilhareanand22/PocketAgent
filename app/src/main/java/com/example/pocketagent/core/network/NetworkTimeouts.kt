package com.example.pocketagent.core.network

/**
 * HTTP timeouts in milliseconds. LLM replies are much slower than a typical REST call
 * (a reasoning model can "think" for tens of seconds), so the read and call limits are generous.
 */
data class NetworkTimeouts(
    val connectMillis: Long = 15_000,
    val writeMillis: Long = 30_000,
    val readMillis: Long = 60_000,
    /** Upper bound for the whole call: connect + send + wait + read the body. */
    val callMillis: Long = 90_000,
)
