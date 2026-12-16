package com.rama.riya

import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

/** What Extras needs from RiyaService. The service implements it once (extrasHost). */
interface ExtrasHost {
    val ctx: Context
    fun say(msg: String, followUp: Boolean, lang: String)
    fun isLocked(): Boolean
    fun geminiKey(): String
    fun assistantName(): String
    fun runAsync(work: () -> Unit)
    fun onMain(work: () -> Unit)
    /** The next sentence (no name needed) goes to cb, for up to ms milliseconds. */
    fun expectAnswer(ms: Long, cb: (String) -> Unit)
    fun listenLanguage(tag: String)
    fun clearHistory()
    fun openApp(name: String): Boolean
    /** Short progress line shown on the main screen (blank clears it). */
    fun status(msg: String)
}

/**
 * v2.23 features:
 *  1) Memory: "remember that ...", "what do you remember", "forget ...", conversation that survives a restart.
 *  2) Screen: "what's on my screen", "summarize this page", "explain this".
 *  3) Notifications: "read my messages", "summarize my notifications", "reply to Ramu saying ...", "reply to the last message" (AI draft).
 *  4) Translation: "translate good morning to Telugu", "say thank you in Hindi", "interpreter Telugu and English" (live mode).
 * Nothing is sent anywhere unless you ask; messages are always read back and need a "yes" before they are sent.
 */
object Extras {
    private const val EN = "en-IN"
    private val IC = RegexOption.IGNORE_CASE

    // ---------------------------------------------------------------- memory

    private fun mp(c: Context) = c.getSharedPreferences("riya_memory", Context.MODE_PRIVATE)

    fun facts(c: Context): List<String> = try {
        val a = JSONArray(mp(c).getString("facts", "[]"))
        (0 until a.length()).map { a.getString(it) }
    } catch (e: Exception) { emptyList() }

    private fun saveFacts(c: Context, l: List<String>) {
        mp(c).edit().putString("facts", JSONArray(l.takeLast(60)).toString()).apply()
        refreshContext(c)
    }

    /** Puts the remembered facts into Gemini's instructions. Call at service start and after any change. */
    fun refreshContext(c: Context) {
        val f = facts(c)
        GeminiBrain.memoryContext = if (f.isEmpty()) "" else
            " Things the user asked you to remember (use them naturally when relevant, never recite the list): " +
                f.joinToString("; ") + "."
    }

    /** Keeps the last turns so a follow-up still works after the service restarts (only if saved within 12 hours). */
    fun saveHistory(c: Context, h: List<Pair<String, String>>) {
        try {
            val a = JSONArray()
            for ((r, t) in h.takeLast(8)) a.put(JSONObject().put("r", r).put("t", t.take(400)))
            mp(c).edit().putString("hist", a.toString()).putLong("hist_at", System.currentTimeMillis()).apply()
        } catch (e: Exception) { }
    }

    fun loadHistory(c: Context): List<Pair<String, String>> = try {
        if (System.currentTimeMillis() - mp(c).getLong("hist_at", 0L) > 12 * 3600_000L) emptyList() else {
            val a = JSONArray(mp(c).getString("hist", "[]"))
            (0 until a.length()).map { a.getJSONObject(it).let { o -> Pair(o.optString("r"), o.optString("t")) } }
        }
    } catch (e: Exception) { emptyList() }

    private val rememberRe = Regex("^(?:please )?(?:remember|keep in mind|note down|note)(?: that)?\\s+(.+)$", IC)
    private val recallRe = Regex("^(?:what do you (?:remember|know) about me|what do you remember|what have i told you|what did i tell you to remember)\\b", IC)
    private val forgetAllRe = Regex("^forget (?:everything|all|all of it|my memory|all my memory)\\b", IC)
    private val autoRe = Regex("^(?:autopilot|auto pilot|skydive)\\b[:,]?\\s*(.*)$", IC)
    private val helpRe = Regex("^(?:help|help me|what can you do|what all can you do|how do i use (?:you|this|it)|user guide|show (?:the )?guide|guide)$", IC)
    private val newTopicRe = Regex("^(?:new (?:conversation|chat|topic)|start over|forget (?:our|this) (?:conversation|chat)|clear (?:our |this )?(?:conversation|chat))$", IC)
    private val forgetRe = Regex("^forget (?:that |about )?(.+)$", IC)

