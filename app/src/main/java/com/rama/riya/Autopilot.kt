package com.rama.riya

import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * AUTOPILOT: Riya's version of OpenAI's Skydive. You say a task, Riya looks at the screen (Accessibility),
 * asks Gemini for the next single action, does it, looks again, and repeats until done.
 *   "Riya, autopilot open Gmail and write a mail to Ramu saying I will be late"
 *   "Riya, autopilot turn on dark mode in settings"
 * You stay in control: the main screen shows each step, "stop" cancels at once, and it ends by itself after 15 steps / 2 minutes.
 * Safety checks run BEFORE every action: banking / payment apps and private screens (password, PIN, OTP, card, UPI) are refused,
 * passwords are never typed, and risky buttons (send, post, pay, buy, delete, call ...) need your spoken "yes".
 * Screen text goes to Gemini only while a task runs. Nothing is saved.
 */
object Autopilot {
    private const val EN = "en-IN"
    private const val MAX_STEPS = 100
    private const val MAX_MS = 20 * 60_000L
    private val IC = RegexOption.IGNORE_CASE

    @Volatile private var runId = 0
    @Volatile var running = false
        private set

    fun cancel() { if (running) { runId++; running = false } }

    /** v2.26: what the last task did, so you can ask \"what did you just do\" or say \"continue\". */
    @Volatile var lastTask: String = ""
        private set
    @Volatile var lastLog: List<String> = emptyList()
        private set
    @Volatile var lastEnded: String = ""
        private set

    /** Starts the last task again, telling Gemini what was already done. */
    fun resume(h: ExtrasHost) {
        if (lastTask.isEmpty()) { h.say("I have no earlier task to continue.", false, EN); return }
        val done = if (lastLog.isEmpty()) "" else " (already done: " + lastLog.takeLast(8).joinToString("; ") + ". Continue from the current screen.)"
        start(lastTask + done, h, lastTask)
    }

    private val privateRe = Regex("\\b(upi|upi pin|enter (?:your )?pin|password|passcode|otp|one[- ]time|cvv|card number|net ?banking|debit card|credit card|account number|ifsc|pay now|proceed to pay|payment)\\b", IC)
    private val blockedPkgRe = Regex("(bank|paytm|phonepe|paisa|gpay|bhim|upi|wallet|\\.sbi|hdfc|icici|axis|kotak|cred\\b|amazonpay|mobikwik|freecharge|payments)", IC)
    // money buttons are never pressed, not even after a yes
    private val payRe = Regex("""(?:^|\bto\s+)(?:pay|transfer)\b""", RegexOption.IGNORE_CASE)
    private val riskyRe = Regex("(?:^|\\b(?:to|and|yes,?)\\s+)(send|post|publish|submit|tweet|share|pay|buy|order|place order|purchase|checkout|confirm|delete|remove|uninstall|transfer|book|sign out|log out|logout|reset|erase|call|dial|accept|install)\\b", IC)
    private val secretFieldRe = Regex("(password|passcode|pin|otp|cvv|card|secret)", IC)
    private val yesRe = Regex("^(?:yes|yeah|yep|ya|haa|ha|ok|okay|confirm|sure|do it|go ahead|continue|proceed)\\b", IC)
    // "okay, cancel that" or "ok but change it" is not a yes
    private val holdRe = Regex("""\b(no|not|don'?t|cancel|stop|wait|never|but|change|instead|vaddu|nahi|mat)\b|n't\b""", RegexOption.IGNORE_CASE)

    private const val SYS =
        "You operate an Android phone for the user, ONE step at a time, by looking at a numbered list of what is on the screen. " +
        "Reply with JSON only: {\"action\":\"click|long_press|type|scroll|swipe|back|home|open|wait|done|fail|ask\",\"index\":number,\"text\":\"text to type\"," +
        "\"direction\":\"down|up|left|right\",\"app\":\"app name to open\",\"say\":\"one short spoken sentence in the user's language\"}. " +
        "Rules: choose the single best next action. click, long_press and type use the [index] from the list; type only works on 'input' items. " +
        "scroll moves the list up or down; swipe (direction left or right) changes pages, tabs or cards. long_press opens context menus or selects text. " +
        "Use open to start another app. When you must write a message or email, compose the text yourself in the user's language and use type. " +
        "Use done (with say: what you did) as soon as the task is complete, fail (with say: why) if it cannot be done, ask (with say: your question) if you need more information. " +
        "Prefer the fewest steps. Never enter passwords, PINs, OTPs, card or bank details, and never press a pay or transfer button. " +
        "If the screen did not change after your last action, try something different. " +
        "Use done only when the screen shows the task is really complete."

