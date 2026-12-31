package com.myassistant.app.voice

import android.content.Context
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Offline wake word: one continuous mic stream, so no restarting and no beeps. */
class WakeWordDetector(private val context: Context, private val onWake: () -> Unit) : RecognitionListener {
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var service: SpeechService? = null
    private var wanted: String? = null
    private var released = false

    init {
        StorageService.unpack(context, "model-en-in", "model",
            { loaded: Model ->
                if (released) loaded.close() else {
                    model = loaded
                    wanted?.let { start(it) }
                }
            },
            { _ -> Toast.makeText(context, "Wake word model failed to load", Toast.LENGTH_LONG).show() })
    }

    fun start(phrase: String) {
        stop()
        val words = phrase.lowercase().replace(Regex("[^a-z ]"), "").trim()
        if (words.isEmpty()) return
        wanted = words
        val loaded = model ?: return
        runCatching {
            val grammar = JSONArray().put(words).put("[unk]").toString()
            val rec = Recognizer(loaded, 16000f, grammar).apply { setWords(true) }
            recognizer = rec
            service = SpeechService(rec, 16000f).also { it.startListening(this) }
        }
    }

    fun stop() {
        wanted = null
        service?.stop()
        service?.shutdown() // frees the mic for command recognition
        service = null
        recognizer?.close()
        recognizer = null
    }

    fun release() {
        released = true
        stop()
        model?.close()
        model = null
    }

    override fun onResult(hypothesis: String?) {
        val phrase = wanted ?: return
        val json = JSONObject(hypothesis ?: return)
        if (json.optString("text") != phrase) return
        val words = json.optJSONArray("result") ?: return
        val confidence = (0 until words.length())
            .map { words.getJSONObject(it).optDouble("conf") }.average()
        if (confidence > 0.75) onWake() // raise to 0.85 if noise still triggers it
    }

    override fun onPartialResult(hypothesis: String?) = Unit
    override fun onFinalResult(hypothesis: String?) = Unit
    override fun onError(exception: Exception?) = stop()
    override fun onTimeout() = Unit
}
