package com.myassistant.app.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.myassistant.app.MainActivity
import com.myassistant.app.core.GeminiService
import com.myassistant.app.core.PreferencesManager
import com.myassistant.app.ui.AssistantState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object AssistantBus {
    private val mState = MutableStateFlow(AssistantState.IDLE)
    private val mUser = MutableStateFlow("")
    private val mReply = MutableStateFlow("")
    val state = mState.asStateFlow()
    val userText = mUser.asStateFlow()
    val assistantText = mReply.asStateFlow()

    internal fun state(value: AssistantState) { mState.value = value }
    internal fun user(value: String) { mUser.value = value }
    internal fun reply(value: String) { mReply.value = value }
}

class WakeWordService : Service(), VoiceManager.Callbacks {

    private enum class Mode { WAKE, COMMAND, BUSY }

    private var mode: Mode? = null
    private var failures = 0
    private var job: Job? = null
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefs: PreferencesManager
    private lateinit var voice: VoiceManager
    private lateinit var brain: GeminiService

    // Some recognizers go silent without reporting an error
    private val watchdog = Runnable { onError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) }
    private val relisten = Runnable { listen() }

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesManager(this)
        voice = VoiceManager(this, this)
        brain = GeminiService(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs.wakeWordEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_LISTEN_NOW -> startCommand()
            ACTION_START_WAKE -> if (mode == null) startWake()
        }
        // Android 14 forbids restarting a microphone service from the background
        return START_NOT_STICKY
    }

    private fun goForeground(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Assistant listening", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, 1, notification(), type)
    }.isSuccess

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("${prefs.aiName} is ready")
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
    }

    private fun startWake() {
        mode = Mode.WAKE
        AssistantBus.state(AssistantState.IDLE)
        schedule(300)
    }

    private fun startCommand() {
        job?.cancel()
        voice.stopSpeaking()
        voice.stopListening()
        mode = Mode.COMMAND
        AssistantBus.state(AssistantState.LISTENING)
        AssistantBus.user("")
        AssistantBus.reply("Listening…")
        voice.chime()
        schedule(350) // so the mic does not hear the chime
    }

    private fun schedule(delayMs: Long) {
        main.removeCallbacks(watchdog)
        main.removeCallbacks(relisten)
        main.postDelayed(relisten, delayMs)
    }

    private fun listen() {
        main.postDelayed(watchdog, 15_000)
        voice.listen()
    }

    private fun resume() {
        if (prefs.wakeWordEnabled) startWake() else {
            AssistantBus.state(AssistantState.IDLE)
            stopSelf()
        }
    }

    private fun clean(text: String) = text.lowercase()
        .replace(Regex("([,!?\"']|\\.(?!\\d)|\\s)+"), " ").trim()

    /** Text after the wake word, or null if the wake word was not said. */
    private fun afterWake(text: String): String? {
        val heard = " ${clean(text)} "
        val wake = " ${clean(prefs.wakeWord)} "
        val at = heard.indexOf(wake)
        return if (at < 0) null else heard.substring(at + wake.length).trim()
    }

    override fun onListening() {
        if (mode == Mode.COMMAND) AssistantBus.state(AssistantState.LISTENING)
    }

    override fun onPartial(text: String) {
        if (mode == Mode.COMMAND) AssistantBus.user(text)
        else if (afterWake(text) != null) AssistantBus.state(AssistantState.LISTENING)
    }

    override fun onResult(alternatives: List<String>) {
        main.removeCallbacks(watchdog)
        failures = 0
        when (mode) {
            Mode.WAKE -> {
                val rest = alternatives.firstNotNullOfOrNull { afterWake(it) }
                when {
                    rest == null -> startWake()
                    rest.isEmpty() -> startCommand()
                    else -> {
                        voice.chime()
                        process(rest)
                    }
                }
            }
            Mode.COMMAND -> alternatives.firstOrNull()?.let { process(it) } ?: resume()
            else -> Unit
        }
    }

    private fun process(command: String) {
        mode = Mode.BUSY
        voice.stopListening()
        AssistantBus.user(command)
        AssistantBus.reply("")
        AssistantBus.state(AssistantState.THINKING)
        job = scope.launch {
            val answer = try {
                brain.respond(command)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Sorry, that didn't work."
            }
            AssistantBus.reply(answer)
            AssistantBus.state(AssistantState.SPEAKING)
            voice.speak(answer)
        }
    }

    override fun onSpeakingDone() {
        resume()
    }

    override fun onError(code: Int) {
        main.removeCallbacks(watchdog)
        voice.stopListening()
        val quiet = code == SpeechRecognizer.ERROR_NO_MATCH ||
            code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            AssistantBus.reply("Microphone permission is missing.")
            stopSelf()
        } else if (mode == Mode.COMMAND) {
            AssistantBus.reply(
                if (quiet) "I didn't catch that."
                else "Speech recognition failed (error $code). Check your connection or offline speech pack."
            )
            resume()
        } else if (mode == Mode.WAKE) {
            failures = if (quiet) 0 else failures + 1
            schedule(if (quiet) 400L else (1500L * failures).coerceAtMost(15_000L))
        }
    }

    override fun onDestroy() {
        scope.cancel()
        main.removeCallbacksAndMessages(null)
        voice.release()
        AssistantBus.state(AssistantState.IDLE)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_WAKE = "com.myassistant.app.START_WAKE"
        const val ACTION_LISTEN_NOW = "com.myassistant.app.LISTEN_NOW"
        private const val ACTION_STOP = "com.myassistant.app.STOP"
        private const val CHANNEL = "assistant"

        fun start(context: Context, action: String) {
            ContextCompat.startForegroundService(
                context, Intent(context, WakeWordService::class.java).setAction(action)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }
    }
}