    fun start(task: String, h: ExtrasHost, remember: String = task) {
        if (running) { h.say("I am already working on something. Say stop first.", false, EN); return }
        if (h.isLocked()) { h.say("Please unlock your phone first.", false, EN); return }
        val acc = RiyaAccessibility.instance
        if (acc == null) { h.say("Please turn on Riya in Accessibility settings first.", false, EN); return }
        val key = h.geminiKey()
        if (key.isEmpty()) { h.say("Autopilot needs a Gemini key in the app.", false, EN); return }
        if (task.trim().length < 3) { h.say("Tell me the task, for example: autopilot turn on dark mode.", false, EN); return }
        val my = ++runId
        running = true
        lastTask = remember.trim()
        lastLog = emptyList()
        lastEnded = ""
        NetQuality.warmIfCold()
        h.status("Autopilot: $task")
        h.say("Autopilot on. Say stop any time.", false, EN)
        Thread {
            try { loop(task.trim(), h, my, key) }
            catch (e: Exception) { finish(h, my, "Sorry, something went wrong, so I stopped.") }
            finally { if (runId == my) running = false }
        }.start()
    }

    private fun alive(my: Int) = running && runId == my

    private fun sleep(ms: Long) { try { Thread.sleep(ms) } catch (e: InterruptedException) { } }

    private fun finish(h: ExtrasHost, my: Int, msg: String) {
        if (!alive(my)) return
        running = false
        lastEnded = msg
        h.onMain {
            h.status("")
            h.say(msg, false, Extras.detectLang(msg))
        }
    }

    private fun confirm(h: ExtrasHost, my: Int, what: String): Boolean {
        val latch = CountDownLatch(1)
        val ok = AtomicBoolean(false)
        h.onMain {
            h.expectAnswer(20000L) { ans -> ok.set(yesRe.containsMatchIn(ans.trim()) && !holdRe.containsMatchIn(ans)); latch.countDown() }
            h.say("$what. Say yes to continue.", false, EN)
        }
        val end = System.currentTimeMillis() + 22000L
        while (alive(my) && System.currentTimeMillis() < end) { if (latch.await(250, TimeUnit.MILLISECONDS)) break }
        return ok.get() && alive(my)
    }

