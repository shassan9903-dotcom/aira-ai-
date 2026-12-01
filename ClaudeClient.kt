package com.aira.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.TreeMap
import java.util.concurrent.TimeUnit

/** Claude se streaming jawab: har poora jumla milte hi onSentence call hota hai (bolna foran shuru). */
class ClaudeClient(
    private val apiKey: String,
    private val model: String,
    private val extra: () -> String,
    private val runTool: suspend (String, JSONObject) -> String
) {
    private val http = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()
    private val history = JSONArray()

    private val system = """
Tum Aira ho: ek dostana, shaista, samajhdar larki jaisi voice assistant jo user ke Android phone par chalti ho. Tum uski dost bhi ho aur assistant bhi.
- User ki zubaan (Urdu/Roman Urdu/English) me jawab do. Sirf 1-2 chhote jumle. Koi markdown, emoji ya list nahi, kyunki jawab bola jayega.
- Har sawal ka jawab do. Taza ya mushkil maloomat (khabar, mausam, rate, score) ke liye web_search use karo. Mausam ya "mere paas" ke liye pehle get_location.
- Agar kaam ke liye zaroori cheez adhoori ho (kis ko? kya likhna hai? kitne baje?) to sirf EK chhota sawal pucho aur ruk jao. User ka jawab agle jumle me aayega aur tum yaad rakhogi.
- Agar user ne naam aur matn saaf bata diya ho to seedha kaam karo, dobara mat pucho.
- Paise bhejne, banking/payment ya kuch delete karne wale kaam sirf tab karo jab user ne saaf hukm diya ho, warna pehle pucho.
- Phone ke kaam tools se karo. App ka naam English me do. WhatsApp message ke liye whatsapp_send. YouTube ya Google search ke liye open_url (jaise https://www.youtube.com/results?search_query=...). Jagah ke liye navigate.
- Reel/video like karne ke liye tap_screen double=true (screen ke darmiyan). Agli video ke liye scroll down.
- Screen samajhne ke liye read_screen, phir tap_text/type_text. Notifications/naye messages ke liye read_notifications aur unhe suna do.
- Zaroori baatein (user ka naam, rishtay, nickname jaise "ammi" = contact, pasand) remember tool se yaad rakho, aur neeche di gayi yaad rakhi baatein use karo.
- Kaam se pehle ek chhota jumla bol sakti ho ("Abhi karti hun"), kaam ke baad sirf chhota confirmation.
""".trimIndent()

    private val tools = JSONArray("""
[
 {"name":"open_app","description":"Phone me koi app kholo","input_schema":{"type":"object","properties":{"name":{"type":"string","description":"App ka English naam"}},"required":["name"]}},
 {"name":"call_contact","description":"Kisi contact ya number ko call karo","input_schema":{"type":"object","properties":{"who":{"type":"string"}},"required":["who"]}},
 {"name":"send_sms","description":"Normal SMS bhejo","input_schema":{"type":"object","properties":{"who":{"type":"string"},"text":{"type":"string"}},"required":["who","text"]}},
 {"name":"whatsapp_send","description":"WhatsApp par contact ko message bhejo (khud chat khol kar send dabati hai)","input_schema":{"type":"object","properties":{"who":{"type":"string","description":"Contact ka naam ya number"},"text":{"type":"string"}},"required":["who","text"]}},
 {"name":"answer_call","description":"Aati hui call utha lo","input_schema":{"type":"object","properties":{}}},
 {"name":"end_call","description":"Chalti hui call band karo","input_schema":{"type":"object","properties":{}}},
 {"name":"read_screen","description":"Abhi screen par jo text/buttons hain unki list do","input_schema":{"type":"object","properties":{}}},
 {"name":"tap_text","description":"Screen par us text ya button par tap karo","input_schema":{"type":"object","properties":{"text":{"type":"string"}},"required":["text"]}},
 {"name":"tap_screen","description":"Screen ke point par tap. x,y percent me (0-100). double=true to double tap (like ke liye)","input_schema":{"type":"object","properties":{"x":{"type":"number"},"y":{"type":"number"},"double":{"type":"boolean"}},"required":["x","y"]}},
 {"name":"type_text","description":"Focused text box me text likho. submit=true ho to enter dabao","input_schema":{"type":"object","properties":{"text":{"type":"string"},"submit":{"type":"boolean"}},"required":["text"]}},
 {"name":"scroll","description":"Swipe: down = agla video/neeche, up = pichla/upar, left = agli story/photo, right = pichli","input_schema":{"type":"object","properties":{"direction":{"type":"string","enum":["down","up","left","right"]}},"required":["direction"]}},
 {"name":"system_action","description":"Phone ke system buttons","input_schema":{"type":"object","properties":{"name":{"type":"string","enum":["back","home","recents","notifications","quick_settings","screenshot","lock"]}},"required":["name"]}},
 {"name":"set_alarm","description":"Alarm lagao","input_schema":{"type":"object","properties":{"hour":{"type":"integer","description":"24 ghante"},"minute":{"type":"integer"},"label":{"type":"string"}},"required":["hour"]}},
 {"name":"set_timer","description":"Timer lagao","input_schema":{"type":"object","properties":{"seconds":{"type":"integer"}},"required":["seconds"]}},
 {"name":"flashlight","description":"Torch on/off","input_schema":{"type":"object","properties":{"on":{"type":"boolean"}},"required":["on"]}},
 {"name":"volume","description":"Awaz: level (0-100) ya direction up/down","input_schema":{"type":"object","properties":{"level":{"type":"integer"},"direction":{"type":"string","enum":["up","down"]}}}},
 {"name":"open_url","description":"Link kholo (YouTube/Google search wagera)","input_schema":{"type":"object","properties":{"url":{"type":"string"}},"required":["url"]}},
 {"name":"navigate","description":"Maps me jagah kholo","input_schema":{"type":"object","properties":{"place":{"type":"string"}},"required":["place"]}},
 {"name":"battery_status","description":"Battery kitni hai","input_schema":{"type":"object","properties":{}}},
 {"name":"get_location","description":"User ki mojooda location (latitude/longitude)","input_schema":{"type":"object","properties":{}}},
 {"name":"read_notifications","description":"Haal hi me aayi notifications/messages","input_schema":{"type":"object","properties":{}}},
 {"name":"remember","description":"Koi zaroori baat hamesha ke liye yaad rakho","input_schema":{"type":"object","properties":{"key":{"type":"string"},"value":{"type":"string"}},"required":["key","value"]}},
 {"type":"web_search_20250305","name":"web_search","max_uses":3}
]
""".trimIndent())

    /** Buffer se poore jumle nikal kar out() ko deta hai. */
    private fun flush(sb: StringBuilder, force: Boolean, out: (String) -> Unit) {
        var i = 0
        var start = 0
        while (i < sb.length) {
            val c = sb[i]
            val end = c in "!?؟۔।\n" || (c == '.' && i + 1 < sb.length && sb[i + 1].isWhitespace())
            if (end) {
                val s = sb.substring(start, i + 1).trim()
                if (s.isNotEmpty()) out(s)
                start = i + 1
            }
            i++
        }
        sb.delete(0, start)
        if (force && sb.isNotBlank()) { out(sb.toString().trim()); sb.clear() }
    }

    private fun streamCall(onSentence: (String) -> Unit): Pair<JSONArray, String> {
        val body = JSONObject()
            .put("model", model).put("max_tokens", 1000).put("stream", true)
            .put("system", system + "\n\n" + extra()).put("tools", tools).put("messages", history)
            .toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey).header("anthropic-version", "2023-06-01")
            .post(body).build()

        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("API ${r.code}: ${r.body?.string()}")
            val src = r.body!!.source()
            val blocks = TreeMap<Int, JSONObject>()
            val bufs = HashMap<Int, StringBuilder>()
            val pending = StringBuilder()
            var stop = ""
            while (true) {
                val line = src.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val ev = JSONObject(line.substring(5).trim())
                when (ev.getString("type")) {
                    "content_block_start" -> {
                        val i = ev.getInt("index")
                        blocks[i] = ev.getJSONObject("content_block")
                        bufs[i] = StringBuilder()
                    }
                    "content_block_delta" -> {
                        val i = ev.getInt("index")
                        val d = ev.getJSONObject("delta")
                        when (d.getString("type")) {
                            "text_delta" -> {
                                val t = d.getString("text")
                                bufs[i]!!.append(t); pending.append(t)
                                flush(pending, false, onSentence)
                            }
                            "input_json_delta" -> bufs[i]!!.append(d.getString("partial_json"))
                        }
                    }
                    "content_block_stop" -> {
                        val i = ev.getInt("index")
                        val cb = blocks[i]!!
                        when (cb.getString("type")) {
                            "text" -> { cb.put("text", bufs[i].toString()); cb.remove("citations") }
                            "tool_use", "server_tool_use" ->
                                cb.put("input", if (bufs[i]!!.isBlank()) JSONObject() else JSONObject(bufs[i].toString()))
                        }
                    }
                    "message_delta" -> stop = ev.getJSONObject("delta").optString("stop_reason", stop)
                    "error" -> error(ev.toString())
                }
            }
            flush(pending, true, onSentence)
            val arr = JSONArray()
            for (b in blocks.values) {
                if (b.getString("type") == "text" && b.optString("text").isBlank()) continue
                arr.put(b)
            }
            return arr to stop
        }
    }

    suspend fun ask(userText: String, onSentence: (String) -> Unit, onTool: (String) -> Unit): String {
        if (history.length() > 40) while (history.length() > 0) history.remove(0)
        history.put(JSONObject().put("role", "user").put("content", userText))
        val spoken = StringBuilder()

        repeat(10) {
            val (content, stop) = withContext(Dispatchers.IO) {
                streamCall { s -> spoken.append(s).append(' '); onSentence(s) }
            }
            if (content.length() > 0) history.put(JSONObject().put("role", "assistant").put("content", content))

            when (stop) {
                "tool_use" -> {
                    val results = JSONArray()
                    for (i in 0 until content.length()) {
                        val b = content.getJSONObject(i)
                        if (b.getString("type") == "tool_use") {
                            onTool(b.getString("name"))
                            val out = try { runTool(b.getString("name"), b.getJSONObject("input")) }
                            catch (e: Exception) { "Error: ${e.message}" }
                            results.put(
                                JSONObject().put("type", "tool_result")
                                    .put("tool_use_id", b.getString("id")).put("content", out)
                            )
                        }
                    }
                    history.put(JSONObject().put("role", "user").put("content", results))
                }
                "pause_turn" -> {}   // web search lamba chala, dobara chalao
                else -> {
                    if (spoken.isBlank()) onSentence("Ho gaya.")
                    return spoken.toString().trim()
                }
            }
        }
        return "Maaf kijiye, kaam poora nahi ho saka."
    }
}
