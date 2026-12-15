package com.example.pocketagent

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** Hilt entry point: Hilt generates the app-level (singleton) dependency container from this class. */
@HiltAndroidApp
class PocketAgentApplication : Application()
