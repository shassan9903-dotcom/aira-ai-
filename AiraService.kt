package com.aira.assistant

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "Hey Aira" -> Reflex (foran) ya Claude (streaming) -> kaam -> jumla-ba-jumla awaz. Background me hamesha. */
class AiraService : Service() {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var rec: SpeechRecognizer? = null
    private var job: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var waitingCommand = false
    private var busy = false
    private var started = false
    private lateinit var voice: Voice
    private lateinit var claude: ClaudeClient

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "com.aira.STOP" -> { stopSelf(); return START_NOT_STICKY }
            "com.aira.STOP_SPEAK" -> { stopSpeaking(); return START_STICKY }
        }
        showNotification()
        if (!started) {
            started = true
            AiraBus.running = true
            val p = getSharedPreferences("aira", MODE_PRIVATE)
            voice = Voice(
                this, p.getString("el", "") ?: "", p.getString("voice", "") ?: "",
                p.getString("elmodel", "eleven_multilingual_v2") ?: "eleven_multilingual_v2"
            )
            val model = if (p.getBoolean("fast", true)) "claude-haiku-5-5" else "claude-sonnet-5-5"
            claude = ClaudeClient(p.getString("claude", "") ?: "", model, { extraContext() }) { n, a ->
                Actions.run(this, n, a)
            }
            wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Aira::listen").apply { acquire() }
            muteBeep(true)
            AiraBus.set(Mode.IDLE)
            listen()
        }
        return START_STICKY
    }

    private fun extraContext(): String {
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        val mem = Memory.dump(this)
        val hasEl = !getSharedPreferences("aira", MODE_PRIVATE).getString("el", "").isNullOrBlank()
        val langRule = if (hasEl)
            "Zubaan: user Urdu ya Roman Urdu bole to jawab Urdu script (اردو) me do taake awaz sahi bole. English bole to English me. Mix bole to jis me zyada ho. Beech me zubaan badle to tum bhi badlo."
        else
            "Zubaan: user Urdu bole to Roman Urdu (English huroof) me jawab do. English bole to English me. Beech me zubaan badle to tum bhi badlo."
        return "Abhi ka waqt: $now\n$langRule" + if (mem.isBlank()) "" else "\nYaad rakhi hui baatein:\n$mem"
    }

    private fun showNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("aira", "Aira", NotificationManager.IMPORTANCE_LOW))
        fun act(a: String, label: String, icon: Int) = Notification.Action.Builder(
            Icon.createWithResource(this, icon), label,
            PendingIntent.getService(
                this, a.hashCode(), Intent(this, AiraService::class.java).setAction(a),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        ).build()
        val n = Notification.Builder(this, "aira")
            .setContentTitle("Aira sun rahi hai")
            .setContentText("\"Hey Aira\" bolein")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .addAction(act("com.aira.STOP_SPEAK", "Chup", android.R.drawable.ic_media_pause))
            .addAction(act("com.aira.STOP", "Band", android.R.drawable.ic_delete))
            .build()
        if (Build.VERSION.SDK_INT >= 30)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
    }

    private fun muteBeep(on: Boolean) {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val d = if (on) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, d, 0)
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, d, 0)
        } catch (_: Exception) {}
    }

    private fun findWake(t: String): Int? {
        val l = t.lowercase()
        for (w in listOf("aira", "ayra", "aera", "hey ira", "hay ira", "hi ira", "hey era", "ایرا", "آئرا", "ائرا", "ائیرا", "آیرا", "ایرہ")) {
            val i = l.indexOf(w)
            if (i >= 0) return i + w.length
        }
        return null
    }

    private fun listen() {
        if (busy) return
        AiraBus.set(if (waitingCommand) Mode.LISTENING else Mode.IDLE)
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    onHeard(t)
                }
                override fun onError(e: Int) {
                    scope.launch {
                        delay(if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1500 else 300)
                        waitingCommand = false
                        listen()
                    }
                }
                override fun onRmsChanged(v: Float) { AiraBus.level = ((v + 2f) / 12f).coerceIn(0f, 1f) }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() { if (!waitingCommand) AiraBus.set(Mode.LISTENING) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            val lang = getSharedPreferences("aira", MODE_PRIVATE).getString("lang", "mix")
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (lang == "en") "en-US" else "ur-PK")
            // Urdu + English dono: Urdu pehle, English saath (Android 13+ me recognizer dono ko consider karta hai)
            if (lang == "mix" && Build.VERSION.SDK_INT >= 33)
                i.putExtra(RecognizerIntent.EXTRA_ADDITIONAL_LANGUAGES, arrayOf("en-US"))
            startListening(i)
        }
    }

    private fun onHeard(text: String) {
        if (text.isBlank()) { waitingCommand = false; listen(); return }
        var cmd = text
        if (!waitingCommand) {
            val end = findWake(text)
            if (end == null) { listen(); return }
            cmd = text.substring(end).trim(' ', ',', '،', '.')
            if (cmd.isBlank()) {
                waitingCommand = true
                busy = true
                job = scope.launch { voice.speak("Ji, boliye"); finishTurn() }
                return
            }
        }
        waitingCommand = false
        handle(cmd)
    }

    private fun finishTurn() {
        busy = false
        waitingCommand = true      // jawab ke baad thodi der bina "Hey Aira" ke sunti hai (chain / follow-up)
        listen()
    }

    private fun stopSpeaking() {
        job?.cancel()
        busy = false
        waitingCommand = false
        AiraBus.set(Mode.IDLE)
        listen()
    }

    private fun clean(s: String) = s.replace(Regex("[*_#`]"), "")

    private fun handle(cmd: String) {
        busy = true
        rec?.destroy(); rec = null
        AiraBus.setHeard(cmd)
        AiraBus.set(Mode.THINKING)
        job = scope.launch {
            // 1) Reflex: chhote hukm foran, bina internet
            val quick = try { Reflex.tryRun(this@AiraService, cmd) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (quick != null) {
                if (quick.isNotEmpty()) { AiraBus.set(Mode.SPEAKING); AiraBus.appendReply(quick); voice.speak(quick) }
                finishTurn()
                return@launch
            }
            // 2) Claude: streaming, jumla milte hi bolna
            val sentences = Channel<String>(Channel.UNLIMITED)
            val speaker = launch { voice.speakStream(sentences) }
            try {
                claude.ask(
                    cmd,
                    onSentence = { s -> AiraBus.set(Mode.SPEAKING); AiraBus.appendReply(s); sentences.trySend(clean(s)) },
                    onTool = { AiraBus.set(Mode.THINKING) }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val m = if (e.message?.contains("401") == true) "API key theek nahi hai." else "Maaf kijiye, masla aa gaya."
                AiraBus.appendReply(m); sentences.trySend(m)
            }
            sentences.close()
            speaker.join()
            finishTurn()
        }
    }

    override fun onDestroy() {
        AiraBus.running = false
        AiraBus.set(Mode.IDLE)
        muteBeep(false)
        scope.cancel()
        rec?.destroy()
        try { wake?.release() } catch (_: Exception) {}
        super.onDestroy()
    }
}
