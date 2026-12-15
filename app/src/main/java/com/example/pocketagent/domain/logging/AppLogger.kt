package com.example.pocketagent.domain.logging

/**
 * The only logging API production code may use (security rule "Controlled logging").
 * AndroidAppLogger in the data layer is the single place that calls android.util.Log.
 */
interface AppLogger {
    fun debug(
        tag: String,
        message: String,
    )

    fun error(
        tag: String,
        message: String,
        throwable: Throwable? = null,
    )
}
