package com.example.data.local

/**
 * ULTRON needs NO API keys and NO subscriptions: the built-in free brain runs keyless.
 * The only mode switch left is offline mode (phone-only commands, no internet calls).
 */
object BrainMode {
    @Volatile var offline: Boolean = false

    fun apply(settings: UltronSettings) {
        offline = settings.offlineMode
    }
}
