package com.rama.riya

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Online brain: Google Gemini (free key from aistudio.google.com).
 * Understands any language and answers in the language the user spoke.
 * Model names change often, so several are tried in order and the one that works is remembered.
 */
object GeminiBrain {
    class Reply(val text: String, val lang: String, val command: String)

    internal val models = listOf(
        "gemini-3.5-flash-lite", "gemini-3.6-flash", "gemini-3.8-flash", "gemini-2.5-flash", "gemini-2.5-flash-lite"
    )
    // Last model that worked. Forgotten after 5 minutes, so one bad moment does not leave Riya on a slower model.
    @Volatile private var goodModel: String? = null
    @Volatile private var goodAt = 0L
    internal var good: String?
        get() = goodModel?.takeIf { System.currentTimeMillis() - goodAt < 300_000L }
        set(v) {
            if (v != goodModel || System.currentTimeMillis() - goodAt >= 300_000L) goodAt = System.currentTimeMillis()
            goodModel = v
        }

    private class Result(val code: Int, val reply: Reply?, val badKey: Boolean)

    /** Whole answer must arrive within this time, otherwise the caller switches to the offline brain. Longer on a weak signal. */
    private fun deadlineMs() = if (NetQuality.lastLevel == NetQuality.Level.POOR) 14000L else 9000L
    private fun connectMs() = if (NetQuality.lastLevel == NetQuality.Level.POOR) 6000L else 3000L

    internal fun thinkingOff(model: String, cfg: JSONObject) {
        // Thinking before answering costs seconds, and voice answers do not need it.
        if (model.startsWith("gemini-2.5")) {
            cfg.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        } else if (model.startsWith("gemini-3")) {
            // 3.7 / 3.8 Flash reject "minimal"; "low" is their fastest. Thoughts count towards the output limit.
            val lowOnly = model.startsWith("gemini-3.7") || model.startsWith("gemini-3.8")
            cfg.put("thinkingConfig", JSONObject().put("thinkingLevel", if (lowOnly) "low" else "minimal"))
            if (lowOnly) cfg.put("maxOutputTokens", maxOf(cfg.optInt("maxOutputTokens"), 1024))
        }
    }

    fun ask(key: String, name: String, past: List<Pair<String, String>>, q: String): Reply? {
        val order = (listOfNotNull(good) + models).distinct()
        val t0 = System.currentTimeMillis()
        val end = t0 + deadlineMs()
        for (m in order) {
            val left = end - System.currentTimeMillis()
            if (left < 1500) break                       // out of time: go offline instead of waiting
            val r = try { call(key, m, name, past, q, minOf(left, if (NetQuality.lastLevel == NetQuality.Level.POOR) 9000L else 5000L)) } catch (e: Exception) { Result(0, null, false) }
            if (r.reply != null) { good = m; NetQuality.record(System.currentTimeMillis() - t0, true); return r.reply }
            if (r.badKey) return null          // wrong key: other models will not help
        }
        NetQuality.record(System.currentTimeMillis() - t0, false)
        return null
    }

    private fun system(name: String) =
        "You are $name, a warm, friendly voice assistant on the user's phone. The user can speak ANY language. " +
        "Detect the language of the user's latest message and reply in that SAME language, written in its own native script " +
        "(Telugu in Telugu script, Hindi in Devanagari, Tamil in Tamil script, English in English, and so on). " +
        "If the message is a language typed in English letters (for example 'ela unnav'), still reply in that language's native script. " +
        "If the text is just English words written in another script, treat it as English. " +
        "Replies are spoken aloud: one to three short, natural, conversational sentences. No markdown, no lists, no emojis, no symbols. " +
        "Return JSON with three fields. " +
        "lang: BCP-47 code of the language you reply in, like en-IN, te-IN, hi-IN, ta-IN, kn-IN, ml-IN, mr-IN, bn-IN, gu-IN, pa-IN, ur-IN. " +
        "reply: what you say. " +
        "command: ONLY if the user asks you to DO something on the phone, an English command using exactly these forms: " +
        "'call NAME', 'open APP', 'play SONG', 'message NAME text', 'set alarm for 7:30 am', 'set timer for 5 minutes', " +
        "'flashlight on', 'flashlight off', 'volume up', 'volume down', 'lock phone', 'go home', 'go back', 'take screenshot', " +
        "'next' (next reel, short, video or song), 'previous' (previous one), 'pause', 'resume'. " +
        "Write names and apps in English letters (for example ద్వారక becomes dwaraka). Otherwise leave command empty." + memoryContext