    private fun memory(c: String, h: ExtrasHost): Boolean {
        val ctx = h.ctx
        if (newTopicRe.containsMatchIn(c)) { h.clearHistory(); h.say("Okay, fresh start.", false, EN); return true }
        if (forgetAllRe.containsMatchIn(c)) { saveFacts(ctx, emptyList()); h.say("Done. I forgot everything you asked me to remember.", false, EN); return true }
        if (recallRe.containsMatchIn(c)) {
            val f = facts(ctx)
            h.say(if (f.isEmpty()) "You have not asked me to remember anything yet. Say, remember that my mother's birthday is in May."
                  else "I remember: " + f.takeLast(8).joinToString(". "), false, EN)
            return true
        }
        rememberRe.find(c)?.let { m ->
            val fact = m.groupValues[1].trim().trimEnd('.')
            if (fact.length < 3) return false
            saveFacts(ctx, facts(ctx) + fact)
            h.say("Okay, I will remember that.", false, EN)
            return true
        }
        forgetRe.find(c)?.let { m ->
            val key = m.groupValues[1].trim().lowercase()
            if (key.length < 3) return false
            val before = facts(ctx)
            val after = before.filter { !it.lowercase().contains(key) }
            if (after.size == before.size) { h.say("I did not have anything about that.", false, EN); return true }
            saveFacts(ctx, after)
            h.say("Okay, I forgot it.", false, EN)
            return true
        }
        return false
    }

    // ---------------------------------------------------------------- screen

    private val screenRes = listOf(
        Regex("^(?:what(?:'s| is) on (?:my |the )?screen|what am i (?:looking at|seeing)|what is this (?:screen|page))\\b", IC),
        Regex("^(?:read|explain|summari[sz]e|describe|translate)\\s+(?:this|that|the|my|what'?s on my|what is on my)?\\s*(?:screen|page|article|post|chat|conversation|mail|email|website|document)\\b", IC),
        Regex("^(?:explain|summari[sz]e|describe|translate|read)\\s+(?:this|that|it)\\b", IC),
        Regex("^what does (?:this|that) (?:say|mean)\\b", IC)
    )
    private val privateScreenRe = Regex("\\b(upi pin|enter (?:your )?pin|password|passcode|otp|one[- ]time|cvv|card number|net banking|netbanking)\\b", IC)

    private fun screen(c: String, h: ExtrasHost) {
        if (h.isLocked()) { h.say("Please unlock your phone first, then ask me again.", false, EN); return }
        val acc = RiyaAccessibility.instance
        if (acc == null) { h.say("Please turn on Riya in Accessibility settings so I can see the screen.", false, EN); return }
        val key = h.geminiKey()
        if (key.isEmpty()) { h.say("I need a Gemini key in the app to understand the screen.", false, EN); return }
        val text = try { acc.screenText(4000) } catch (e: Exception) { "" }
        if (text.isBlank()) { h.say("I cannot see any text on this screen. Some apps hide their content.", false, EN); return }
        if (privateScreenRe.containsMatchIn(text)) {
            h.say("This screen looks private, like a password, PIN, OTP or payment. I will not send it anywhere.", false, EN)
            return
        }
        val app = try { acc.foregroundPkg().orEmpty() } catch (e: Exception) { "" }
        val sys = "You are ${h.assistantName()}, a voice assistant. The user is looking at their phone screen. " +
            "You get the visible screen text in reading order (menus and buttons are mixed in), and the user's request. " +
            "Answer the request about the screen in one to four short spoken sentences. No markdown, no lists, no emojis. " +
            "Reply in the language of the user's request unless they ask for a translation. Never read out passwords or codes."
        h.runAsync {
            val out = GeminiBrain.generate(key, sys, "App: $app\nScreen text:\n$text\n\nUser request: $c", 400, 0.3)
            h.onMain {
                if (out.isNullOrBlank()) h.say("Sorry, I could not understand the screen right now.", false, EN)
                else h.say(out.replace("*", "").replace("#", ""), true, detectLang(out))
            }
        }
    }

    // ---------------------------------------------------------------- notifications and replies

