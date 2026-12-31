package com.myassistant.app.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Use from the main thread only. */
class VoiceManager(private val context: Context, private val callbacks: Callbacks) {

    interface Callbacks {
        fun onListening()
        fun onPartial(text: String)
        fun onResult(alternatives: List<String>)
        fun onSpeakingDone()
        fun onError(code: Int)
    }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var session = 0
    private var utterance = 0
    private var ttsReady = false
    private var ttsFailed = false
    private var pendingSpeech: String? = null
    private val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull()
    private lateinit var tts: TextToSpeech

    init {
        tts = TextToSpeech(context) { status ->
            main.post {
                ttsReady = status == TextToSpeech.SUCCESS
                ttsFailed = !ttsReady
                if (ttsReady) setUpTts()
                pendingSpeech?.let { pendingSpeech = null; speak(it) }
            }
        }
    }

    private fun setUpTts() {
        tts.setSpeechRate(1.08f)
        tts.setPitch(1.02f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finished(utteranceId)

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finished(utteranceId)
        })
    }

    private fun finished(id: String?) {
        main.post { if (id == utterance.toString()) callbacks.onSpeakingDone() }
    }

    fun listen() {
        stopListening()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            callbacks.onError(SpeechRecognizer.ERROR_CLIENT)
            return
        }
        val current = ++session
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                private fun live() = current == session

                override fun onReadyForSpeech(params: Bundle?) {
                    if (live()) callbacks.onListening()
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (live()) texts(partialResults).firstOrNull()?.let(callbacks::onPartial)
                }

                override fun onResults(results: Bundle?) {
                    if (live()) callbacks.onResult(texts(results))
                }

                override fun onError(error: Int) {
                    if (live()) callbacks.onError(error)
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    // Indian English returns Hinglish in Latin letters
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !isOnline())
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            )
        }
    }

    private fun texts(bundle: Bundle?): List<String> =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.filter { it.isNotBlank() }.orEmpty()

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    fun stopListening() {
        session++
        recognizer?.destroy()
        recognizer = null
    }

    fun speak(text: String) {
        stopListening()
        if (ttsFailed) {
            main.post { callbacks.onSpeakingDone() }
            return
        }
        if (!ttsReady) {
            pendingSpeech = text
            return
        }
        val hindi = text.any { it in '\u0900'..'\u097F' }
        tts.language = Locale(if (hindi) "hi" else "en", "IN")
        val id = (++utterance).toString()
        val spoken = text.take(TextToSpeech.getMaxSpeechInputLength() - 1)
        if (tts.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.ERROR) {
            main.post { callbacks.onSpeakingDone() }
        }
    }

    fun stopSpeaking() {
        utterance++
        pendingSpeech = null
        tts.stop()
    }

    fun chime() {
        tone?.startTone(ToneGenerator.TONE_PROP_ACK, 150)
    }

    fun release() {
        stopListening()
        stopSpeaking()
        tts.shutdown()
        tone?.release()
        main.removeCallbacksAndMessages(null)
    }
}
