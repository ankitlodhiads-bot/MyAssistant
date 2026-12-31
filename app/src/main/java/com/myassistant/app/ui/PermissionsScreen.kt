package com.myassistant.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.myassistant.app.core.AssistantAccessibilityService

@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val activity = context as ComponentActivity
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    BackHandler(onBack = onBack)

    fun open(action: String, ofThisApp: Boolean = true) {
        val intent = Intent(action)
        if (ofThisApp) intent.data = Uri.parse("package:${context.packageName}")
        runCatching { context.startActivity(intent) }
    }
    fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    Surface(Modifier.fillMaxSize(), color = Color(0xFF0B0A2A), contentColor = Color.White) {
        Column(
            Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("Permissions", fontSize = 22.sp)
            key(tick) {
                @Composable
                fun row(name: String, granted: Boolean, grant: () -> Unit) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        OutlinedButton(onClick = grant) { Text(if (granted) "On ✓" else "Allow") }
                    }
                }
                val runtime = buildList {
                    add("Microphone" to Manifest.permission.RECORD_AUDIO)
                    add("Contacts" to Manifest.permission.READ_CONTACTS)
                    add("Phone calls" to Manifest.permission.CALL_PHONE)
                    if (Build.VERSION.SDK_INT >= 33) add("Notifications" to Manifest.permission.POST_NOTIFICATIONS)
                }
                runtime.forEach { (name, p) -> row(name, has(p)) { ask.launch(p) } }
                row("Display over other apps", Settings.canDrawOverlays(context)) {
                    open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                }
                row("Change system settings", Settings.System.canWrite(context)) {
                    open(Settings.ACTION_MANAGE_WRITE_SETTINGS)
                }
                row("Accessibility", AssistantAccessibilityService.instance != null) {
                    open(Settings.ACTION_ACCESSIBILITY_SETTINGS, false)
                }
                if (Build.VERSION.SDK_INT >= 30) row("All files", Environment.isExternalStorageManager()) {
                    open(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                }
                val power = context.getSystemService(PowerManager::class.java)
                row("No battery limit", power.isIgnoringBatteryOptimizations(context.packageName)) {
                    open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, false)
                }
                OutlinedButton(onClick = { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }) {
                    Text("Open app info")
                }
            }
        }
    }
}
