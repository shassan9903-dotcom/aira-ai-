package com.aira.assistant

import android.content.Context
import org.json.JSONObject

/**
 * Aam chhote hukm bina Claude/internet ke foran chalte hain (kuch milliseconds me).
 * "" = kaam ho gaya, khamoshi se. null = Reflex nahi samjha, Claude ko do.
 */
object Reflex {
    private val DOWN = Regex("^(next|next video|scroll|scroll down|scroll karo|agla|agli|agla video|agli video|neeche|neeche karo|اگلا|اگلی|اگلی ویڈیو|اگلا ویڈیو|نیچے)$")
    private val UP = Regex("^(previous|previous video|scroll up|pichla|pichli|pichla video|pichli video|upar|اوپر|پچھلا|پچھلی|پچھلی ویڈیو)$")
    private val BACK = Regex("^(back|go back|wapas|wapis|peeche|peeche jao|واپس|پیچھے)$")
    private val HOME = Regex("^(home|go home|home par jao|ہوم)$")
    private val TORCH_OFF = Regex(".*(torch|flashlight|ٹارچ).*(off|band|bujhao|بند).*|.*(off|band|bujhao).*(torch|flashlight).*")
    private val TORCH_ON = Regex(".*(torch|flashlight|ٹارچ).*(on|chalao|jalao|kholo|آن).*|.*(on|chalao|jalao).*(torch|flashlight).*")
    private val VOL_UP = Regex(".*(volume|awaz|آواز).*(up|zyada|barha|tez|badhao|بڑھا).*")
    private val VOL_DOWN = Regex(".*(volume|awaz|آواز).*(down|kam|ghata|dheemi|کم).*")
    private val OPEN1 = Regex("^open\\s+(.+)$")
    private val OPEN2 = Regex("^(.+?)\\s+(kholo|khol do|khol dein|open karo|open kar do|open|کھولو|کھول دو)$")

    suspend fun tryRun(ctx: Context, raw: String): String? {
        val t = raw.lowercase().trim().trimEnd('.', '!', '؟', '?', '۔').trim()
        suspend fun go(name: String, vararg kv: Pair<String, Any>): String {
            val o = JSONObject(); kv.forEach { o.put(it.first, it.second) }
            Actions.run(ctx, name, o, settle = false)
            return ""
        }
        return when {
            DOWN.matches(t) -> go("scroll", "direction" to "down")
            UP.matches(t) -> go("scroll", "direction" to "up")
            BACK.matches(t) -> go("system_action", "name" to "back")
            HOME.matches(t) -> go("system_action", "name" to "home")
            TORCH_OFF.matches(t) -> go("flashlight", "on" to false)
            TORCH_ON.matches(t) -> go("flashlight", "on" to true)
            VOL_UP.matches(t) -> go("volume", "direction" to "up")
            VOL_DOWN.matches(t) -> go("volume", "direction" to "down")
            else -> {
                val name = OPEN1.find(t)?.groupValues?.get(1) ?: OPEN2.find(t)?.groupValues?.get(1)
                if (name == null || name.split(" ").size > 3) return null
                val r = Actions.run(ctx, "open_app", JSONObject().put("name", name), settle = false)
                if (r.contains("nahi")) null else ""
            }
        }
    }
}
