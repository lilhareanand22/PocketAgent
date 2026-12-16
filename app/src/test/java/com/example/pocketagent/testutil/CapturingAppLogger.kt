package com.example.pocketagent.testutil

import com.example.pocketagent.domain.logging.AppLogger

/** Test double for [AppLogger] that records every line, so tests can check what was logged. */
class CapturingAppLogger : AppLogger {
    val lines = mutableListOf<String>()

    override fun debug(
        tag: String,
        message: String,
    ) {
        lines += "D/$tag: $message"
    }

    override fun error(
        tag: String,
        message: String,
        throwable: Throwable?,
    ) {
        lines += "E/$tag: $message"
    }

    fun allText(): String = lines.joinToString("\n")
}
