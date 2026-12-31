package com.myassistant.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myassistant.app.BuildConfig
import com.myassistant.app.core.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(prefs: PreferencesManager, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var wakeOn by remember { mutableStateOf(prefs.wakeWordEnabled) }
    var character by remember { mutableStateOf(prefs.character) }

    var showPermissions by remember { mutableStateOf(false) }
    if (showPermissions) {
        PermissionsScreen { showPermissions = false }
        return
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { CharacterConfig.importCustom(context, uri) }
            if (ok) {
                character = CharacterPreset.CUSTOM.name
                prefs.character = character
            }
            val message = if (ok) "Character applied"
            else "Couldn't load it. Pick a Lottie .json file under 5 MB."
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    fun openSystem(action: String) {
        context.startActivity(Intent(action, Uri.parse("package:${context.packageName}")))
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF0B0A2A), contentColor = Color.White) {
        Column(
            Modifier
                .systemBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                }
                Text("Settings", fontSize = 22.sp)
            }

            Field("Assistant name", prefs.aiName) { prefs.aiName = it }
            Field("Wake word", prefs.wakeWord) { prefs.wakeWord = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Listen for wake word in background", Modifier.weight(1f))
                Switch(checked = wakeOn, onCheckedChange = {
                    wakeOn = it
                    prefs.wakeWordEnabled = it
                })
            }

            Text("Gemini AI", fontSize = 18.sp)
            SecretField(
                label = "Gemini API key",
                initial = prefs.geminiApiKey,
                placeholder = if (BuildConfig.GEMINI_API_KEY.isNotBlank()) {
                    "Using build-time key (optional override)"
                } else {
                    "Paste key from Google AI Studio"
                },
                onChange = { prefs.geminiApiKey = it }
            )

            Text("Character", fontSize = 18.sp)
            CharacterPreset.entries
                .filter { it != CharacterPreset.CUSTOM || CharacterConfig.customFile(context).exists() }
                .forEach { preset ->
                    val select = {
                        character = preset.name
                        prefs.character = preset.name
                    }
                    Row(
                        Modifier.fillMaxWidth().selectable(character == preset.name, onClick = select),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = character == preset.name, onClick = select)
                        Text(preset.label)
                    }
                }
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                Text("Upload Lottie .json")
            }

            Text("Smart home and PC", fontSize = 18.sp)
            Field("ESP address (http://192.168.x.x)", prefs.espUrl) { prefs.espUrl = it }
            Field("PC address (http://192.168.x.x:5000)", prefs.pcUrl) { prefs.pcUrl = it }
            Field("PC secret token", prefs.pcToken) { prefs.pcToken = it }

            Text("Phone access", fontSize = 18.sp)
            Button(onClick = { showPermissions = true }) { Text("All permissions") }
            OutlinedButton(onClick = { openSystem(Settings.ACTION_MANAGE_OVERLAY_PERMISSION) }) {
                Text("Allow display over other apps")
            }
            OutlinedButton(onClick = { openSystem(Settings.ACTION_MANAGE_WRITE_SETTINGS) }) {
                Text("Allow brightness control")
            }
        }
    }
}

@Composable
private fun Field(label: String, initial: String, onChange: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            onChange(it)
        },
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SecretField(
    label: String,
    initial: String,
    placeholder: String,
    onChange: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = {
            value = it
            onChange(it)
        },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide key" else "Show key"
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
