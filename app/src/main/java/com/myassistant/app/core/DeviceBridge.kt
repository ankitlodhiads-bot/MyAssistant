package com.myassistant.app.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class DeviceBridge(context: Context) {
    private val prefs = PreferencesManager(context)
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()

    suspend fun relay(device: String, on: Boolean): String {
        if (prefs.espUrl.isBlank()) return "Add your ESP address in settings first."
        val state = if (on) "on" else "off"
        return send("Turned the $device $state.") {
            url("${prefs.espUrl.trimEnd('/')}/$device/$state")
        }
    }

    suspend fun pc(path: String): String {
        if (prefs.pcUrl.isBlank() || prefs.pcToken.isBlank()) return "Add your PC address and token in settings first."
        return send("Done on your PC.") {
            url("${prefs.pcUrl.trimEnd('/')}/$path")
            header("X-Token", prefs.pcToken)
            post("".toRequestBody())
        }
    }

    private suspend fun send(success: String, build: Request.Builder.() -> Unit): String =
        withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(Request.Builder().apply(build).build()).execute().use {
                    if (it.isSuccessful) success else "The device replied with error ${it.code}."
                }
            }.getOrDefault("I couldn't reach it. Check the address and Wi-Fi.")
        }
}
