package com.myassistant.app.ui

import android.content.Context
import android.net.Uri
import com.airbnb.lottie.LottieCompositionFactory
import java.io.ByteArrayOutputStream
import java.io.File

enum class CharacterPreset(val label: String, val rawName: String?) {
    ANIME("Animated Girl", null),
    ORB("Glowing Orb", "glowing_orb"),
    CYBER("Cyber Bot", "cyber_bot"),
    BUDDY("Minimal Buddy", "minimal_buddy"),
    CUSTOM("My uploaded character", null)
}

object CharacterConfig {
    private const val FILE_NAME = "custom_character.json"
    private const val MAX_BYTES = 5 * 1024 * 1024

    fun preset(id: String): CharacterPreset =
        CharacterPreset.entries.firstOrNull { it.name == id } ?: CharacterPreset.ORB

    fun customFile(context: Context) = File(context.filesDir, FILE_NAME)

    /** Returns 0 when the file is not in res/raw, so the built-in orb is drawn. */
    fun rawId(context: Context, preset: CharacterPreset): Int =
        preset.rawName?.let { context.resources.getIdentifier(it, "raw", context.packageName) } ?: 0

    /** Call off the main thread. Keeps the old file if the new one is invalid. */
    fun importCustom(context: Context, uri: Uri): Boolean = runCatching {
        val out = ByteArrayOutputStream()
        context.contentResolver.openInputStream(uri)!!.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                require(out.size() <= MAX_BYTES)
            }
        }
        val json = out.toString("UTF-8")
        requireNotNull(LottieCompositionFactory.fromJsonStringSync(json, null).value)
        customFile(context).writeText(json)
    }.isSuccess
}
