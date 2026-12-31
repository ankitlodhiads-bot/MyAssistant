package com.myassistant.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airbnb.lottie.compose.*
import com.myassistant.app.core.PreferencesManager
import com.myassistant.app.voice.AssistantBus
import com.myassistant.app.voice.WakeWordService

enum class AssistantState { IDLE, LISTENING, THINKING, SPEAKING }

private val Indigo = Color(0xFF0B0A2A)

private fun colorsFor(state: AssistantState): Pair<Color, Color> = when (state) {
    AssistantState.IDLE -> Color(0xFF3B5BDB) to Color(0xFF5B3FA8)
    AssistantState.LISTENING -> Color(0xFF22D3EE) to Color(0xFF2563EB)
    AssistantState.THINKING -> Color(0xFFA78BFA) to Color(0xFF4338CA)
    AssistantState.SPEAKING -> Color(0xFF2DD4BF) to Color(0xFF8B5CF6)
}

@Composable
fun AssistantScreen(
    prefs: PreferencesManager,
    state: AssistantState,
    userText: String,
    assistantText: String,
    isOnline: Boolean,
    onMicClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val (a, b) = colorsFor(state)
    val context = LocalContext.current
    LaunchedEffect(Unit) { AssistantBus.muted(prefs.micMuted) }
    val muted by AssistantBus.muted.collectAsState()
    val main by animateColorAsState(a, tween(900), label = "main")
    val deep by animateColorAsState(b, tween(900), label = "deep")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Indigo, deep.copy(alpha = 0.55f).compositeOnIndigo(), Indigo)))
            .systemBarsPadding()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                prefs.aiName, color = Color.White, fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            val dot = if (isOnline) Color(0xFF4ADE80) else Color(0xFFFBBF24)
            Text(
                if (isOnline) "Online" else "Offline", color = dot, fontSize = 13.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(dot.copy(alpha = 0.15f))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
            IconButton(onClick = onSettingsClick) {
                Icon(Icons.Rounded.Settings, "Settings", tint = Color.White)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Character(prefs.character, state, main, deep)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp, max = 180.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (userText.isNotBlank()) Text(userText, color = Color.White.copy(alpha = 0.65f))
            Text(
                assistantText.ifBlank { "Tap the mic or say “${prefs.wakeWord}”." },
                color = Color.White, fontSize = 17.sp
            )
        }

        Text(
            state.name.lowercase().replaceFirstChar { it.uppercase() },
            color = main, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 14.dp)
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
        FilledIconButton(
            onClick = { WakeWordService.start(context, WakeWordService.ACTION_TOGGLE_MUTE) },
            modifier = Modifier.size(52.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (muted) Color(0xFFDC2626) else Color.White.copy(alpha = 0.15f)
            )
        ) {
            Icon(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Hearing,
                if (muted) "Unmute" else "Mute", tint = Color.White)
        }
        Box(
            Modifier
                .size(120.dp)
                .drawBehind { drawCircle(Brush.radialGradient(listOf(main.copy(alpha = 0.7f), Color.Transparent))) },
            contentAlignment = Alignment.Center
        ) {
            FilledIconButton(
                onClick = onMicClick,
                modifier = Modifier.size(76.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = main)
            ) {
                Icon(Icons.Rounded.Mic, "Speak", Modifier.size(36.dp), tint = Color.White)
            }
        }
        Spacer(Modifier.size(52.dp))
        }
    }
}

private fun Color.compositeOnIndigo() = Color(
    red = red * alpha + Indigo.red * (1 - alpha),
    green = green * alpha + Indigo.green * (1 - alpha),
    blue = blue * alpha + Indigo.blue * (1 - alpha)
)

@Composable
private fun Character(id: String, state: AssistantState, main: Color, deep: Color) {
    val context = LocalContext.current
    val preset = CharacterConfig.preset(id)
    if (preset == CharacterPreset.ANIME) {
        AnimatedGirl(state)
        return
    }
    val spec: LottieCompositionSpec? = remember(id) {
        if (preset == CharacterPreset.CUSTOM) {
            runCatching {
                LottieCompositionSpec.JsonString(CharacterConfig.customFile(context).readText())
            }.getOrNull()
        } else {
            CharacterConfig.rawId(context, preset).takeIf { it != 0 }
                ?.let { LottieCompositionSpec.RawRes(it) }
        }
    }

    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.9f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            tween(if (state == AssistantState.IDLE) 2400 else 700, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "scale"
    )

    Box(Modifier.fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = true), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            drawCircle(Brush.radialGradient(listOf(main.copy(alpha = 0.55f), Color.Transparent), radius = r * pulse), r * pulse)
        }
        val composition = spec?.let { rememberLottieComposition(it).value }
        if (composition != null) {
            val progress by animateLottieCompositionAsState(
                composition,
                iterations = LottieConstants.IterateForever,
                speed = if (state == AssistantState.IDLE) 0.7f else 1.4f
            )
            LottieAnimation(composition, { progress }, Modifier.fillMaxSize(0.75f))
        } else {
            Canvas(Modifier.fillMaxSize(0.55f)) {
                val r = size.minDimension / 2 * pulse
                drawCircle(Brush.radialGradient(listOf(Color.White, main, deep), radius = r), r)
            }
        }
    }
}
