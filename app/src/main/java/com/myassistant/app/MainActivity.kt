package com.myassistant.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.myassistant.app.core.PreferencesManager
import com.myassistant.app.ui.AssistantScreen
import com.myassistant.app.ui.SettingsScreen
import com.myassistant.app.voice.AssistantBus
import com.myassistant.app.voice.WakeWordService

class MainActivity : ComponentActivity() {

    private lateinit var prefs: PreferencesManager
    private var listenAfterGrant = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasMic()) {
                if (prefs.wakeWordEnabled) startAssistant(WakeWordService.ACTION_START_WAKE)
                if (listenAfterGrant) startAssistant(WakeWordService.ACTION_LISTEN_NOW)
            } else {
                Toast.makeText(this, "Microphone permission is required", Toast.LENGTH_LONG).show()
            }
            listenAfterGrant = false
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = PreferencesManager(this)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var showSettings by rememberSaveable { mutableStateOf(false) }
                val state by AssistantBus.state.collectAsState()
                val userText by AssistantBus.userText.collectAsState()
                val assistantText by AssistantBus.assistantText.collectAsState()
                val isOnline = rememberIsOnline()

                val closeSettings = {
                    showSettings = false
                    applyWakeSetting()
                }

                if (showSettings) {
                    BackHandler(onBack = closeSettings)
                    SettingsScreen(prefs = prefs, onBack = closeSettings)
                } else {
                    AssistantScreen(
                        prefs = prefs,
                        state = state,
                        userText = userText,
                        assistantText = assistantText,
                        isOnline = isOnline,
                        onMicClick = ::onMicClick,
                        onSettingsClick = { showSettings = true }
                    )
                }
            }
        }

        if (!hasMic()) requestPermissions()
    }

    override fun onStart() {
        super.onStart()
        AssistantBus.visible.value = true
    }

    override fun onStop() {
        AssistantBus.visible.value = false
        super.onStop()
    }

    private fun keepRunning() =
        prefs.wakeWordEnabled || android.provider.Settings.canDrawOverlays(this)

    // Android 14+ only allows a microphone service to start while the app is visible
    override fun onResume() {
        super.onResume()
        if (keepRunning() && hasMic()) startAssistant(WakeWordService.ACTION_START_WAKE)
    }

    private fun onMicClick() {
        if (hasMic()) {
            startAssistant(WakeWordService.ACTION_LISTEN_NOW)
        } else {
            listenAfterGrant = true
            requestPermissions()
        }
    }

    private fun applyWakeSetting() {
        if (keepRunning()) {
            if (hasMic()) startAssistant(WakeWordService.ACTION_START_WAKE)
            else requestPermissions()
        } else {
            WakeWordService.stop(this)
        }
    }

    private fun startAssistant(action: String) = WakeWordService.start(this, action)

    private fun hasMic() = ContextCompat.checkSelfPermission(
        this, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    private fun requestPermissions() {
        val wanted = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.CALL_PHONE
        )
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        permissionLauncher.launch(wanted.toTypedArray())
    }
}

@Composable
private fun rememberIsOnline(): Boolean {
    val context = LocalContext.current
    val manager = remember {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }
    var online by remember { mutableStateOf(false) }

    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }

            override fun onLost(network: Network) {
                online = false
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return online
}
