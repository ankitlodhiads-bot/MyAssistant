package com.myassistant.app.core

import android.content.Context

class PreferencesManager(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("assistant_prefs", Context.MODE_PRIVATE)

    var aiName: String
        get() = text("ai_name", "Nova")
        set(v) = put("ai_name", v)

    var wakeWord: String
        get() = text("wake_word", "Hey Nova")
        set(v) = put("wake_word", v)

    var wakeWordEnabled: Boolean
        get() = sp.getBoolean("wake_enabled", false)
        set(v) = sp.edit().putBoolean("wake_enabled", v).apply()

    var micMuted: Boolean
        get() = sp.getBoolean("mic_muted", false)
        set(v) = sp.edit().putBoolean("mic_muted", v).apply()

    var character: String
        get() = text("character", "ANIME")
        set(v) = put("character", v)

    var espUrl: String
        get() = text("esp_url", "")
        set(v) = put("esp_url", v)

    var pcUrl: String
        get() = text("pc_url", "")
        set(v) = put("pc_url", v)

    var pcToken: String
        get() = text("pc_token", "")
        set(v) = put("pc_token", v)

    var geminiApiKey: String
        get() = text("gemini_api_key", "")
        set(v) = put("gemini_api_key", v)

    private fun text(key: String, default: String): String =
        sp.getString(key, null)?.trim()?.takeIf { it.isNotEmpty() } ?: default

    private fun put(key: String, value: String) = sp.edit().putString(key, value.trim()).apply()
}
