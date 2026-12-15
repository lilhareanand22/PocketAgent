package com.example.pocketagent.data.logging

import android.util.Log
import com.example.pocketagent.domain.logging.AppLogger
import javax.inject.Inject

/** The only production file allowed to use android.util.Log (security rule "Controlled logging"). */
class AndroidAppLogger
    @Inject
    constructor() : AppLogger {
        override fun debug(
            tag: String,
            message: String,
        ) {
            Log.d(tag, message)
        }

        override fun error(
            tag: String,
            message: String,
            throwable: Throwable?,
        ) {
            Log.e(tag, message, throwable)
        }
    }
