package com.example.agent

import android.content.Context

/** Copies a bundled page (Design Studio, EEE Lab) into My Apps and returns its name. */
object HubPages {
    fun open(context: Context, asset: String, name: String): String {
        MiniAppStore.save(context, name, context.assets.open(asset).bufferedReader().use { it.readText() })
        return name
    }
}
