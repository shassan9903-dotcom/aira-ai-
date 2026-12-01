package com.aira.assistant

import android.os.Handler
import android.os.Looper

enum class Mode { IDLE, LISTENING, THINKING, SPEAKING }

/** Service aur screen ke beech live state. */
object AiraBus {
    private val h = Handler(Looper.getMainLooper())
    @Volatile var mode = Mode.IDLE
    @Volatile var running = false
    @Volatile var level = 0f          // awaz ki unchai (0..1), orb isse hilta hai
    @Volatile var heard = ""
    @Volatile var reply = ""
    var onChange: (() -> Unit)? = null

    fun set(m: Mode) { mode = m; ping() }
    fun setHeard(t: String) { heard = t; reply = ""; ping() }
    fun appendReply(s: String) { reply = if (reply.isBlank()) s else "$reply $s"; ping() }
    fun ping() { h.post { onChange?.invoke() } }
}
