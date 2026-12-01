package com.example.core.security

import android.content.Context
import android.content.Intent

/** Release builds never ship the App Check debug provider; this is intentionally a no-op. */
@Suppress("UNUSED_PARAMETER")
internal fun installDebugAppCheckProvider(context: Context, intent: Intent?) = Unit
