package com.myassistant.app.core

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import java.util.Calendar

class LocalCommandRouter(private val context: Context) {
    private val bridge = DeviceBridge(context)
    private val audio = context.getSystemService(AudioManager::class.java)

    /** Returns null when the text is not a device command. */
    suspend fun handle(raw: String): String? {
        val t = raw.lowercase().replace(Regex("\\ba\\.? ?m\\b\\.?"), "am")
            .replace(Regex("\\bp\\.? ?m\\b\\.?"), "pm").replace(",", "").trim().trimEnd('.', '?', '!')
        val short = t.split(" ").size <= 7
        val off = has(t, "off|band|bandh|bujhao")
        val on = has(t, "on|chalu|jalao|chala")

        if (has(t, "pc|computer|laptop")) pc(t)?.let { return it }
        if (short) system(t)?.let { return it }
        if (short && has(t, "torch|flash ?light") && (on || off)) return torch(!off)
        if (short && (on || off)) {
            if (has(t, "fan|pankha")) return bridge.relay("fan", !off)
            if (has(t, "lights?|batti")) return bridge.relay("light", !off)
        }
        if (has(t, "study mode")) return studyMode()
        if (has(t, "timer|remind me")) timer(t)?.let { return it }
        if (has(t, "alarm|remind me|jagao")) alarm(t)?.let { return it }
        message(t)?.let { return it }

        val call = Regex("^(?:please )?(?:call|phone|dial) (.+)$").find(t)
            ?: Regex("^(.+?) ko (?:call|phone) (?:karo|lagao|kar do|laga do)$").find(t)
        if (call != null) return call(call.groupValues[1])

        if (short && has(t, "volume|mute|unmute|awaaz")) return volume(t)
        if (short && has(t, "brightness")) {
            val level = when {
                has(t, "max|full") -> 255
                has(t, "down|low|lower|kam|decrease") -> 40
                else -> 180
            }
            return brightness(level)
        }
        if (short && has(t, "wi ?fi")) return panel(
            if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS,
            "Wi-Fi"
        )
        if (short && has(t, "bluetooth")) return panel(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth")

        val open = Regex("^(?:please )?(?:open|launch) (.+)$").find(t)
            ?: Regex("^(.+?) (?:kholo|khol do|open karo)$").find(t)
        if (open != null) {
            val name = open.groupValues[1]
            return if (name == "settings") panel(Settings.ACTION_SETTINGS, "settings") else openApp(name)
        }
        return null
    }

    private fun system(t: String): String? {
        val action = when {
            has(t, "go home|home screen") -> AccessibilityService.GLOBAL_ACTION_HOME
            has(t, "go back|peeche jao") -> AccessibilityService.GLOBAL_ACTION_BACK
            has(t, "recent apps") -> AccessibilityService.GLOBAL_ACTION_RECENTS
            has(t, "notifications?") -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            has(t, "screenshot") && Build.VERSION.SDK_INT >= 28 -> AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT
            has(t, "lock (?:the |my )?(?:phone|screen)|phone lock") && Build.VERSION.SDK_INT >= 28 ->
                AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN
            else -> return null
        }
        val service = AssistantAccessibilityService.instance
            ?: return "Turn on accessibility in my permission settings first."
        return if (service.performGlobalAction(action)) "Done." else "I couldn't do that."
    }

    private fun has(text: String, words: String) = Regex("\\b(?:$words)\\b").containsMatchIn(text)

    private fun allowed(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun launch(intent: Intent, success: String): String {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        val visible = info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        if (!visible && !Settings.canDrawOverlays(context)) {
            return "Allow display over other apps in my settings first."
        }
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            success
        }.getOrDefault("No app on this phone can do that.")
    }

    private fun panel(action: String, name: String) = launch(Intent(action), "Opening $name.")

    private suspend fun pc(t: String): String? {
        if (has(t, "lock")) return bridge.pc("lock")
        if (has(t, "sleep")) return bridge.pc("sleep")
        if (has(t, "next")) return bridge.pc("media/next")
        if (has(t, "previous")) return bridge.pc("media/previous")
        if (has(t, "play|pause")) return bridge.pc("media/playpause")
        val app = Regex("(?:open|launch) (\\w+)|(\\w+) (?:kholo|khol do)").find(t) ?: return null
        return bridge.pc("open/" + app.groupValues.drop(1).first { it.isNotEmpty() })
    }

    private fun torch(on: Boolean): String = runCatching {
        val manager = context.getSystemService(CameraManager::class.java)
        val id = manager.cameraIdList.first {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        manager.setTorchMode(id, on)
        if (on) "Flashlight on." else "Flashlight off."
    }.getOrDefault("I couldn't use the flashlight.")

    private fun timer(t: String): String? {
        val m = Regex("(\\d+) ?(second|sec|minute|min|hour|ghant)").find(t) ?: return null
        val unit = m.groupValues[2]
        val factor = when {
            unit.startsWith("s") -> 1
            unit.startsWith("m") -> 60
            else -> 3600
        }
        val seconds = (m.groupValues[1].toLongOrNull() ?: return null) * factor
        if (seconds !in 1..86400) return "Timers can be up to 24 hours."
        val label = Regex("remind me to (.+?) (?:in|after) ").find(t)?.groupValues?.get(1) ?: "Timer"
        return launch(
            Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds.toInt())
                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
            "Timer set for ${m.groupValues[1]} $unit."
        )
    }

    private fun alarm(t: String): String? {
        val m = Regex("\\b(\\d{1,2})(?:[: .]?(\\d{2}))?\\b").find(t) ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        if (hour > 23 || minute > 59) return null
        val am = has(t, "am|subah|morning") || (has(t, "raat") && (hour == 12 || hour <= 4))
        val pm = !am && has(t, "pm|shaam|evening|raat|night|dopahar|afternoon|tonight")
        if (am) hour %= 12
        else if (pm) hour = hour % 12 + 12
        else if (hour in 1..12) {
            // No am or pm given: use whichever comes next
            val now = Calendar.getInstance()
            val current = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            hour = listOf(hour % 12, hour % 12 + 12)
                .minByOrNull { (it * 60 + minute - current + 1439) % 1440 }!!
        }
        val label = Regex("remind me to (.+?) at ").find(t)?.groupValues?.get(1) ?: "Alarm"
        return launch(
            Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
            "Alarm set for %02d:%02d.".format(hour, minute)
        )
    }

    private fun number(who: String): String? {
        val digits = who.replace(Regex("[ -]"), "")
        if (digits.matches(Regex("\\+?\\d{3,15}"))) return digits
        if (!allowed(Manifest.permission.READ_CONTACTS)) return null
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(who))
        return context.contentResolver.query(uri, arrayOf(Phone.NUMBER), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }

    private fun call(who: String): String {
        val number = number(who) ?: return "I couldn't find $who. Check the contacts permission too."
        val direct = allowed(Manifest.permission.CALL_PHONE) && number.length > 4
        val action = if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return launch(Intent(action, Uri.fromParts("tel", number, null)), "Calling $who.")
    }

    private fun message(t: String): String? {
        val english = Regex("^(?:send (?:a )?)?(whatsapp|sms|message|text)(?: message)?(?: to)? (.+?) (?:saying|that|ki) (.+)$").find(t)
        val hindi = Regex("^(.+?) ko (whatsapp|message|sms)(?: bhejo| karo| kar do)? (?:ki|that) (.+)$").find(t)
        val (app, who, body) = english?.destructured?.let { (a, w, b) -> Triple(a, w, b) }
            ?: hindi?.destructured?.let { (w, a, b) -> Triple(a, w, b) }
            ?: return null
        var number = number(who) ?: return "I couldn't find $who in your contacts."
        val intent = if (app == "whatsapp") {
            number = number.filter { it.isDigit() }.trimStart('0')
            if (number.length == 10) number = "91$number" // assumes an Indian number
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=${Uri.encode(body)}"))
                .setPackage("com.whatsapp")
        } else {
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", body)
        }
        return launch(intent, "Message to $who is ready. Tap send.")
    }

    private fun volume(t: String): String {
        val (direction, reply) = when {
            has(t, "unmute") -> AudioManager.ADJUST_UNMUTE to "Unmuted."
            has(t, "mute") -> AudioManager.ADJUST_MUTE to "Media muted."
            has(t, "down|low|lower|kam|decrease") -> AudioManager.ADJUST_LOWER to "Volume down."
            else -> AudioManager.ADJUST_RAISE to "Volume up."
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return reply
    }

    private fun brightness(level: Int): String {
        if (!Settings.System.canWrite(context)) return "Allow brightness control in my settings first."
        val resolver = context.contentResolver
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, level)
        return "Brightness adjusted."
    }

    private fun studyMode(): String {
        val dimmed = brightness(40).startsWith("Brightness")
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        // Low, not muted, so spoken replies can still be heard
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 8, 0)
        val notes = listOf("keep notes", "samsung notes", "onenote", "notes")
            .firstNotNullOfOrNull { findApp(it) }
        val opened = if (notes != null) launch(notes, "Notes opened.") else "No notes app found."
        val screen = if (dimmed) "screen dimmed" else "brightness needs permission"
        return "Study mode: $screen, media paused. $opened"
    }

    private fun findApp(name: String): Intent? {
        val pm = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(query, 0)
            .map { it.loadLabel(pm).toString().lowercase() to it.activityInfo.packageName }
        val match = apps.firstOrNull { it.first == name }
            ?: apps.firstOrNull { it.first.startsWith(name) }
            ?: apps.firstOrNull { it.first.contains(name) }
        return match?.let { pm.getLaunchIntentForPackage(it.second) }
    }

    private fun openApp(name: String): String {
        val intent = findApp(name) ?: return "I couldn't find an app called $name."
        return launch(intent, "Opening $name.")
    }
}
