package com.rama.riya

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v2.26 SKY PACK: more of what OpenAI's Skydive does, on Android.
 *  1) Write with AI in any app: rewrite / fix / shorten the text in the box, "undo", "write ... here", "reply here".
 *  2) Ask about the screen: "on this page, who sent it", "save this page to notes", "what can I do here".
 *  3) Tap by name: "tap Search", "swipe left", "scroll down".
 *  4) Calendar and reminders: "add meeting with Ramu tomorrow 4 pm", "remind me to call mom at 6".
 *  5) Mail drafts: "write a mail to Ramu about the report".
 *  6) Notes and lists: "add a note ...", "add milk to my shopping list", "read my to-do list".
 *  7) Routines: "create routine morning to open weather and read my notifications", "run morning".
 *  8) Navigate, copy, paste, clipboard, daily brief, "what did you just do", "continue".
 * Nothing is sent, saved in the calendar or posted without your spoken yes. Banking / payment screens are refused.
 */
object Sky {
    private const val EN = "en-IN"
    private val IC = RegexOption.IGNORE_CASE

    private val yesRe = Regex("""^(?:yes|yeah|yep|ya|haa|ha|ok|okay|send|send it|save|save it|confirm|sure|do it|correct|go ahead)\b""", IC)
    // "okay, cancel that" or "ok but change it" is not a yes
    private val holdRe = Regex("""\b(no|not|don'?t|cancel|stop|wait|never|but|change|instead|vaddu|nahi|mat)\b|n't\b""", RegexOption.IGNORE_CASE)
    private val privateRe = Regex("""\b(upi pin|enter (?:your )?pin|password|passcode|otp|one[- ]time|cvv|card number|net ?banking|netbanking|account number|ifsc)\b""", IC)
    private val blockedPkgRe = Regex("""(bank|paytm|phonepe|paisa|gpay|bhim|upi|wallet|\.sbi|hdfc|icici|axis|kotak|cred\b|amazonpay|mobikwik|freecharge|payments)""", IC)
    private val riskyRe = Regex("""(?:^|\b(?:to|and|yes,?)\s+)(send|post|publish|submit|tweet|share|pay|buy|order|place order|purchase|checkout|confirm|delete|remove|uninstall|transfer|book|sign out|log out|logout|reset|erase|call|dial|accept|install)\b""", IC)
    private val sensitiveRe = Regex("""\b(otp|one[- ]time|verification code|security code|passcode|cvv|pin)\b""", IC)

    private const val LISTS = """(to[- ]?dos?|tasks?|shopping|groceries|grocery)"""

    // ---------------------------------------------------------------- small helpers

    private fun sp(c: Context) = c.getSharedPreferences("riya_sky", Context.MODE_PRIVATE)

    internal fun list(c: Context, name: String): MutableList<String> = try {
        val a = JSONArray(sp(c).getString("list_$name", "[]"))
        val out = ArrayList<String>()
        for (i in 0 until a.length()) out.add(a.getString(i))
        out
    } catch (e: Exception) { ArrayList() }

    private fun saveList(c: Context, name: String, l: List<String>) {
        sp(c).edit().putString("list_$name", JSONArray(l.takeLast(100)).toString()).apply()
    }

    private fun routines(c: Context): JSONObject = try { JSONObject(sp(c).getString("routines", "{}")) } catch (e: Exception) { JSONObject() }

    private fun listKey(w: String): String = when (w.lowercase().replace("-", "").replace(" ", "")) {
        "shopping", "groceries", "grocery" -> "shopping"
        else -> "todo"
    }

    private fun listTitle(k: String) = if (k == "shopping") "shopping list" else "to-do list"

    private fun clean(s: String): String {
        var t = s.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        if (t.length > 1 && t.startsWith("\"") && t.endsWith("\"")) t = t.substring(1, t.length - 1)
        return t.replace("**", "").trim()
    }

    private fun js(s: String?): JSONObject? = try { JSONObject(clean(s ?: "").removeSurrounding("\"")) } catch (e: Exception) { null }

    private fun nowText() = SimpleDateFormat("EEEE, yyyy-MM-dd HH:mm", Locale.ENGLISH).format(Date())