    private val readNotifRe = Regex("^(?:(?:read|check|show|tell me|summari[sz]e)(?: out)?(?: me)?(?: all)?(?: my| the)?(?: new| unread)?\\s*(?:notifications?|messages?|alerts)\\b|(?:do i have|any|are there any)(?: new| unread)? (?:notifications?|messages?)\\b|what did i miss$|what(?:'s| is) new$)", IC)
    private val replyRe = Regex("^(?:smart reply|suggest (?:a )?reply|draft (?:a )?reply|(?:reply|respond)\\b(?: to)?)\\s*(.*)$", IC)
    private val yesRe = Regex("^(?:yes|yeah|yep|ya|haa|ha|ok|okay|send|send it|confirm|sure|do it|correct)\\b", IC)
    // "okay, cancel that" or "ok but change it" is not a yes
    private val holdRe = Regex("""\b(no|not|don'?t|cancel|stop|wait|never|but|change|instead|vaddu|nahi|mat)\b|n't\b""", RegexOption.IGNORE_CASE)
    private val noRe = Regex("^(?:no|nope|cancel|don'?t|do not|stop|never mind|nahi)\\b", IC)
    private val sensitiveRe = Regex("\\b(otp|one[- ]time|verification code|security code|passcode|cvv|pin)\\b|\\b\\d{4,8}\\b.{0,30}\\b(code|otp)\\b", IC)

