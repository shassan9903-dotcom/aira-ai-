package com.aira.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private val GOLD = Color.parseColor("#D4AF37")
    private val BG = Color.parseColor("#0B0B0F")
    private lateinit var status: TextView
    private lateinit var heard: TextView
    private lateinit var reply: TextView
    private lateinit var missing: TextView
    private lateinit var toggle: Button
    private lateinit var setup: Button

    private class Perm(val name: String, val ok: () -> Boolean, val grant: () -> Unit)

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val perms by lazy {
        listOf(
            Perm("Microphone", { has(Manifest.permission.RECORD_AUDIO) }) {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            },
            Perm("Call", { has(Manifest.permission.CALL_PHONE) && has(Manifest.permission.ANSWER_PHONE_CALLS) }) {
                requestPermissions(arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS), 11)
            },
            Perm("SMS + Contacts", { has(Manifest.permission.SEND_SMS) && has(Manifest.permission.READ_CONTACTS) }) {
                requestPermissions(arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS), 12)
            },
            Perm("Location", { has(Manifest.permission.ACCESS_FINE_LOCATION) }) {
                requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 13)
            },
            Perm("Notifications", { Build.VERSION.SDK_INT < 33 || has(Manifest.permission.POST_NOTIFICATIONS) }) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 14)
            },
            Perm("Battery Unrestricted", { getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) }) {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            },
            Perm("Display over apps", { Settings.canDrawOverlays(this) }) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            },
            Perm("Accessibility", { AiraAccessibility.instance != null }) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            Perm("Notification access", {
                Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(packageName) == true
            }) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            Perm("Do Not Disturb access", { getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted }) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
        )
    }

    private fun pill(filled: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(28).toFloat()
        if (filled) setColor(GOLD) else { setColor(Color.TRANSPARENT); setStroke(dp(1), GOLD) }
    }

    private fun button(t: String, filled: Boolean, onClick: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 15f; stateListAnimator = null
        setTextColor(if (filled) Color.BLACK else GOLD)
        background = pill(filled)
        setOnClickListener { onClick() }
    }

    private fun lp(h: Int = LinearLayout.LayoutParams.WRAP_CONTENT, top: Int = 0) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, h).apply { topMargin = dp(top) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG

        val title = TextView(this).apply {
            text = "A I R A"; setTextColor(GOLD); textSize = 28f; gravity = Gravity.CENTER
            typeface = Typeface.create("serif", Typeface.BOLD); letterSpacing = 0.25f
        }
        status = TextView(this).apply { setTextColor(Color.parseColor("#E8E2D0")); textSize = 16f; gravity = Gravity.CENTER }
        heard = TextView(this).apply { setTextColor(Color.parseColor("#9A9484")); textSize = 14f; gravity = Gravity.CENTER }
        reply = TextView(this).apply { setTextColor(Color.WHITE); textSize = 16f; gravity = Gravity.CENTER }
        missing = TextView(this).apply { setTextColor(Color.parseColor("#C9A24A")); textSize = 12f; gravity = Gravity.CENTER }
        val replyScroll = ScrollView(this).apply { addView(reply) }
        setup = button("", true) { perms.firstOrNull { !it.ok() }?.grant?.invoke() }
        toggle = button("", false) { onToggle() }
        val settingsBtn = button("Settings", false) { settings() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(BG)
            setPadding(dp(24), dp(48), dp(24), dp(24))
            addView(title, lp())
            addView(OrbView(this@MainActivity), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.3f))
            addView(status, lp(top = 4))
            addView(heard, lp(top = 8))
            addView(replyScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.9f).apply { topMargin = dp(8) })
            addView(missing, lp(top = 8))
            addView(setup, lp(dp(52), 8))
            addView(toggle, lp(dp(52), 8))
            addView(settingsBtn, lp(dp(48), 8))
        }
        setContentView(root)
        render()
        if (intent.getBooleanExtra("autostart", false)) startAira()
    }

    override fun onResume() { super.onResume(); AiraBus.onChange = { render() }; render() }
    override fun onPause() { super.onPause(); AiraBus.onChange = null }

    private fun render() {
        status.text = when (AiraBus.mode) {
            Mode.IDLE -> if (AiraBus.running) "\"Hey Aira\" bolein" else "Aira band hai"
            Mode.LISTENING -> "Sun rahi hun…"
            Mode.THINKING -> "Soch rahi hun…"
            Mode.SPEAKING -> "Bol rahi hun…"
        }
        heard.text = if (AiraBus.heard.isBlank()) "" else "Aap: ${AiraBus.heard}"
        reply.text = AiraBus.reply
        toggle.text = if (AiraBus.running) "Aira band karein" else "Aira shuru karein"
        val miss = perms.filter { !it.ok() }
        if (miss.isEmpty()) { setup.visibility = android.view.View.GONE; missing.text = "Sab permissions ✓" }
        else {
            setup.visibility = android.view.View.VISIBLE
            setup.text = "Permission do: ${miss.first().name}"
            missing.text = "Baqi (${miss.size}): " + miss.joinToString(" • ") { it.name }
        }
    }

    private fun onToggle() {
        if (AiraBus.running) {
            stopService(Intent(this, AiraService::class.java))
            AiraBus.running = false; AiraBus.set(Mode.IDLE)
        } else startAira()
    }

    private fun startAira() {
        val p = getSharedPreferences("aira", MODE_PRIVATE)
        if (p.getString("claude", "").isNullOrBlank()) { settings(); return }
        if (!has(Manifest.permission.RECORD_AUDIO)) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return }
        startForegroundService(Intent(this, AiraService::class.java))
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        render()
    }

    private fun settings() {
        val p = getSharedPreferences("aira", MODE_PRIVATE)
        fun et(hint: String, v: String) = EditText(this).apply { this.hint = hint; setText(v); setSingleLine() }
        val ck = et("Claude API key (sk-ant-...)", p.getString("claude", "") ?: "")
        val ek = et("ElevenLabs API key (larki ki awaz)", p.getString("el", "") ?: "")
        val ev = et("ElevenLabs Voice ID", p.getString("voice", "") ?: "")
        val em = et("ElevenLabs model", p.getString("elmodel", "eleven_multilingual_v2") ?: "eleven_multilingual_v2")
        val fast = CheckBox(this).apply { text = "Fast mode (jaldi jawab)"; isChecked = p.getBoolean("fast", true) }
        val langs = listOf("mix" to "Urdu + English (dono)", "ur" to "Sirf Urdu", "en" to "Sirf English")
        val spin = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, langs.map { it.second })
            setSelection(langs.indexOfFirst { it.first == p.getString("lang", "mix") }.coerceAtLeast(0))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(TextView(this@MainActivity).apply { text = "Bolne ki zubaan" })
            listOf<android.view.View>(spin, ck, ek, ev, em, fast).forEach { addView(it) }
        }
        AlertDialog.Builder(this).setTitle("Settings").setView(box)
            .setPositiveButton("Save") { _, _ ->
                p.edit().putString("claude", ck.text.toString().trim())
                    .putString("el", ek.text.toString().trim())
                    .putString("voice", ev.text.toString().trim())
                    .putString("elmodel", em.text.toString().trim().ifBlank { "eleven_multilingual_v2" })
                    .putBoolean("fast", fast.isChecked).putString("lang", langs[spin.selectedItemPosition].first).apply()
                if (AiraBus.running) Toast.makeText(this, "Zubaan abhi se lagu; keys ke liye Aira dobara shuru karein", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancel", null).show()
    }
}
