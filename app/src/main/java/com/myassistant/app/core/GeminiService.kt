package com.myassistant.app.core

import android.content.Context
import com.myassistant.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class GeminiService(context: Context) {
    private val prefs = PreferencesManager(context)
    private val router = LocalCommandRouter(context)
    private val history = mutableListOf<JSONObject>()
    private val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

    /** Phone commands first, then Gemini, with a spoken fallback if the network fails. */
    suspend fun respond(text: String): String {
        router.handle(text)?.let { return it }
        val apiKey = prefs.geminiApiKey.ifBlank { BuildConfig.GEMINI_API_KEY.trim() }
        if (apiKey.isBlank()) return "Add your Gemini API key in Settings first."
        return try {
            withContext(Dispatchers.IO) { ask(text, apiKey) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            "I can't reach the online brain right now. Phone commands still work."
        }
    }

    private fun message(role: String, text: String) = JSONObject()
        .put("role", role)
        .put("parts", JSONArray().put(JSONObject().put("text", text)))

    private fun ask(text: String, apiKey: String): String {
        val question = message("user", text)
        val system = "You are ${prefs.aiName}, a fast voice companion for study, research, daily " +
            "questions and chat. Answer in one to three short spoken sentences with no markdown. " +
            "Reply in the user's language: English, Hindi or Hinglish. You cannot control the phone " +
            "yourself, so never claim you did."
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray(history + question))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 600))
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
            .header("x-goog-api-key", apiKey)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            if (response.code == 429) return "I've hit the free Gemini limit. Try again later."
            if (!response.isSuccessful) return "Gemini returned error ${response.code}."
            val parts = JSONObject(response.body!!.string())
                .optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
                ?: throw IOException("Empty reply")
            val answer = (0 until parts.length())
                .joinToString("") { parts.getJSONObject(it).optString("text") }
                .replace(Regex("[*#`]"), "").trim()
            if (answer.isEmpty()) throw IOException("Empty reply")
            history += question
            history += message("model", answer)
            while (history.size > 8) history.removeAt(0)
            return answer
        }
    }

    private companion object {
        const val MODEL = "gemini-3.5-flash-lite"
    }
}