    private fun listenerReady(h: ExtrasHost): Boolean {
        if (RiyaNotifications.connected) return true
        h.say("I need notification access first. I am opening the settings. Please switch on Riya there.", false, EN)
        try {
            h.ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { }
        return false
    }

    private fun line(i: RiyaNotifications.Item) =
        (i.app + (if (i.title.isNotEmpty()) ", " + i.title else "") + ": " + i.text).take(220)

    private fun readNotifications(c: String, h: ExtrasHost) {
        if (!listenerReady(h)) return
        if (h.isLocked()) { h.say("Please unlock your phone first. I do not read private messages on the lock screen.", false, EN); return }
        val onlyMessages = Regex("message", IC).containsMatchIn(c) && !Regex("notification|alert", IC).containsMatchIn(c)
        var fresh = RiyaNotifications.snapshot().filter { !it.read && (!onlyMessages || it.reply != null) }
        val hidden = fresh.count { sensitiveRe.containsMatchIn(it.title + " " + it.text) }
        fresh = fresh.filter { !sensitiveRe.containsMatchIn(it.title + " " + it.text) }
        if (fresh.isEmpty()) {
            h.say(if (hidden > 0) "Only $hidden security message${if (hidden > 1) "s" else ""} that I do not read aloud."
                  else if (onlyMessages) "You have no new messages." else "You have no new notifications.", false, EN)
            return
        }
        fresh.forEach { it.read = true }
        val wantSummary = Regex("summari[sz]e", IC).containsMatchIn(c)
        val key = h.geminiKey()
        val tail = if (hidden > 0) " Plus $hidden security message${if (hidden > 1) "s" else ""} I did not read." else ""
        fun direct() {
            val spoken = fresh.takeLast(5).joinToString(". ") { line(it) }
            val more = if (fresh.size > 5) " And ${fresh.size - 5} older ones." else ""
            h.say(spoken + more + tail, false, detectLang(spoken))
        }
        if (key.isEmpty() || (!wantSummary && fresh.size <= 3)) { direct(); return }
        val sys = "Summarize these phone notifications for speaking aloud in two to four short sentences. " +
            "Group by person or app, keep names exact, say which ones probably need a reply. No markdown, no emojis. " +
            "Use English unless most of the notifications are in another language; then use that language."
        val body = fresh.takeLast(15).joinToString("\n") { "- " + line(it) }
        h.runAsync {
            val out = GeminiBrain.generate(key, sys, body, 300, 0.3)
            h.onMain {
                if (out.isNullOrBlank()) direct()
                else h.say(out.replace("*", "").replace("#", "") + tail, false, detectLang(out))
            }
        }
    }

    private fun draftReply(h: ExtrasHost, item: RiyaNotifications.Item, instruction: String, previous: String, done: (String?) -> Unit) {
        val key = h.geminiKey()
        val sys = "You write short replies to chat messages for the user. Write ONE reply, at most 25 words, casual and natural, " +
            "in the same language and script as the message you are answering. No quotes, no explanation, no emojis unless the message used them. Output only the reply."
        val user = "Message from ${item.title} on ${item.app}: ${item.text}" +
            (if (previous.isNotEmpty()) "\nYour previous draft: $previous" else "") +
            (if (instruction.isNotEmpty()) "\nThe user wants the reply changed like this: $instruction" else "")
        h.runAsync {
            val out = GeminiBrain.generate(key, sys, user, 120, 0.6)?.trim()?.trim('"')
            h.onMain { done(out?.takeIf { it.isNotBlank() }) }
        }
    }

    private fun confirmReply(item: RiyaNotifications.Item, text: String, h: ExtrasHost) {
        h.expectAnswer(25000L) { ans ->
            val a = ans.trim()
            when {
                yesRe.containsMatchIn(a) && !holdRe.containsMatchIn(a) -> sendReply(item, text, h)
                noRe.containsMatchIn(a) -> h.say("Okay, I will not send it.", false, EN)
                h.geminiKey().isNotEmpty() -> draftReply(h, item, a, text) { out ->
                    if (out == null) h.say("Sorry, I could not change it. I will not send anything.", false, EN)
                    else confirmReply(item, out, h)
                }
                else -> h.say("Okay, I will not send it.", false, EN)
            }
        }
        h.say("Reply to ${item.title}: $text. Say yes to send, or tell me what to change.", false, detectLang(text))
    }

    private fun sendReply(item: RiyaNotifications.Item, text: String, h: ExtrasHost) {
        try {
            val act = item.reply ?: throw IllegalStateException("no reply action")
            val inputs = act.remoteInputs ?: throw IllegalStateException("no input")
            val intent = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            val b = Bundle()
            for (ri in inputs) b.putCharSequence(ri.resultKey, text)
            RemoteInput.addResultsToIntent(inputs, intent, b)
            act.actionIntent.send(h.ctx, 0, intent)
            h.say("Sent.", false, EN)
        } catch (e: Exception) {
            h.say("Sorry, I could not send it. The reply button may have expired. Please reply inside the app.", false, EN)
        }
    }

    private fun reply(c: String, h: ExtrasHost) {
        if (!listenerReady(h)) return
        if (h.isLocked()) { h.say("Please unlock your phone first, then ask me again.", false, EN); return }
        var rest = replyRe.find(c)?.groupValues?.get(1)?.trim().orEmpty()
        var text = ""
        Regex("\\b(?:saying|say|with|that says?|telling (?:him|her|them)|tell (?:him|her|them))\\b\\s*(.*)$", IC).find(rest)?.let {
            text = it.groupValues[1].trim()
            rest = rest.substring(0, it.range.first).trim()
        }
        var who = rest.replace(Regex("^(?:the |my )?(?:last|latest|recent|new) (?:message|one)( from)?\\s*", IC), "")
            .replace(Regex("^(?:to |from )", IC), "").trim().lowercase()
        if (who in setOf("him", "her", "them", "it", "that", "this", "message", "the message", "last message")) who = ""
        val cands = RiyaNotifications.snapshot().filter { it.reply != null }.sortedByDescending { it.time }
        val item = (if (who.isNotEmpty()) cands.firstOrNull { it.title.lowercase().contains(who) } else cands.firstOrNull())
        if (item == null) {
            h.say(if (who.isNotEmpty()) "I do not see a message from $who that I can reply to."
                  else "I do not see any message I can reply to right now.", false, EN)
            return
        }
        if (text.isNotEmpty()) { confirmReply(item, text, h); return }
        if (h.geminiKey().isEmpty()) {
            h.say("Tell me what to say, for example: reply to ${item.title} saying I will call you later.", false, EN)
            return
        }
        draftReply(h, item, "", "") { out ->
            if (out == null) h.say("Sorry, I could not write a reply. Say it yourself: reply saying, and your words.", false, EN)
            else confirmReply(item, out, h)
        }
    }

    // ---------------------------------------------------------------- translation

    private val langs = linkedMapOf(
        "english" to "en-IN", "telugu" to "te-IN", "hindi" to "hi-IN", "tamil" to "ta-IN", "kannada" to "kn-IN",
        "malayalam" to "ml-IN", "marathi" to "mr-IN", "bengali" to "bn-IN", "gujarati" to "gu-IN", "punjabi" to "pa-IN",
        "urdu" to "ur-IN", "spanish" to "es-ES", "french" to "fr-FR", "german" to "de-DE", "arabic" to "ar-SA",
        "japanese" to "ja-JP", "chinese" to "zh-CN", "korean" to "ko-KR", "russian" to "ru-RU", "italian" to "it-IT",
        "portuguese" to "pt-BR"
    )
    private val alt = langs.keys.joinToString("|")
    private val trRes = listOf(
        Regex("^(?:please )?translate (.+?) (?:in|into|to) ($alt)$", IC),
        Regex("^(?:how (?:do|can) (?:i|you|we) say|how to say|what is|what's) (.+?) in ($alt)$", IC),
        Regex("^say (.+?) in ($alt)$", IC)
    )
    private val stopInterpRe = Regex("\\b(?:stop|end|exit|turn off|disable|quit)\\s+(?:the |my )?(?:live )?(?:interpreter|interpreting|translator|translating|translation)\\b", IC)
    private val startInterpRe = Regex("^(?:start |begin |turn on |enable |activate )?(?:live )?(?:interpreter|translator|translation|interpret)(?: mode)?\\b(.*)$", IC)
    private val betweenRe = Regex("^(?:translate|interpret) between (.+)$", IC)

    class Interp(val a: String, val b: String, val twoWay: Boolean)
    @Volatile private var interp: Interp? = null
    @Volatile private var interpAt = 0L

    fun interpreterOn(): Boolean {
        if (interp != null && System.currentTimeMillis() - interpAt > 15 * 60_000L) interp = null   // idle for 15 minutes: off
        return interp != null
    }

    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    private fun translateOnce(text: String, lang: String, h: ExtrasHost) {
        val key = h.geminiKey()
        if (key.isEmpty()) { h.say("I need a Gemini key in the app to translate.", false, EN); return }
        val tag = langs[lang.lowercase()] ?: return
        val sys = "You are a translator. Translate the user's text into ${cap(lang)}. " +
            "Output ONLY the translation, written in the normal script of ${cap(lang)}. No quotes, no explanation."
        h.runAsync {
            val out = GeminiBrain.generate(key, sys, text, 300, 0.2)
            h.onMain {
                if (out.isNullOrBlank()) h.say("Sorry, I could not translate that.", false, EN)
                else h.say(out.trim().trim('"'), true, tag)
            }
        }
    }

    private fun startInterpreter(rest: String, h: ExtrasHost) {
        val found = Regex("\\b($alt)\\b", IC).findAll(rest).map { it.groupValues[1].lowercase() }.distinct().toList()
        val st = when {
            found.size >= 2 -> Interp(found[0], found[1], true)
            found.size == 1 && found[0] != "english" -> Interp("english", found[0], false)
            else -> null
        }
        if (st == null) {
            h.say("Which languages? For example, say: interpreter Telugu and English.", false, EN)
            return
        }
        if (h.geminiKey().isEmpty()) { h.say("The interpreter needs a Gemini key in the app.", false, EN); return }
        interp = st
        interpAt = System.currentTimeMillis()
        h.say(if (st.twoWay) "Interpreter on, ${cap(st.a)} and ${cap(st.b)}. Say stop interpreter when you are done."
              else "Okay, I will say everything you speak in ${cap(st.b)}. Say stop interpreter when you are done.", true, EN)
    }

    /** In interpreter mode every sentence is translated. Returns true when the sentence was used. */
    fun interpret(heard: List<String>, h: ExtrasHost): Boolean {
        val st = interp ?: return false
        val raw = heard.firstOrNull()?.trim().orEmpty()
        if (raw.count { it.isLetter() } < 2) return true
        if (stopInterpRe.containsMatchIn(raw)) {
            interp = null
            h.say("Interpreter off.", false, EN)
            return true
        }
        val key = h.geminiKey()
        if (key.isEmpty()) { interp = null; return false }
        interpAt = System.currentTimeMillis()
        val an = cap(st.a); val bn = cap(st.b)
        val sys = if (st.twoWay)
            "You are a live interpreter between $an and $bn. The user message is one spoken sentence in either language " +
            "(it may be written in Latin letters or slightly mis-heard). If it is $an translate it into $bn; if it is $bn translate it into $an. " +
            "Only translate, never answer. Output JSON only: {\"to\":\"BCP-47 code of the output language\",\"text\":\"translation in the native script\"}."
        else
            "You are a live interpreter. Translate the user's spoken sentence into $bn. Only translate, never answer. " +
            "Output JSON only: {\"to\":\"BCP-47 code of the output language\",\"text\":\"translation in the native script\"}."
        h.runAsync {
            val out = GeminiBrain.generate(key, sys, raw, 300, 0.2, true)
            val p = parseTr(out)
            h.onMain {
                if (p == null) h.say("Sorry, I could not translate that.", true, EN)
                else {
                    // two people take turns: listen next in the language that was just spoken out
                    if (st.twoWay) h.listenLanguage(p.first)
                    h.say(p.second, true, p.first)
                }
            }
        }
        return true
    }

    private fun parseTr(raw: String?): Pair<String, String>? {
        if (raw.isNullOrBlank()) return null
        return try {
            val o = JSONObject(raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
            val t = o.optString("text").trim()
            if (t.isEmpty()) null else Pair(o.optString("to").ifBlank { detectLang(t) }, t)
        } catch (e: Exception) { null }
    }

    // ---------------------------------------------------------------- entry point

    /** Called for every command. Returns true if it was one of the new features. */
    fun tryHandle(raw: String, h: ExtrasHost): Boolean {
        val c = raw.trim().trimEnd('.', '?', '!')
        if (c.length < 3) return false
        if (Autopilot.running && Regex("^(?:stop|cancel|abort|enough|halt|quit)\\b", IC).containsMatchIn(c)) {
            Autopilot.cancel(); h.status(""); h.say("Stopped.", false, EN); return true
        }
        if (helpRe.containsMatchIn(c)) {
            h.say("I can answer any question, open apps, call, message, play music, control reels, type for you, remember things, " +
                "read and reply to notifications, explain your screen, translate, interpret live, rewrite your text, add calendar events and reminders, " +
                "draft mails, keep notes and lists, run routines, and run tasks on autopilot. " +
                "Open the Features tab to see how to use each one.", false, EN)
            return true
        }
        autoRe.find(c)?.let { Autopilot.start(it.groupValues[1], h); return true }
        if (Sky.handle(c, h)) return true                     // v2.26: write with AI, calendar, mail, notes, routines, tap by name ...
        if (stopInterpRe.containsMatchIn(c)) { interp = null; h.say("Interpreter off.", false, EN); return true }
        if (memory(c, h)) return true
        if (readNotifRe.containsMatchIn(c)) { readNotifications(c, h); return true }
        if (replyRe.containsMatchIn(c) && Regex("^(?:smart reply|suggest|draft|reply|respond)", IC).containsMatchIn(c)) { reply(c, h); return true }
        if (screenRes.any { it.containsMatchIn(c) }) { screen(c, h); return true }
        for (re in trRes) {
            val m = re.find(c) ?: continue
            translateOnce(m.groupValues[1].trim(), m.groupValues[2], h)
            return true
        }
        betweenRe.find(c)?.let { startInterpreter(it.groupValues[1], h); return true }
        startInterpRe.find(c)?.let { startInterpreter(it.groupValues[1], h); return true }
        return false
    }

    // ---------------------------------------------------------------- helpers

    fun detectLang(s: String): String {
        for (ch in s) {
            if (!ch.isLetter()) continue
            return when (Character.UnicodeScript.of(ch.code)) {
                Character.UnicodeScript.TELUGU -> "te-IN"
                Character.UnicodeScript.DEVANAGARI -> "hi-IN"
                Character.UnicodeScript.TAMIL -> "ta-IN"
                Character.UnicodeScript.KANNADA -> "kn-IN"
                Character.UnicodeScript.MALAYALAM -> "ml-IN"
                Character.UnicodeScript.BENGALI -> "bn-IN"
                Character.UnicodeScript.GUJARATI -> "gu-IN"
                Character.UnicodeScript.GURMUKHI -> "pa-IN"
                Character.UnicodeScript.ARABIC -> "ur-IN"
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> "ja-JP"
                Character.UnicodeScript.HAN -> "zh-CN"
                Character.UnicodeScript.HANGUL -> "ko-KR"
                Character.UnicodeScript.CYRILLIC -> "ru-RU"
                Character.UnicodeScript.LATIN -> "en-IN"
                else -> continue
            }
        }
        return EN
    }
}
