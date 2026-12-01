package com.aira.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.SmsManager
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Claude (ya Reflex) ke tools yahan asal kaam me badalte hain. */
object Actions {
    suspend fun run(ctx: Context, name: String, a: JSONObject, settle: Boolean = true): String {
        val acc = AiraAccessibility.instance
        val starter: Context = acc ?: ctx
        val noAcc = "Accessibility service ON nahi hai. Settings me Aira ko ON karein."
        val result = when (name) {
            "open_app" -> acc?.openApp(a.getString("name")) ?: noAcc
            "read_screen" -> acc?.readScreen() ?: noAcc
            "tap_text" -> acc?.tapText(a.getString("text")) ?: noAcc
            "tap_screen" -> acc?.tapAt(a.getDouble("x"), a.getDouble("y"), a.optBoolean("double")) ?: noAcc
            "type_text" -> acc?.typeText(a.getString("text"), a.optBoolean("submit")) ?: noAcc
            "scroll" -> acc?.scroll(a.getString("direction")) ?: noAcc
            "system_action" -> acc?.system(a.getString("name")) ?: noAcc
            "call_contact" -> call(starter, ctx, a.getString("who"))
            "send_sms" -> sms(ctx, a.getString("who"), a.getString("text"))
            "whatsapp_send" -> whatsapp(starter, ctx, a.getString("who"), a.getString("text"))
            "answer_call" -> answer(ctx)
            "end_call" -> endCall(ctx)
            "set_alarm" -> alarm(starter, a)
            "set_timer" -> timer(starter, a.getInt("seconds"))
            "flashlight" -> torch(ctx, a.getBoolean("on"))
            "volume" -> volume(ctx, a)
            "open_url" -> view(starter, Uri.parse(a.getString("url")))
            "navigate" -> view(starter, Uri.parse("geo:0,0?q=" + Uri.encode(a.getString("place"))))
            "battery_status" -> battery(ctx)
            "get_location" -> location(ctx)
            "read_notifications" -> AiraNotifications.recent()
            "remember" -> { Memory.put(ctx, a.getString("key"), a.getString("value")); "Yaad kar liya" }
            else -> "Ye tool maujood nahi: $name"
        }
        if (settle) delay(1300) // screen badalne ka intezar
        return result
    }

    // ---- contacts / calls / sms ----
    private fun lookup(ctx: Context, name: String): String? {
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$name%"), null
        )?.use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    private fun numberFor(ctx: Context, who: String): String? =
        if (who.any { it.isDigit() } && who.none { it.isLetter() }) who else lookup(ctx, who)

    private fun call(starter: Context, ctx: Context, who: String): String {
        val n = numberFor(ctx, who) ?: return "Contact nahi mila: $who"
        starter.startActivity(
            Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(n))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return "Call ho rahi hai: $n"
    }

    @Suppress("DEPRECATION")
    private fun sms(ctx: Context, who: String, text: String): String {
        val n = numberFor(ctx, who) ?: return "Contact nahi mila: $who"
        SmsManager.getDefault().sendTextMessage(n, null, text, null, null)
        return "SMS bhej diya"
    }

    /** wa.me link se chat kholti hai (text pehle se likha hota hai) phir Send dabati hai. Pakistan code 92 maan leti hai. */
    private suspend fun whatsapp(starter: Context, ctx: Context, who: String, text: String): String {
        val raw = numberFor(ctx, who) ?: return "Contact nahi mila: $who"
        var n = raw.filter { it.isDigit() || it == '+' }
        n = when {
            n.startsWith("+") -> n.substring(1)
            n.startsWith("00") -> n.substring(2)
            n.startsWith("0") -> "92" + n.substring(1)
            else -> n
        }
        val uri = Uri.parse("https://wa.me/$n?text=" + Uri.encode(text))
        try {
            starter.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.whatsapp").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            starter.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        delay(2500)
        val r = AiraAccessibility.instance?.tapText("Send")
        return if (r?.contains("dab gaya") == true) "WhatsApp message bhej diya"
        else "WhatsApp chat khul gayi magar Send nahi dab saka"
    }

    private fun answer(ctx: Context): String = try {
        (ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).acceptRingingCall(); "Call utha li"
    } catch (e: SecurityException) { "Phone permission nahi mili" }

    private fun endCall(ctx: Context): String = try {
        if (Build.VERSION.SDK_INT >= 28) {
            (ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).endCall(); "Call band kar di"
        } else "Is Android par call band nahi ho sakti"
    } catch (e: SecurityException) { "Phone permission nahi mili" }

    // ---- device ----
    private fun view(starter: Context, uri: Uri): String {
        starter.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Khol diya"
    }

    private fun alarm(starter: Context, a: JSONObject): String {
        starter.startActivity(
            Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, a.getInt("hour"))
                .putExtra(AlarmClock.EXTRA_MINUTES, a.optInt("minute", 0))
                .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "Aira"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return "Alarm laga diya"
    }

    private fun timer(starter: Context, sec: Int): String {
        starter.startActivity(
            Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, sec)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return "Timer laga diya"
    }

    private fun torch(ctx: Context, on: Boolean): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "Flash nahi mila"
        cm.setTorchMode(id, on)
        return if (on) "Torch on" else "Torch off"
    }

    private fun volume(ctx: Context, a: JSONObject): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (a.has("level")) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, a.getInt("level").coerceIn(0, 100) * max / 100, 0)
        } else {
            val dir = if (a.optString("direction") == "down") AudioManager.ADJUST_LOWER else AudioManager.ADJUST_RAISE
            repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0) }
        }
        return "Volume ab ${am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max} percent"
    }

    private fun battery(ctx: Context): String {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        return "Battery ${lvl * 100 / scale} percent, " + if (charging) "charge ho rahi hai" else "charge nahi ho rahi"
    }

    private fun location(ctx: Context): String {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return "Location permission nahi mili"
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc = lm.getProviders(true).mapNotNull {
            try { lm.getLastKnownLocation(it) } catch (_: SecurityException) { null }
        }.maxByOrNull { it.time } ?: return "Location nahi mili, GPS on karein"
        return "latitude=${loc.latitude}, longitude=${loc.longitude}"
    }
}