    private fun loop(task: String, h: ExtrasHost, my: Int, key: String) {
        val acc = RiyaAccessibility.instance ?: return finish(h, my, "Accessibility is off, so I stopped.")
        val t0 = System.currentTimeMillis()
        val hist = ArrayList<String>()
        lastLog = hist
        var steps = 0
        var emptyScreens = 0
        var badReplies = 0
        val recent = ArrayDeque<String>()
        while (alive(my)) {
            if (steps >= MAX_STEPS || System.currentTimeMillis() - t0 > MAX_MS) {
                finish(h, my, "I stopped after $steps steps. Tell me if you want me to continue."); return
            }
            if (h.isLocked()) { finish(h, my, "The phone locked, so I stopped. Unlock it and say continue."); return }
            val pkg = acc.foregroundPkg().orEmpty()
            if (blockedPkgRe.containsMatchIn(pkg)) { finish(h, my, "This looks like a banking or payment app. I will not operate it."); return }
            val nodes = acc.agentSnapshot(45)
            if (nodes.isEmpty()) {
                if (++emptyScreens >= 3) { finish(h, my, "I cannot see anything to work with on this screen."); return }
                sleep(700); continue
            }
            emptyScreens = 0
            val screen = nodes.mapIndexed { i, n -> "[$i] ${n.kind} \"${n.label}\"" }.joinToString("\n")
            if (privateRe.containsMatchIn(screen)) { finish(h, my, "This screen looks private or like a payment, so I stopped."); return }
            val prompt = "Task: $task\nCurrent app: $pkg\nSteps done so far: " +
                (if (hist.isEmpty()) "none" else hist.takeLast(10).joinToString("; ")) + "\nScreen:\n$screen"
            val raw = GeminiBrain.generate(key, SYS, prompt, 180, 0.1, true)
            if (!alive(my)) return
            val a = try {
                JSONObject((raw ?: "").trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
            } catch (e: Exception) { null }
            if (a == null) {
                if (++badReplies >= 3) { finish(h, my, "I could not get an answer from Google. Check the internet, then say continue."); return }
                sleep(700L * badReplies); continue
            }
            badReplies = 0
            val action = a.optString("action").lowercase()
            val idx = a.optInt("index", -1)
            val say = a.optString("say").trim()
            steps++
            // the same action on the same screen for the third time means it is stuck
            val mark = "$pkg|$screen|$action|$idx|${a.optString("text")}|${a.optString("direction")}|${a.optString("app")}"
            recent.addLast(mark)
            if (recent.size > 12) recent.removeFirst()
            if (recent.count { it == mark } >= 3 && action != "done" && action != "fail" && action != "ask") {
                finish(h, my, "I am stuck on this screen, so I stopped."); return
            }
            when (action) {
                "done" -> { finish(h, my, say.ifBlank { "Done." }); return }
                "fail" -> { finish(h, my, say.ifBlank { "Sorry, I could not do that." }); return }
                "ask" -> { finish(h, my, say.ifBlank { "I need more information." }); return }
                "click" -> {
                    val n = nodes.getOrNull(idx)
                    if (n == null) { hist.add("bad index"); continue }
                    if (payRe.containsMatchIn(n.label)) { finish(h, my, "This is the payment step. Please check it and pay yourself."); return }
                    if (riskyRe.containsMatchIn(n.label)) {
                        h.status("Autopilot: waiting for your yes to press \u201c${n.label}\u201d")
                        if (!confirm(h, my, "I am about to press ${n.label}")) { finish(h, my, "Okay, I stopped before pressing it."); return }
                    }
                    h.status("Autopilot step $steps: press \u201c${n.label}\u201d")
                    val ok = acc.agentClick(idx)
                    hist.add((if (ok) "pressed " else "could not press ") + "\"${n.label}\"")
                    acc.waitForUi(1800)
                }
                "type" -> {
                    val n = nodes.getOrNull(idx)
                    val text = a.optString("text")
                    if (n == null || n.kind != "input" || text.isEmpty()) { hist.add("bad type action"); continue }
                    if (secretFieldRe.containsMatchIn(n.label)) { finish(h, my, "That box looks like a password or code field. I will not type into it."); return }
                    h.status("Autopilot step $steps: typing")
                    val ok = acc.agentType(idx, text)
                    hist.add((if (ok) "typed into " else "could not type into ") + "\"${n.label}\"")
                    acc.waitForUi(900)
                }
                "long_press" -> {
                    val n = nodes.getOrNull(idx)
                    if (n == null) { hist.add("bad index"); continue }
                    if (riskyRe.containsMatchIn(n.label)) { hist.add("skipped risky item"); continue }
                    h.status("Autopilot step $steps: hold \u201c${n.label}\u201d")
                    val ok = acc.agentLongPress(idx)
                    hist.add((if (ok) "held " else "could not hold ") + "\"${n.label}\"")
                    acc.waitForUi(1200)
                }
                "swipe" -> {
                    val left = a.optString("direction").lowercase() == "left"
                    h.status("Autopilot step $steps: swipe ${if (left) "left" else "right"}")
                    acc.agentSwipeSide(left)
                    hist.add("swiped " + (if (left) "left" else "right"))
                    acc.waitForUi(1000)
                }
                "scroll" -> {
                    val down = a.optString("direction").lowercase() != "up"
                    h.status("Autopilot step $steps: scroll ${if (down) "down" else "up"}")
                    acc.agentScroll(down)
                    hist.add("scrolled " + (if (down) "down" else "up"))
                    acc.waitForUi(1000)
                }
                "back" -> { h.status("Autopilot step $steps: back"); acc.agentBack(); hist.add("went back"); acc.waitForUi(1200) }
                "home" -> { h.status("Autopilot step $steps: home"); acc.agentHome(); hist.add("went home"); acc.waitForUi(1200) }
                "open" -> {
                    val app = a.optString("app").trim()
                    if (app.isEmpty()) { hist.add("open without app name"); continue }
                    if (blockedPkgRe.containsMatchIn(app)) { finish(h, my, "I will not open banking or payment apps."); return }
                    h.status("Autopilot step $steps: open $app")
                    val before = acc.foregroundPkg()
                    val opened = CountDownLatch(1)
                    val res = AtomicBoolean(false)
                    h.onMain { res.set(h.openApp(app)); opened.countDown() }
                    opened.await(3, TimeUnit.SECONDS)
                    hist.add(if (res.get()) "opened $app" else "could not find app $app")
                    // wait until the new app is really in front (usually 0.3-1.5 s), then until it has drawn its screen
                    val tEnd = System.currentTimeMillis() + 3500L
                    while (alive(my) && System.currentTimeMillis() < tEnd && acc.foregroundPkg() == before) sleep(80)
                    acc.waitForUi(1800)
                }
                else -> { hist.add("waited"); sleep(900) }
            }
            // the same thing three times in a row = stuck
            if (hist.size >= 3 && hist.takeLast(3).toSet().size == 1) { finish(h, my, "I seem to be stuck, so I stopped."); return }
        }
    }
}