    private fun parseTime(s: String): Long? = try {
        if (s.isBlank()) null else SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ENGLISH).parse(s.trim())?.time
    } catch (e: Exception) { null }

    private fun spoken(t: Long) = SimpleDateFormat("EEEE d MMMM 'at' h:mm a", Locale.ENGLISH).format(Date(t))

    private fun unlocked(h: ExtrasHost): Boolean {
        if (h.isLocked()) { h.say("Please unlock your phone first, then ask me again.", false, EN); return false }
        return true
    }

    private fun accOrSay(h: ExtrasHost): RiyaAccessibility? {
        val a = RiyaAccessibility.instance
        if (a == null) h.say("Please turn on Riya in Accessibility settings first.", false, EN)
        return a
    }

    private fun keyOrSay(h: ExtrasHost): String? {
        val k = h.geminiKey()
        if (k.isEmpty()) { h.say("I need a Gemini key in the app for this.", false, EN); return null }
        return k
    }

    private fun ask(h: ExtrasHost, key: String, sys: String, user: String, max: Int, temp: Double, json: Boolean, done: (String?) -> Unit) {
        h.runAsync {
            val out = try { GeminiBrain.generate(key, sys, user, max, temp, json) } catch (e: Exception) { null }
            h.onMain { done(out?.trim()?.takeIf { it.isNotEmpty() }) }
        }
    }

    private fun confirmThen(h: ExtrasHost, prompt: String, yes: () -> Unit) {
        h.expectAnswer(20000L) { ans ->
            if (yesRe.containsMatchIn(ans.trim()) && !holdRe.containsMatchIn(ans)) yes() else h.say("Okay, I will not.", false, EN)
        }
        h.say(prompt, false, EN)
    }

    private fun pressLater(h: ExtrasHost, labels: List<String>, okMsg: String, failMsg: String) {
        h.runAsync {
            try { Thread.sleep(900) } catch (e: Exception) { }
            val acc = RiyaAccessibility.instance
            var ok = false
            if (acc != null) for (l in labels) { if (acc.tapByLabel(l)) { ok = true; break } }
            h.onMain { h.say(if (ok) okMsg else failMsg, false, EN) }
        }
    }

    private fun launch(h: ExtrasHost, i: Intent): Boolean = try {
        h.ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: Exception) { false }

    private fun screenOk(h: ExtrasHost, acc: RiyaAccessibility, max: Int): String? {
        val pkg = try { acc.foregroundPkg().orEmpty() } catch (e: Exception) { "" }
        if (blockedPkgRe.containsMatchIn(pkg)) { h.say("This looks like a banking or payment app. I will not read it.", false, EN); return null }
        val text = try { acc.screenText(max) } catch (e: Exception) { "" }
        if (text.isBlank()) { h.say("I cannot see any text on this screen. Some apps hide their content.", false, EN); return null }
        if (privateRe.containsMatchIn(text)) { h.say("This screen looks private, so I will not send it anywhere.", false, EN); return null }
        return text
    }

    // ---------------------------------------------------------------- patterns

    private val continueRe = Regex("""^(?:continue|resume|carry on|keep going)(?: (?:the |that |my )?(?:task|autopilot|last task|where you stopped))?$""", IC)
    private val whatDidRe = Regex("""^(?:what did you (?:just )?do|what (?:was|is) the last task|show (?:me )?(?:the )?(?:last )?autopilot (?:log|steps)|autopilot (?:log|history|report))$""", IC)

    private val routineCreateRe = Regex("""^(?:create|save|make|add|new)\s+(?:an?\s+)?routine\s+(?:called\s+|named\s+)?(.{2,24}?)\s*(?:to|that|which|:|,|-)\s+(.+)$""", IC)
    private val routineListRe = Regex("""^(?:list|show|what are|tell me)\s+(?:me\s+)?(?:all\s+)?(?:my\s+)?routines$""", IC)
    private val routineDeleteRe = Regex("""^(?:delete|remove|forget)\s+(?:the\s+|my\s+)?routine\s+(.{2,24})$""", IC)
    private val routineRunRe = Regex("""^(?:run|start|do|execute|begin)\s+(?:my\s+|the\s+)?(.{2,24}?)(?:\s+routine)?$""", IC)

    private val noteAddRe = Regex("""^(?:(?:add|take|save|make|write|create)\s+(?:a\s+)?note(?:\s+(?:that|to|saying))?\s*[:,]?\s+|new note\s*[:,]?\s+|jot(?: down)?\s+)(.+)$""", IC)
    private val noteReadRe = Regex("""^(?:read|show|list|what are)\s+(?:me\s+)?(?:all\s+)?(?:my\s+)?notes$""", IC)
    private val noteClearRe = Regex("""^(?:delete|clear|erase)\s+(?:all\s+)?(?:my\s+)?notes$""", IC)
    private val noteLastRe = Regex("""^(?:delete|remove)\s+(?:the\s+)?last note$""", IC)
    private val listAddRe = Regex("""^add\s+(.+?)\s+to\s+(?:my\s+|the\s+)?$LISTS(?:\s+list)?$""", IC)
    private val listReadRe = Regex("""^(?:read|show|tell me|what(?:'s| is) on|what are|list)\s+(?:me\s+)?(?:my\s+|the\s+)?$LISTS(?:\s+list)?$""", IC)
    private val listClearRe = Regex("""^(?:clear|empty|delete|erase)\s+(?:all\s+)?(?:my\s+|the\s+)?$LISTS(?:\s+list)?$""", IC)
    private val listDoneRe = Regex("""^(?:tick off|check off|cross off|remove|delete|done with|finished)\s+(.+?)\s+(?:from|off|on)\s+(?:my\s+|the\s+)?$LISTS(?:\s+list)?$""", IC)

    private val rewriteRe = Regex("""^(?:please\s+)?(rewrite|rephrase|reword|proofread|polish|improve|shorten|expand|lengthen|simplify|fix(?: the)? grammar(?: in)?|correct(?: the)? grammar(?: in)?|fix spelling(?: in)?)\s+(?:this|it|my (?:text|message|mail|email|writing|reply|post)|the (?:text|message|mail|email|writing|reply|post))\b(?!\s+(?:page|screen|article|website|chat|conversation|document))(.*)$""", IC)
    private val makeItRe = Regex("""^(?:please\s+)?make\s+(?:this|it|my (?:text|message|mail|email|writing|reply|post)|the (?:text|message|mail|email|writing|reply|post))\s+((?:more |a bit |a little |bit )?(?:polite|formal|casual|friendly|short|shorter|longer|professional|simple|simpler|clear|clearer|funny|confident|warm|brief|concise|detailed|better|natural).*)$""", IC)
    private val undoRe = Regex("""^undo(?: that| it| the (?:rewrite|change))?$""", IC)
    private val writeHereRe = Regex("""^(?:write|draft|compose|generate)\s+(?:me\s+)?(?:an?\s+|the\s+)?(.{4,200}?)\s+(?:here|in (?:this|the) (?:box|field|text box|chat|mail|email))$""", IC)
    private val replyHereRe = Regex("""^(?:reply|respond|answer)\s+(?:here|to this(?: message| chat| mail| email| conversation| person)?|in (?:this|the) (?:chat|box|app|conversation))(?:\s+(?:saying|with|that|like)\s+(.+))?$""", IC)

    private val screenAskRe = Regex("""^(?:on|in|from|about)\s+(?:my\s+|this\s+|the\s+)?(?:screen|page|chat|mail|email|article|post|message|app)[,:]?\s+(.{4,})$""", IC)
    private val saveNoteRe = Regex("""^(?:save|add|put|keep|note)\s+(?:this|the|that)\s+(?:page|screen|article|post|mail|email|message|chat)(?:\s+summary)?\s+(?:to|in|into|as)\s+(?:my\s+)?notes?$""", IC)
    private val suggestRe = Regex("""^(?:what can i do (?:here|with this|on this screen)|what should i do (?:here|next|now)|any suggestions?|suggest (?:something|actions?|next steps?))$""", IC)

    private val tapRe = Regex("""^(?:tap|click|touch)\s+(?:on\s+)?(?:the\s+)?(.{2,40}?)(?:\s+button)?$""", IC)
    private val pressRe = Regex("""^press\s+(?:the\s+)?(.{2,40}?)\s+button$""", IC)
    private val swipeRe = Regex("""^swipe\s+(left|right)$""", IC)
    private val scrollRe = Regex("""^scroll\s+(up|down)(?:\s+a\s+(?:bit|little))?$""", IC)

    private val calendarRe = Regex("""^(?:add|create|schedule|set up|put|make|book)\s+(?:an?\s+|the\s+)?(?:(?:calendar\s+)?(?:event|meeting|appointment)|(?:something\s+)?(?:in|on|to)\s+(?:my\s+)?calendar)\s*(.*)$""", IC)
    private val calendarAltRe = Regex("""^(?:add|put)\s+(.+?)\s+(?:to|in|on)\s+(?:my\s+)?calendar$""", IC)
    private val remindRe = Regex("""^remind me\s+(.+)$""", IC)
    private val emailRe = Regex("""^(?:write|draft|compose|send|create)\s+(?:an?\s+)?(?:e-?mail|mail)\s+to\s+(.+?)(?:\s+(?:about|saying|that|regarding|for|telling|asking)\s+(.+))?$""", IC)
    private val navRe = Regex("""^(?:navigate\s+to|navigate|directions?\s+to|route\s+to|take me to|drive to)\s+(.{2,60})$""", IC)

    private val copyLastRe = Regex("""^copy\s+(?:the\s+|your\s+)?(?:last\s+)?(?:answer|reply|response|that)$""", IC)
    private val copyScreenRe = Regex("""^copy\s+(?:this|the)\s+(?:screen|page|text)$""", IC)
    private val pasteRe = Regex("""^paste(?:\s+(?:it|here|that))?$""", IC)
    private val clipRe = Regex("""^(?:read|summari[sz]e|explain|translate)\s+(?:my\s+|the\s+)?clipboard(?:\s+(?:to|in|into)\s+([a-z]+))?$""", IC)
    private val briefRe = Regex("""^(?:brief me|(?:give me )?(?:my )?(?:daily|morning) (?:brief|briefing|summary)|plan my day|what(?:'s| is) my day(?: like)?|what do i have today)$""", IC)

    // ---------------------------------------------------------------- entry point

    @Volatile private var lastOriginal: String? = null
    @Volatile private var lastOriginalAt = 0L

    /** True when the sentence was a Sky command and has been handled. */
    fun handle(c: String, h: ExtrasHost): Boolean {
        val ctx = h.ctx

        // ----- screen overlays (command bar, draw, pinned text, bubble)
        if (SkyOverlay.handle(c, h)) return true

        // ----- autopilot follow-ups
        if (whatDidRe.containsMatchIn(c)) { whatDid(h); return true }
        if (continueRe.containsMatchIn(c) && Autopilot.lastTask.isNotEmpty() && !Autopilot.running) { Autopilot.resume(h); return true }

        // ----- routines
        routineCreateRe.find(c)?.let { m ->
            val name = m.groupValues[1].trim().lowercase()
            val task = m.groupValues[2].trim()
            val r = routines(ctx); r.put(name, task)
            sp(ctx).edit().putString("routines", r.toString()).apply()
            h.say("Routine $name saved. Say run $name to start it.", false, EN); return true
        }
        if (routineListRe.containsMatchIn(c)) {
            val r = routines(ctx)
            h.say(if (r.length() == 0) "You have no routines yet. Say, create routine morning to open weather and read my notifications."
                  else "Your routines: " + r.keys().asSequence().toList().joinToString(", "), false, EN)
            return true
        }
        routineDeleteRe.find(c)?.let { m ->
            val name = m.groupValues[1].trim().lowercase()
            val r = routines(ctx)
            if (r.has(name)) { r.remove(name); sp(ctx).edit().putString("routines", r.toString()).apply(); h.say("Routine $name deleted.", false, EN) }
            else h.say("I do not have a routine called $name.", false, EN)
            return true
        }
        routineRunRe.find(c)?.let { m ->
            val name = m.groupValues[1].trim().lowercase()
            val task = routines(ctx).optString(name)
            if (task.isNotEmpty()) { h.say("Running $name.", false, EN); Autopilot.start(task, h); return true }
        }

        // ----- notes and lists
        noteAddRe.find(c)?.let { m ->
            val l = list(ctx, "notes"); l.add(m.groupValues[1].trim().trimEnd('.')); saveList(ctx, "notes", l)
            h.say("Note saved.", false, EN); return true
        }
        if (noteReadRe.containsMatchIn(c)) {
            val l = list(ctx, "notes")
            h.say(if (l.isEmpty()) "You have no notes." else "You have ${l.size} note${if (l.size > 1) "s" else ""}. " +
                l.takeLast(5).reversed().mapIndexed { i, s -> "${i + 1}: $s" }.joinToString(". "), false, Extras.detectLang(l.joinToString(" ")))
            return true
        }
        if (noteClearRe.containsMatchIn(c)) { saveList(ctx, "notes", emptyList()); h.say("All notes deleted.", false, EN); return true }
        if (noteLastRe.containsMatchIn(c)) {
            val l = list(ctx, "notes")
            if (l.isEmpty()) h.say("You have no notes.", false, EN) else { l.removeAt(l.size - 1); saveList(ctx, "notes", l); h.say("Last note deleted.", false, EN) }
            return true
        }
        listAddRe.find(c)?.let { m ->
            val k = listKey(m.groupValues[2]); val l = list(ctx, k); l.add(m.groupValues[1].trim()); saveList(ctx, k, l)
            h.say("Added to your ${listTitle(k)}.", false, EN); return true
        }
        listReadRe.find(c)?.let { m ->
            val k = listKey(m.groupValues[1]); val l = list(ctx, k)
            h.say(if (l.isEmpty()) "Your ${listTitle(k)} is empty." else "On your ${listTitle(k)}: " + l.joinToString(", "), false, Extras.detectLang(l.joinToString(" ")))
            return true
        }
        listClearRe.find(c)?.let { m ->
            val k = listKey(m.groupValues[1]); saveList(ctx, k, emptyList()); h.say("Your ${listTitle(k)} is cleared.", false, EN); return true
        }
        listDoneRe.find(c)?.let { m ->
            val k = listKey(m.groupValues[2]); val l = list(ctx, k); val key = m.groupValues[1].trim().lowercase()
            val after = l.filter { !it.lowercase().contains(key) }
            if (after.size == l.size) h.say("I did not find that on your ${listTitle(k)}.", false, EN)
            else { saveList(ctx, k, after); h.say("Done, removed it from your ${listTitle(k)}.", false, EN) }
            return true
        }

        // ----- write with AI
        if (undoRe.containsMatchIn(c)) {
            val o = lastOriginal
            if (o != null && System.currentTimeMillis() - lastOriginalAt < 10 * 60_000L) {
                val acc = RiyaAccessibility.instance
                if (acc != null && acc.replaceFocusedText(o)) { lastOriginal = null; h.say("Okay, the old text is back.", false, EN) }
                else h.say("I could not put the old text back. Tap the box first.", false, EN)
                return true
            }
            return false
        }
        rewriteRe.find(c)?.let { writeAssist(c, h); return true }
        makeItRe.find(c)?.let { writeAssist(c, h); return true }
        replyHereRe.find(c)?.let { replyHere(it.groupValues[1].trim(), h); return true }
        writeHereRe.find(c)?.let { writeHere(it.groupValues[1].trim(), h); return true }

        // ----- screen questions
        screenAskRe.find(c)?.let { screenAsk(it.groupValues[1].trim(), h); return true }
        if (saveNoteRe.containsMatchIn(c)) { saveScreenNote(h); return true }
        if (suggestRe.containsMatchIn(c)) { suggest(h); return true }

        // ----- tap / swipe / scroll
        swipeRe.find(c)?.let { m ->
            if (!unlocked(h)) return true
            val acc = accOrSay(h) ?: return true
            acc.agentSwipeSide(m.groupValues[1].lowercase() == "left"); return true
        }
        scrollRe.find(c)?.let { m ->
            if (!unlocked(h)) return true
            val acc = accOrSay(h) ?: return true
            acc.agentScroll(m.groupValues[1].lowercase() == "down"); return true
        }
        (tapRe.find(c) ?: pressRe.find(c))?.let { m -> tapLabel(m.groupValues[1].trim(), h); return true }

        // ----- calendar, reminders, mail, navigation
        calendarRe.find(c)?.let { calendar(it.groupValues[1].trim(), h); return true }
        calendarAltRe.find(c)?.let { calendar(it.groupValues[1].trim(), h); return true }
        remindRe.find(c)?.let { remind(it.groupValues[1].trim(), h); return true }
        emailRe.find(c)?.let { email(it.groupValues[1].trim(), it.groupValues[2].trim(), h); return true }
        navRe.find(c)?.let { m ->
            val dest = m.groupValues[1].trim()
            if (Regex("""^(?:the )?(?:home|home screen|main screen|start)$""", IC).containsMatchIn(dest)) return false
            navigate(dest, h); return true
        }

        // ----- clipboard
        if (copyLastRe.containsMatchIn(c)) { copyLast(h); return true }
        if (copyScreenRe.containsMatchIn(c)) { copyScreen(h); return true }
        if (pasteRe.containsMatchIn(c)) {
            val acc = accOrSay(h) ?: return true
            h.say(if (acc.pasteIntoFocused()) "Pasted." else "I could not paste. Tap a text box first.", false, EN); return true
        }
        clipRe.find(c)?.let { clipboardAi(c, it.groupValues[1].trim(), h); return true }

        // ----- brief
        if (briefRe.containsMatchIn(c)) { brief(h); return true }
        return false
    }

    // ---------------------------------------------------------------- autopilot follow-ups

    private fun whatDid(h: ExtrasHost) {
        if (Autopilot.lastTask.isEmpty()) { h.say("I have not run any autopilot task yet.", false, EN); return }
        val steps = Autopilot.lastLog.takeLast(6)
        val sb = StringBuilder("Last task: ${Autopilot.lastTask}. ")
        if (steps.isNotEmpty()) sb.append("Steps: ").append(steps.joinToString(", ")).append(". ")
        if (Autopilot.lastEnded.isNotEmpty()) sb.append(Autopilot.lastEnded)
        h.say(sb.toString().take(600), false, EN)
    }

    // ---------------------------------------------------------------- write with AI

    private fun writeAssist(instruction: String, h: ExtrasHost) {
        if (!unlocked(h)) return
        val acc = accOrSay(h) ?: return
        val key = keyOrSay(h) ?: return
        val orig = acc.focusedFieldText()
        if (orig.isNullOrBlank()) { h.say("Tap the text box that has your text first, then ask me again.", false, EN); return }
        if (privateRe.containsMatchIn(orig)) { h.say("That text looks private, so I will not send it anywhere.", false, EN); return }
        acc.pinTarget()
        h.status("Rewriting your text")
        val sys = "You edit the user's text exactly as the instruction says. Keep the same language, the same meaning and the same facts. " +
            "Output ONLY the final text: no quotes, no explanations, no markdown, no preface."
        ask(h, key, sys, "Instruction: $instruction\n\nText:\n$orig", 800, 0.3, false) { out ->
            h.status("")
            if (out == null) { h.say("Sorry, I could not rewrite it right now.", false, EN); return@ask }
            val text = clean(out)
            val a = RiyaAccessibility.instance
            if (a != null && a.replaceFocusedText(text)) {
                lastOriginal = orig; lastOriginalAt = System.currentTimeMillis()
                h.say("Done. Say undo to bring the old text back.", false, EN)
            } else h.say("I could not change the text in this app.", false, EN)
        }
    }

    private fun writeHere(what: String, h: ExtrasHost) {
        if (!unlocked(h)) return
        val acc = accOrSay(h) ?: return
        val key = keyOrSay(h) ?: return
        if (acc.focusedFieldText() == null) { h.say("Tap the text box first, then ask me again.", false, EN); return }
        acc.pinTarget()
        h.status("Writing")
        val sys = "You write text for the user to place in a text box. Output ONLY the text itself: no preface, no markdown, no quotes. " +
            "Use the user's language and a natural, ready-to-send tone. No placeholders like [Name]; if a detail is unknown, leave it out."
        ask(h, key, sys, "Write: $what", 600, 0.6, false) { out ->
            h.status("")
            if (out == null) { h.say("Sorry, I could not write that right now.", false, EN); return@ask }
            val a = RiyaAccessibility.instance
            if (a != null && a.insertAtCursor(clean(out))) h.say("Done. Say undo to remove it.", false, EN)
            else h.say("I could not type into this app.", false, EN)
        }
    }

    private fun replyHere(gist: String, h: ExtrasHost) {
        if (!unlocked(h)) return
        val acc = accOrSay(h) ?: return
        val key = keyOrSay(h) ?: return
        val screen = screenOk(h, acc, 3500) ?: return
        if (acc.focusedFieldText() == null) { h.say("Tap the message box first, then ask me again.", false, EN); return }
        acc.pinTarget()
        h.status("Writing a reply")
        val sys = "The user is looking at a chat, mail or comment screen. Write the user's reply to the latest message from the other person. " +
            "Same language and tone as the conversation, short and natural, no emojis unless the chat uses them. Output ONLY the reply text."
        val user = "Screen text:\n$screen\n\nThe user wants to say: " + (if (gist.isEmpty()) "(decide a suitable, polite reply)" else gist)
        ask(h, key, sys, user, 400, 0.5, false) { out ->
            h.status("")
            if (out == null) { h.say("Sorry, I could not write a reply right now.", false, EN); return@ask }
            val text = clean(out)
            val a = RiyaAccessibility.instance
            if (a == null || !a.insertAtCursor(text)) { h.say("I could not type into this app.", false, EN); return@ask }
            confirmThen(h, "I typed this reply: $text. Say yes to send it.") {
                pressLater(h, listOf("send"), "I pressed send.", "I could not find the send button. Please press it yourself.")
            }
        }
    }

    // ---------------------------------------------------------------- screen questions

    private fun screenAsk(question: String, h: ExtrasHost) {
        if (!unlocked(h)) return
        val acc = accOrSay(h) ?: return
        val key = keyOrSay(h) ?: return
        val screen = screenOk(h, acc, 4000) ?: return
        h.status("Reading the screen")
        val sys = "You are ${h.assistantName()}, a voice assistant. Answer the user's question using ONLY the phone screen text below. " +
            "Reply in one to three short spoken sentences, in the user's language, no markdown. If the screen does not say, say so."
        ask(h, key, sys, "Screen text:\n$screen\n\nQuestion: $question", 300, 0.2, false) { out ->
            h.status("")
            if (out == null) h.say("Sorry, I could not answer that right now.", false, EN)
            else h.say(clean(out), true, Extras.detectLang(out))
        }
    }

    private fun saveScreenNote(h: ExtrasHost) {
        if (!unlocked(h)) return
        val acc = accOrSay(h) ?: return
        val key = keyOrSay(h) ?: return
        val screen = screenOk(h, acc, 4000) ?: return
        val app = try { acc.foregroundPkg().orEmpty() } catch (e: Exception) { "" }
        h.status("Saving a summary")
        ask(h, key, "Summarize this phone screen for a personal note in two or three short sentences. Plain text, no markdown.", screen, 250, 0.2, false) { out ->
            h.status("")
            if (out == null) { h.say("Sorry, I could not summarize it right now.", false, EN); return@ask }
            val l = list(h.ctx, "notes"); l.add("Screen note" + (if (app.isNotEmpty()) " ($app)" else "") + ": " + clean(out)); saveList(h.ctx, "notes", l)
            h.say("Saved a summary of this screen to your notes.", false, EN)
        }
    }

    private fun suggest(h: ExtrasHost) {
        if (!unlocked(h)) return
        val acc = accOrSay(h) ?: return
        val key = keyOrSay(h) ?: return
        val screen = screenOk(h, acc, 3000) ?: return
        val sys = "You are ${h.assistantName()}, a phone voice assistant that can summarize or translate the screen, reply to chats, add calendar events, " +
            "set reminders, save notes, copy text and operate apps on autopilot. Looking at the screen text, suggest at most three useful things the user could say, " +
            "as short commands. Speak them in one or two sentences. No markdown."
        ask(h, key, sys, screen, 200, 0.4, false) { out ->
            if (out == null) h.say("Sorry, I have no ideas right now.", false, EN) else h.say(clean(out), true, Extras.detectLang(out))
        }
    }

    // ---------------------------------------------------------------- tap by name

    private fun tapLabel(label: String, h: ExtrasHost) {
        if (!unlocked(h)) return
        val acc = accOrSay(h) ?: return
        val pkg = try { acc.foregroundPkg().orEmpty() } catch (e: Exception) { "" }
        if (blockedPkgRe.containsMatchIn(pkg)) { h.say("This looks like a banking or payment app. I will not press things in it.", false, EN); return }
        val screen = try { acc.screenText(3000) } catch (e: Exception) { "" }
        if (privateRe.containsMatchIn(screen)) { h.say("This screen looks private, so I will not press anything.", false, EN); return }
        fun press() {
            h.runAsync {
                val ok = RiyaAccessibility.instance?.tapByLabel(label) == true
                h.onMain { h.say(if (ok) "Done." else "I could not find $label on the screen.", false, EN) }
            }
        }
        if (riskyRe.containsMatchIn(label)) confirmThen(h, "I am about to press $label. Say yes to continue.") { press() } else press()
    }

    // ---------------------------------------------------------------- calendar, reminders, mail, navigation

    private fun openCalendar(h: ExtrasHost, title: String, start: Long, end: Long, loc: String, allDay: Boolean): Boolean {
        val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
        if (loc.isNotEmpty()) i.putExtra(CalendarContract.Events.EVENT_LOCATION, loc)
        return launch(h, i)
    }

    private fun calendar(details: String, h: ExtrasHost) {
        if (details.isBlank()) {
            h.expectAnswer(15000L) { a -> calendar(a.trim(), h) }
            h.say("What is the event, and when?", false, EN); return
        }
        if (!unlocked(h)) return
        val key = keyOrSay(h) ?: return
        h.status("Making the event")
        val sys = "Turn the request into a calendar event. Reply with JSON only: {\"title\":\"short title\",\"start\":\"yyyy-MM-dd'T'HH:mm\"," +
            "\"end\":\"yyyy-MM-dd'T'HH:mm or empty\",\"location\":\"or empty\",\"all_day\":true or false}. " +
            "Use the given Now to resolve words like tomorrow, Friday or next week. If no time is given use 09:00. If no date is given use today, or tomorrow if that time has passed."
        ask(h, key, sys, "Now: ${nowText()}\nRequest: $details", 200, 0.1, true) { out ->
            h.status("")
            val j = js(out)
            val start = j?.let { parseTime(it.optString("start")) }
            if (j == null || start == null) { h.say("Sorry, I could not understand the date. Try again with the day and time.", false, EN); return@ask }
            val title = j.optString("title").ifBlank { "Event" }
            val allDay = j.optBoolean("all_day", false)
            val end = parseTime(j.optString("end")).takeIf { it != null && it > start } ?: (start + 3600_000L)
            if (!openCalendar(h, title, start, end, j.optString("location"), allDay)) { h.say("I could not open the calendar app.", false, EN); return@ask }
            confirmThen(h, "I opened your calendar with $title on ${spoken(start)}. Say yes to save it.") {
                pressLater(h, listOf("save", "done"), "Saved.", "I could not find the save button. Please press it yourself.")
            }
        }
    }

    private fun remind(what: String, h: ExtrasHost) {
        val key = keyOrSay(h) ?: return
        val sys = "Turn the request into a reminder. Reply with JSON only: {\"message\":\"what to remind, short, without the time\",\"at\":\"yyyy-MM-dd'T'HH:mm\"}. " +
            "Use the given Now to resolve times. If only a clock time is given choose its next occurrence; if a delay like 'in 20 minutes' is given add it to Now."
        ask(h, key, sys, "Now: ${nowText()}\nRequest: $what", 120, 0.1, true) { out ->
            val j = js(out)
            val at = j?.let { parseTime(it.optString("at")) }
            val msg = j?.optString("message").orEmpty().ifBlank { "Reminder" }
            val delta = if (at == null) -1L else at - System.currentTimeMillis()
            if (j == null || at == null || delta <= 0) { h.say("Sorry, I could not understand when. Say for example, remind me to call mom at 6 pm.", false, EN); return@ask }
            when {
                delta < 3600_000L -> {
                    val i = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, (delta / 1000L).toInt().coerceAtLeast(5))
                        .putExtra(AlarmClock.EXTRA_MESSAGE, msg).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    h.say(if (launch(h, i)) "Okay, I will remind you to $msg in ${(delta / 60_000L).coerceAtLeast(1)} minutes." else "I could not set the reminder.", false, EN)
                }
                delta < 23 * 3600_000L -> {
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = at }
                    val i = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, cal.get(java.util.Calendar.HOUR_OF_DAY))
                        .putExtra(AlarmClock.EXTRA_MINUTES, cal.get(java.util.Calendar.MINUTE))
                        .putExtra(AlarmClock.EXTRA_MESSAGE, msg).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    h.say(if (launch(h, i)) "Okay, I will remind you to $msg at ${SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(at))}." else "I could not set the reminder.", false, EN)
                }
                else -> {
                    if (!unlocked(h)) return@ask
                    if (!openCalendar(h, msg, at, at + 1800_000L, "", false)) { h.say("I could not open the calendar app.", false, EN); return@ask }
                    confirmThen(h, "That is more than a day away, so I opened your calendar for ${spoken(at)}. Say yes to save it.") {
                        pressLater(h, listOf("save", "done"), "Saved.", "I could not find the save button. Please press it yourself.")
                    }
                }
            }
        }
    }

    private fun emailFor(c: Context, name: String): String? = try {
        if (name.contains("@")) name.replace(" ", "") else {
            c.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                ContactsContract.CommonDataKinds.Email.DISPLAY_NAME + " LIKE ?", arrayOf("%$name%"), null
            )?.use { cur -> if (cur.moveToFirst()) cur.getString(0) else null }
        }
    } catch (e: Exception) { null }

    private fun email(to: String, gist: String, h: ExtrasHost) {
        if (gist.isBlank()) {
            h.expectAnswer(20000L) { a -> email(to, a.trim(), h) }
            h.say("What should the mail say?", false, EN); return
        }
        if (!unlocked(h)) return
        val key = keyOrSay(h) ?: return
        h.status("Writing the mail")
        val sys = "Write a short, polite email for the user. Reply with JSON only: {\"subject\":\"...\",\"body\":\"...\"}. " +
            "Use the user's language. Start with a greeting using the recipient's name, end with a short closing such as Regards, and NO name placeholder (leave the sender name out)."
        ask(h, key, sys, "Recipient: $to\nWhat to say: $gist", 500, 0.5, true) { out ->
            h.status("")
            val j = js(out)
            if (j == null || j.optString("body").isBlank()) { h.say("Sorry, I could not write the mail right now.", false, EN); return@ask }
            val subject = j.optString("subject"); val body = j.optString("body")
            val addr = emailFor(h.ctx, to)
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body)
            if (addr != null) i.putExtra(Intent.EXTRA_EMAIL, arrayOf(addr))
            if (!launch(h, i)) { h.say("I could not open a mail app.", false, EN); return@ask }
            val noAddr = if (addr == null) " I did not find an email address for $to, so please type it." else ""
            if (addr == null) h.say("The mail is drafted with the subject $subject.$noAddr", false, EN)
            else confirmThen(h, "The mail to $to is ready, subject $subject. Say yes to send it.") {
                pressLater(h, listOf("send"), "I pressed send.", "I could not find the send button. Please press it yourself.")
            }
        }
    }

    private fun navigate(dest: String, h: ExtrasHost) {
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(dest))).setPackage("com.google.android.apps.maps")
        val ok = launch(h, maps) || launch(h, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(dest))))
        h.say(if (ok) "Starting navigation to $dest." else "I could not open a maps app.", false, EN)
    }

    // ---------------------------------------------------------------- clipboard

    private fun setClip(h: ExtrasHost, text: String): Boolean = try {
        (h.ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("riya", text)); true
    } catch (e: Exception) { false }

    private fun copyLast(h: ExtrasHost) {
        val last = Extras.loadHistory(h.ctx).lastOrNull { it.first != "user" }?.second
        if (last.isNullOrBlank()) { h.say("I have no answer to copy yet.", false, EN); return }
        h.say(if (setClip(h, last)) "Copied my last answer." else "I could not copy it.", false, EN)
    }

    private fun copyScreen(h: ExtrasHost) {
        if (!unlocked(h)) return
        val acc = accOrSay(h) ?: return
        val text = screenOk(h, acc, 6000) ?: return
        h.say(if (setClip(h, text)) "Copied the text on this screen." else "I could not copy it.", false, EN)
    }

    private fun clipboardAi(c: String, lang: String, h: ExtrasHost) {
        val key = keyOrSay(h) ?: return
        val clip = try {
            (h.ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(h.ctx)?.toString()
        } catch (e: Exception) { null }
        if (clip.isNullOrBlank()) {
            h.say("I cannot see the clipboard. Android only lets an app read it while that app is in front. Try the command: copy this page, or: on this screen, summarize it.", false, EN); return
        }
        if (privateRe.containsMatchIn(clip) || sensitiveRe.containsMatchIn(clip)) { h.say("The clipboard looks private, so I will not send it anywhere.", false, EN); return }
        val verb = Regex("""^(\w+)""").find(c)?.groupValues?.get(1)?.lowercase() ?: "summarize"
        val sys = "You are ${h.assistantName()}. " + when {
            verb.startsWith("translate") -> "Translate the text to ${lang.ifEmpty { "English" }}."
            verb.startsWith("explain") -> "Explain the text simply."
            else -> "Summarize the text."
        } + " Reply in one to four short spoken sentences, no markdown."
        ask(h, key, sys, clip.take(4000), 400, 0.2, false) { out ->
            if (out == null) h.say("Sorry, I could not do that right now.", false, EN) else h.say(clean(out), true, Extras.detectLang(out))
        }
    }

    // ---------------------------------------------------------------- daily brief

    private fun brief(h: ExtrasHost) {
        val ctx = h.ctx
        val now = SimpleDateFormat("EEEE d MMMM, h:mm a", Locale.ENGLISH).format(Date())
        val todo = list(ctx, "todo")
        val notes = list(ctx, "notes")
        val notifs = if (!h.isLocked() && RiyaNotifications.connected)
            RiyaNotifications.snapshot().filter { !it.read && !sensitiveRe.containsMatchIn(it.title + " " + it.text) }.takeLast(8)
        else emptyList()
        val facts = StringBuilder("Now: $now.\n")
        facts.append("To-do list: ").append(if (todo.isEmpty()) "empty" else todo.joinToString(", ")).append(".\n")
        facts.append("Saved notes: ${notes.size}.\n")
        if (notifs.isNotEmpty()) facts.append("New notifications:\n").append(notifs.joinToString("\n") { "- " + (it.app + " " + it.title + ": " + it.text).take(160) })
        val key = h.geminiKey()
        if (key.isEmpty()) {
            h.say("It is $now. " + (if (todo.isEmpty()) "Your to-do list is empty. " else "On your to-do list: ${todo.joinToString(", ")}. ") +
                (if (notifs.isNotEmpty()) "You have ${notifs.size} new notifications." else ""), false, EN)
            return
        }
        h.status("Preparing your brief")
        ask(h, key, "You are ${h.assistantName()}, a friendly voice assistant. Give the user a short spoken daily brief in three to five sentences from these facts: " +
            "the date and time, the to-do list, and any notifications that probably need attention. No markdown, no lists, no emojis.", facts.toString(), 350, 0.4, false) { out ->
            h.status("")
            if (out == null) h.say("It is $now. You have ${todo.size} things on your to-do list.", false, EN)
            else h.say(clean(out), false, Extras.detectLang(out))
        }
    }
}