    private fun call(key: String, model: String, name: String, past: List<Pair<String, String>>, q: String, budgetMs: Long): Result {
        val contents = JSONArray()
        for ((role, text) in past) {
            contents.put(JSONObject().put("role", if (role == "assistant") "model" else "user")
                .put("parts", JSONArray().put(JSONObject().put("text", text))))
        }
        contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", q))))
        val schema = JSONObject().put("type", "OBJECT").put("properties", JSONObject()
            .put("lang", JSONObject().put("type", "STRING"))
            .put("reply", JSONObject().put("type", "STRING"))
            .put("command", JSONObject().put("type", "STRING")))
            .put("required", JSONArray().put("lang").put("reply"))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system(name)))))
            .put("contents", contents)
            .put("generationConfig", JSONObject()
                .put("temperature", 0.5)
                .put("maxOutputTokens", 500)
                .put("responseMimeType", "application/json")
                .put("responseSchema", schema)
                .also { thinkingOff(model, it) })

        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = minOf(connectMs(), budgetMs).toInt()
            conn.readTimeout = budgetMs.toInt()
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-goog-api-key", key)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code != 200) {
                val err = try { conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "" } catch (e: Exception) { "" }
                val bad = code == 401 || code == 403 || (code == 400 && err.contains("API key", ignoreCase = true))
                return Result(code, null, bad)
            }
            val txt = conn.inputStream.bufferedReader().use { it.readText() }
            val parts = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
            val raw = sb.toString().trim()
            if (raw.isEmpty()) return Result(code, null, false)
            return Result(code, parse(raw), false)
        } finally {
            conn.disconnect()
        }
    }

    private const val FIX_PROMPT =
        "You fix dictated text. Correct spelling, grammar and obvious speech-recognition mistakes. " +
        "Keep the same language, meaning and wording as far as possible. Do not add, remove or explain anything. " +
        "Do not answer questions that appear in the text, only fix them. Output ONLY the corrected text."

    /** Fast spelling / grammar fix for typing by voice. Returns null on any problem so the caller types the offline version. */
    fun fix(key: String, text: String): String? {
        for (m in (listOfNotNull(good) + models).distinct().take(2)) {
            try {
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", FIX_PROMPT))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", text)))))
                    .put("generationConfig", JSONObject().put("temperature", 0.1).put("maxOutputTokens", 300).also { thinkingOff(m, it) })
                val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
                    .openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 3000
                    conn.readTimeout = 4000
                    conn.doOutput = true
                    conn.setRequestProperty("content-type", "application/json")
                    conn.setRequestProperty("x-goog-api-key", key)
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    if (conn.responseCode != 200) continue
                    val txt = conn.inputStream.bufferedReader().use { it.readText() }
                    val parts = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts")
                    val sb = StringBuilder()
                    for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
                    val out = sb.toString().trim()
                    if (out.isNotEmpty()) { good = m; return out }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) { }
        }
        return null
    }

    /** Answer grounded with live Google Search (news, weather, scores, anything current). Null on any problem. */
    fun askSearch(key: String, name: String, q: String): String? {
        val sys = "You are $name, a voice assistant. Use Google Search for current facts. Answer in one to three short spoken sentences, " +
            "in the same language the user spoke. No markdown, no lists, no emojis, no web addresses."
        for (m in (listOfNotNull(good) + models).distinct().take(2)) {
            try {
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", q)))))
                    .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                    .put("generationConfig", JSONObject().put("temperature", 0.3).put("maxOutputTokens", 400).also { thinkingOff(m, it) })
                val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
                    .openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = connectMs().toInt()
                    conn.readTimeout = if (NetQuality.lastLevel == NetQuality.Level.POOR) 13000 else 8000
                    conn.doOutput = true
                    conn.setRequestProperty("content-type", "application/json")
                    conn.setRequestProperty("x-goog-api-key", key)
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    if (conn.responseCode != 200) continue
                    val txt = conn.inputStream.bufferedReader().use { it.readText() }
                    val parts = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts")
                    val sb = StringBuilder()
                    for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
                    val out = sb.toString().replace("*", "").trim()
                    if (out.isNotEmpty()) { good = m; return out }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) { }
        }
        return null
    }


    private fun systemPlain(name: String, search: Boolean) =
        "You are $name, a warm, friendly voice assistant on the user's phone. The user can speak ANY language. " +
        "Reply in the SAME language the user spoke, in its own native script (Telugu in Telugu script, Hindi in Devanagari, English in English). " +
        "If the message is a language typed in English letters, still reply in that language's native script. " +
        "Replies are spoken aloud: one to three short, natural sentences, the first sentence short and direct. " +
        "No markdown, no lists, no emojis, no symbols, no web addresses. Be accurate; if you are not sure, say so briefly." +
        (if (search) " Use Google Search for current facts." else "") + memoryContext

    /**
     * Streams the answer and hands over each finished sentence at once, so Riya can start speaking after about a second.
     * Returns true if at least one sentence was delivered. Any failure returns false so the caller can use the offline brain.
     */
    fun askStream(key: String, name: String, past: List<Pair<String, String>>, q: String, search: Boolean,
                  onSentence: (String) -> Unit): Boolean {
        val order = (listOfNotNull(good) + models).distinct().take(3)
        val t0 = System.currentTimeMillis()
        var firstAt = 0L
        val deliver: (String) -> Unit = { sentence ->
            if (firstAt == 0L) { firstAt = System.currentTimeMillis(); NetQuality.record(firstAt - t0, true) }   // time to first spoken sentence
            onSentence(sentence)
        }
        val end = t0 + deadlineMs()
        for (m in order) {
            val left = end - System.currentTimeMillis()
            if (left < 1500) break
            var delivered = false
            try {
                val contents = JSONArray()
                for ((role, text) in past) {
                    contents.put(JSONObject().put("role", if (role == "assistant") "model" else "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", text))))
                }
                contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", q))))
                val cfg = JSONObject().put("temperature", 0.4).put("maxOutputTokens", 400)
                thinkingOff(m, cfg)
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPlain(name, search)))))
                    .put("contents", contents)
                    .put("generationConfig", cfg)
                if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:streamGenerateContent?alt=sse")
                    .openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = minOf(connectMs(), left).toInt()
                    // a stalled model must leave time for the next one (search answers are naturally slower)
                    val cap = if (search || NetQuality.lastLevel == NetQuality.Level.POOR) 8000L else 4500L
                    conn.readTimeout = minOf(cap, left).toInt()
                    conn.doOutput = true
                    conn.setRequestProperty("content-type", "application/json")
                    conn.setRequestProperty("x-goog-api-key", key)
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    if (code != 200) {
                        if (code == 401 || code == 403) return false      // wrong key: other models will not help
                        continue
                    }
                    val buf = StringBuilder()
                    var first = true
                    fun flush(final: Boolean) {
                        while (true) {
                            val t = buf.toString()
                            var cut = -1
                            for (i in t.indices) {
                                val ch = t[i]
                                if ((ch == '.' || ch == '!' || ch == '?' || ch == '\u0964' || ch == '\n') &&
                                    (i == t.length - 1 || t[i + 1] == ' ' || t[i + 1] == '\n')) { cut = i + 1; break }
                            }
                            // first sentence still long: speak up to the first comma so the answer starts sooner
                            if (cut < 0 && first && t.length >= 40) { val c = t.indexOf(", "); if (c in 15..t.length - 2) cut = c + 1 }
                            if (cut < 0) break
                            val sentence = t.substring(0, cut).trim()
                            buf.delete(0, cut)
                            if (sentence.isNotEmpty()) { deliver(sentence); delivered = true; first = false }
                        }
                        if (final) {
                            val rest = buf.toString().trim()
                            buf.setLength(0)
                            if (rest.isNotEmpty()) { deliver(rest); delivered = true }
                        }
                    }
                    conn.inputStream.bufferedReader().use { r ->
                        while (true) {
                            val line = r.readLine() ?: break
                            if (!line.startsWith("data:")) continue
                            val js = line.removePrefix("data:").trim()
                            if (js.isEmpty()) continue
                            val parts = try {
                                JSONObject(js).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                            } catch (e: Exception) { null } ?: continue
                            for (i in 0 until parts.length()) buf.append(parts.getJSONObject(i).optString("text"))
                            flush(false)
                        }
                    }
                    flush(true)
                    if (delivered) { good = m; return true }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                if (delivered) return true      // already speaking: keep what was said
            }
        }
        if (firstAt == 0L) NetQuality.record(System.currentTimeMillis() - t0, false)
        return false
    }

    /** Facts the user asked Riya to remember (set by Extras). Added to every system prompt. */
    @Volatile var memoryContext: String = ""

    /** One plain question to Gemini (used by screen reading, notification summaries, replies and translation). Null on any failure. */
    fun generate(key: String, system: String, user: String, maxTokens: Int = 400, temperature: Double = 0.3, json: Boolean = false): String? {
        val end = System.currentTimeMillis() + deadlineMs()          // ONE time limit for all models, so a bad model never adds up to a long wait
        for (m in (listOfNotNull(good) + models).distinct().take(3)) {
            val left = end - System.currentTimeMillis()
            if (left < 1200) break
            try {
                val cfg = JSONObject().put("temperature", temperature).put("maxOutputTokens", maxTokens)
                if (json) cfg.put("responseMimeType", "application/json")
                thinkingOff(m, cfg)
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", user)))))
                    .put("generationConfig", cfg)
                val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
                    .openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = minOf(connectMs(), left).toInt()
                    conn.readTimeout = left.toInt()
                    conn.doOutput = true
                    conn.setRequestProperty("content-type", "application/json")
                    conn.setRequestProperty("x-goog-api-key", key)
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    if (code == 401 || code == 403) return null          // wrong key: other models will not help
                    if (code != 200) continue
                    val txt = conn.inputStream.bufferedReader().use { it.readText() }
                    val parts = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts")
                    val sb = StringBuilder()
                    for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
                    val out = sb.toString().trim()
                    if (out.isNotEmpty()) { good = m; return out }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) { }
        }
        return null
    }

    private fun parse(raw: String): Reply {
        return try {
            val o = JSONObject(raw.removePrefix("```json").removeSuffix("```").trim())
            Reply(o.optString("reply").trim(), o.optString("lang").trim().ifEmpty { "en-IN" }, o.optString("command").trim())
        } catch (e: Exception) {
            Reply(raw, "en-IN", "")          // model ignored the JSON format: just speak the text
        }
    }
}
