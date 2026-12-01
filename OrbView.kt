package com.aira.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Sone jaisa chamakta orb: sunte waqt awaz par, sochte/bolte waqt apne andaaz me hilta hai. */
class OrbView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var smooth = 0f

    init {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600; repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val base = min(width, height) * 0.24f
        val mode = AiraBus.mode
        val target = when (mode) {
            Mode.LISTENING -> 0.10f + AiraBus.level * 0.30f
            Mode.THINKING -> 0.10f
            Mode.SPEAKING -> 0.20f
            Mode.IDLE -> if (AiraBus.running) 0.04f else 0.0f
        }
        smooth += (target - smooth) * 0.12f
        val mid = when (mode) {
            Mode.THINKING -> 0xFFF3E2A9.toInt()
            Mode.SPEAKING -> 0xFFFFD84D.toInt()
            else -> 0xFFD4AF37.toInt()
        }
        val dim = if (!AiraBus.running) 0.45f else 1f

        for (k in 0 until 3) {
            val t = (phase + k / 3f) % 1f
            val r = base * (1.05f + t * (0.55f + smooth * 2.2f))
            p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 3f
            p.color = mid; p.alpha = ((1f - t) * 110 * dim).toInt()
            c.drawCircle(cx, cy, r, p)
        }
        val speed = if (mode == Mode.THINKING) 3f else 2f
        val rr = base * (1f + smooth * (0.6f + 0.4f * sin(phase * 2f * PI.toFloat() * speed)))
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(
            cx - rr * 0.3f, cy - rr * 0.35f, rr * 1.4f,
            intArrayOf(0xFFFFF4C2.toInt(), mid, 0xFF4A360C.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        p.alpha = (255 * dim).toInt()
        c.drawCircle(cx, cy, rr, p)
        p.shader = null
    }
}
