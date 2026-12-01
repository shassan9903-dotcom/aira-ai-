package com.aira.assistant

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Jumle aate hi bolna shuru: ek jumla chal raha hota hai aur agla jumla (ElevenLabs se) saath saath tayyar hota hai.
 * Key na ho ya fail ho to phone ki apni awaz.
 */
class Voice(
    private val ctx: Context,
    private val elKey: String,
    private val voiceId: String,
    private val model: String
) {
    private val http = OkHttpClient()
    private var tts: TextToSpeech? = null
    private var counter = 0
    private val useEleven get() = elKey.isNotBlank() && voiceId.isNotBlank()

    init {
        tts = TextToSpeech(ctx) { if (it == TextToSpeech.SUCCESS) tts?.language = Locale("ur", "PK") }
    }

    suspend fun speak(text: String) {
        val ch = Channel<String>(1)
        ch.trySend(text); ch.close()
        speakStream(ch)
    }

    suspend fun speakStream(sentences: ReceiveChannel<String>) = coroutineScope {
        val audio = Channel<Any>(2)
        launch(Dispatchers.IO) {
            for (s in sentences) {
                val item: Any = if (useEleven) try { fetch(s) } catch (_: Exception) { s } else s
                audio.send(item)
            }
            audio.close()
        }
        for (item in audio) {
            if (item is File) { play(item); item.delete() } else speakLocal(item as String)
        }
    }

    private fun fetch(text: String): File {
        val body = JSONObject().put("text", text).put("model_id", model)
            .toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_22050_32")
            .header("xi-api-key", elKey).header("Accept", "audio/mpeg").post(body).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("ElevenLabs ${r.code}")
            val f = File(ctx.cacheDir, "aira_${counter++}.mp3")
            f.outputStream().use { o -> r.body!!.byteStream().copyTo(o) }
            return f
        }
    }

    private suspend fun play(f: File) = suspendCancellableCoroutine<Unit> { c ->
        val mp = MediaPlayer()
        mp.setDataSource(f.path)
        mp.setOnCompletionListener { it.release(); if (c.isActive) c.resume(Unit) }
        mp.setOnErrorListener { m, _, _ -> m.release(); if (c.isActive) c.resume(Unit); true }
        c.invokeOnCancellation { try { mp.release() } catch (_: Exception) {} }
        mp.prepare()
        mp.start()
    }

    private suspend fun speakLocal(text: String) = suspendCancellableCoroutine<Unit> { c ->
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(u: String?) {}
            override fun onDone(u: String?) { if (c.isActive) c.resume(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(u: String?) { if (c.isActive) c.resume(Unit) }
        })
        val urdu = text.any { it in '\u0600'..'\u06FF' }
        tts?.language = if (urdu) Locale("ur", "PK") else Locale.US
        val r = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        if (r != TextToSpeech.SUCCESS && c.isActive) c.resume(Unit)
    }
}
