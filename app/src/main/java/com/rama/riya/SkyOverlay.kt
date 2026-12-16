package com.rama.riya

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Base64
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/** Freehand marker layer: every finger stroke is kept so it can be drawn on the screen and on a screenshot. */
class SkyDrawView(ctx: Context) : View(ctx) {
    class Stroke(val path: Path, val color: Int)

    val strokes = ArrayList<Stroke>()
    var color: Int = 0xFFFF1744.toInt()
    var onChange: (() -> Unit)? = null
    private var cur: Stroke? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun drawStrokes(c: Canvas) {
        paint.strokeWidth = 5f * resources.displayMetrics.density
        for (s in strokes) { paint.color = s.color; c.drawPath(s.path, paint) }
    }

    override fun onDraw(canvas: Canvas) { drawStrokes(canvas) }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val p = Path()
                p.moveTo(e.x, e.y)
                val s = Stroke(p, color)
                strokes.add(s)
                cur = s
            }
            MotionEvent.ACTION_MOVE -> cur?.path?.lineTo(e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                cur?.path?.lineTo(e.x + 0.1f, e.y)
                cur = null
                onChange?.invoke()
            }
        }
        invalidate()
        return true
    }

    fun undo() { if (strokes.isNotEmpty()) strokes.removeAt(strokes.size - 1); invalidate() }
    fun clearAll() { strokes.clear(); invalidate() }
}

/**
 * v2.27 SCREEN OVERLAYS (all drawn by the accessibility service, so no extra permission):
 *  - Command bar: type a command or type text into the app you were in.
 *  - Draw on screen: circle / underline / scribble something, then ask about it (needs Android 11+ for the screenshot).
 *  - Pinned text: sticky notes that float over every app.
 *  - Floating bubble: tap = command bar, hold = draw.
 * Nothing leaves the phone until you press Ask; banking / payment apps and private screens are refused.
 */
object SkyOverlay {
    private const val EN = "en-IN"
    private val IC = RegexOption.IGNORE_CASE
    private val main = Handler(Looper.getMainLooper())

    private var bar: View? = null
    private var draw: SkyDrawView? = null
    private var drawBar: View? = null
    private var answerCard: View? = null
    private var bubble: View? = null
    private val pins = ArrayList<View>()
    private val palette = intArrayOf(0xFFFF1744.toInt(), 0xFFFFD600.toInt(), 0xFF00E676.toInt(), 0xFF2979FF.toInt(), 0xFFFFFFFF.toInt())
    private var paletteAt = 0

    private val privateRe = Regex("""\b(upi pin|enter (?:your )?pin|password|passcode|otp|one[- ]time|cvv|card number|net ?banking|netbanking|account number|ifsc)\b""", IC)
    private val blockedPkgRe = Regex("""(bank|paytm|phonepe|paisa|gpay|bhim|upi|wallet|\.sbi|hdfc|icici|axis|kotak|cred\b|amazonpay|mobikwik|freecharge|payments)""", IC)

    // ---------------------------------------------------------------- small helpers

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    private fun wm(c: Context) = c.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }

    private fun lp(w: Int, h: Int, flags: Int, gravity: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT
    ).apply { this.gravity = gravity }

    private fun add(c: Context, v: View, p: WindowManager.LayoutParams): Boolean = try { wm(c).addView(v, p); true } catch (e: Exception) { false }
    private fun remove(c: Context, v: View?) { if (v != null) try { wm(c).removeView(v) } catch (e: Exception) { } }

    private fun chip(c: Context, label: String, bg: Int, onTap: () -> Unit): TextView = TextView(c).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 13f
        gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(c, 8), dp(c, 9), dp(c, 8), dp(c, 9))
        background = round(bg, dp(c, 18).toFloat())
        setOnClickListener { onTap() }
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(c, 3), 0, dp(c, 3), 0) }
    }

    private fun input(c: Context, hintText: String): EditText = EditText(c).apply {
        hint = hintText
        setTextColor(Color.WHITE)
        setHintTextColor(0x99FFFFFF.toInt())
        textSize = 16f
        maxLines = 3
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        imeOptions = EditorInfo.IME_ACTION_SEND
        background = round(0x22FFFFFF, dp(c, 14).toFloat())
        setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8))
    }

    private fun showKeyboard(c: Context, e: EditText) {
        e.requestFocus()
        e.postDelayed({
            try { (c.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(e, InputMethodManager.SHOW_IMPLICIT) } catch (x: Exception) { }
        }, 200)
    }

    private fun panel(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = round(0xF2202124.toInt(), dp(c, 22).toFloat())
        setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12))
    }

    private fun row(c: Context): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(c, 8) }
    }

    fun hasStrokes(): Boolean = (draw?.strokes?.isNotEmpty() == true)

    // ---------------------------------------------------------------- command bar

    fun showBar() {
        val svc = RiyaAccessibility.instance ?: return
        main.post {
            hideBar(svc)
            svc.pinTarget()                                   // remember the text box you were in, for "Type in app"
            val root = panel(svc)
            val box = input(svc, "Type a command, or text for the app")
            root.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val r = row(svc)
            fun text() = box.text.toString().trim()
            val ask = { val t = text(); if (t.isNotEmpty()) { hideBar(svc); RiyaService.submit(t) } }
            r.addView(chip(svc, "Ask Riya", 0xFF4285F4.toInt()) { ask() })
            r.addView(chip(svc, "Type in app", 0xFF34A853.toInt()) {
                val t = text()
                if (t.isNotEmpty()) {
                    hideBar(svc)
                    main.postDelayed({
                        val a = RiyaAccessibility.instance
                        if (a == null || !a.insertAtCursor(t)) RiyaService.speak("I could not type it. Tap the text box in the app first.", EN)
                    }, 300)
                }
            })
            r.addView(chip(svc, "Draw", 0xFF8B6CFF.toInt()) { hideBar(svc); startDraw() })
            r.addView(chip(svc, "\u2715", 0xFF5F6368.toInt()) { hideBar(svc) })
            root.addView(r)
            box.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { ask(); true } else false }
            val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, Gravity.BOTTOM)
            p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            p.horizontalMargin = 0.02f
            if (add(svc, root, p)) { bar = root; showKeyboard(svc, box) }
        }
    }

    private fun hideBar(svc: Context) { remove(svc, bar); bar = null }

    // ---------------------------------------------------------------- draw on screen

    fun startDraw() {
        val svc = RiyaAccessibility.instance ?: return
        main.post {
            closeDraw(svc)
            val dv = SkyDrawView(svc)
            dv.color = palette[paletteAt % palette.size]
            val dp0 = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, Gravity.TOP or Gravity.START)
            if (!add(svc, dv, dp0)) { RiyaService.speak("I could not draw on the screen.", EN); return@post }
            draw = dv

            val root = panel(svc)
            val box = input(svc, "Ask about what you marked (or leave empty)")
            root.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val r = row(svc)
            r.addView(chip(svc, "Ask", 0xFF4285F4.toInt()) { askAboutMarks(box.text.toString().trim()) })
            r.addView(chip(svc, "Color", 0xFFEA4335.toInt()) { paletteAt++; dv.color = palette[paletteAt % palette.size] })
            r.addView(chip(svc, "Undo", 0xFF5F6368.toInt()) { dv.undo() })
            r.addView(chip(svc, "Keep", 0xFF34A853.toInt()) { keepDrawing(svc) })
            r.addView(chip(svc, "\u2715", 0xFF5F6368.toInt()) { closeDraw(svc) })
            root.addView(r)
            box.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { askAboutMarks(box.text.toString().trim()); true } else false }
            val bp = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, Gravity.TOP)
            bp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
            bp.horizontalMargin = 0.02f
            bp.y = dp(svc, 28)
            if (add(svc, root, bp)) drawBar = root
        }
    }

    /** Toolbar goes away, the drawing stays on screen and lets touches through. */
    private fun keepDrawing(svc: Context) {
        remove(svc, drawBar); drawBar = null
        val dv = draw ?: return
        try {
            val p = dv.layoutParams as WindowManager.LayoutParams
            p.flags = p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            wm(svc).updateViewLayout(dv, p)
        } catch (e: Exception) { }
    }

    private fun closeDraw(svc: Context) {
        remove(svc, drawBar); drawBar = null
        remove(svc, draw); draw = null
        remove(svc, answerCard); answerCard = null
    }

    fun clearAll() {
        val svc = RiyaAccessibility.instance ?: return
        main.post {
            closeDraw(svc); hideBar(svc)
            for (v in pins) remove(svc, v)
            pins.clear()
        }
    }

    // ---------------------------------------------------------------- ask about the marked screen

    private fun captureScreen(svc: RiyaAccessibility, cb: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { cb(null); return }
        try {
            svc.takeScreenshot(Display.DEFAULT_DISPLAY, svc.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    var out: Bitmap? = null
                    try {
                        val hb = result.hardwareBuffer
                        val hw = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                        out = hw?.copy(Bitmap.Config.ARGB_8888, true)
                        hb.close()
                    } catch (e: Exception) { out = null }
                    cb(out)
                }
                override fun onFailure(errorCode: Int) { cb(null) }
            })
        } catch (e: Exception) { cb(null) }
    }

    fun askAboutMarks(question: String) {
        val svc = RiyaAccessibility.instance ?: return
        val key = RiyaService.keyNow()
        if (key.isEmpty()) { RiyaService.speak("I need a Gemini key in the app for this.", EN); return }
        val pkg = try { svc.foregroundPkg().orEmpty() } catch (e: Exception) { "" }
        val txt = try { svc.screenText(2500) } catch (e: Exception) { "" }
        if (blockedPkgRe.containsMatchIn(pkg) || privateRe.containsMatchIn(txt)) {
            RiyaService.speak("This looks like a banking, payment or private screen, so I will not send it anywhere.", EN); return
        }
        val q = question.ifEmpty { "What is this? Explain what I marked." }
        val dv = draw
        val marked = dv != null && dv.strokes.isNotEmpty()
        // hide our own windows so they are not in the picture; the marks are painted back on by us
        dv?.visibility = View.INVISIBLE
        drawBar?.visibility = View.INVISIBLE
        main.postDelayed({
            captureScreen(svc) { shot ->
                dv?.visibility = View.VISIBLE
                drawBar?.visibility = View.VISIBLE
                if (shot == null) { fallbackText(svc, key, q, txt); return@captureScreen }
                if (marked && dv != null && dv.width > 0 && dv.height > 0) {
                    val cv = Canvas(shot)
                    cv.scale(shot.width / dv.width.toFloat(), shot.height / dv.height.toFloat())
                    dv.drawStrokes(cv)
                }
                val jpeg = try {
                    val longest = maxOf(shot.width, shot.height).toFloat()
                    val k = if (longest > 1280f) 1280f / longest else 1f
                    val small = if (k < 1f) Bitmap.createScaledBitmap(shot, (shot.width * k).toInt(), (shot.height * k).toInt(), true) else shot
                    val bo = ByteArrayOutputStream()
                    small.compress(Bitmap.CompressFormat.JPEG, 80, bo)
                    bo.toByteArray()
                } catch (e: Exception) { null }
                if (jpeg == null) { RiyaService.speak("Sorry, I could not prepare the picture.", EN); return@captureScreen }
                RiyaService.status("Looking at your screen")
                val sys = "You are a voice assistant looking at a screenshot of the user's phone. " +
                    (if (marked) "The user marked part of it with a bright coloured pen (a circle, underline, arrow or scribble). Answer about the marked part. " else "") +
                    "Answer in one to four short spoken sentences, in the language of the question, no markdown."
                Thread {
                    val out = try { vision(key, sys, q, jpeg) } catch (e: Exception) { null }
                    main.post {
                        RiyaService.status("")
                        if (out == null) RiyaService.speak("Sorry, I could not look at the screen right now.", EN)
                        else showAnswer(svc, out.replace("*", "").replace("#", "").trim())
                    }
                }.start()
            }
        }, 180)
    }

    /** Android 10 and older cannot take a screenshot: answer from the text of the screen instead. */
    private fun fallbackText(svc: RiyaAccessibility, key: String, q: String, screen: String) {
        if (screen.isBlank()) { RiyaService.speak("I could not take a picture of the screen on this phone, and I cannot see any text on it.", EN); return }
        Thread {
            val out = try {
                GeminiBrain.generate(key, "You are a voice assistant. Answer using only this phone screen text, in one to three short spoken sentences, no markdown.",
                    "Screen text:\n$screen\n\nQuestion: $q", 300, 0.2, false)
            } catch (e: Exception) { null }
            main.post {
                if (out.isNullOrBlank()) RiyaService.speak("Sorry, I could not answer right now.", EN)
                else showAnswer(svc, "(Marking needs Android 11+, so I used the screen text.) " + out.trim())
            }
        }.start()
    }

    private fun vision(key: String, system: String, prompt: String, jpeg: ByteArray): String? {
        val b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val end = System.currentTimeMillis() + 30000L
        for (m in (listOfNotNull(GeminiBrain.good) + GeminiBrain.models).distinct().take(3)) {
            val left = end - System.currentTimeMillis()
            if (left < 3000) break
            try {
                val parts = JSONArray()
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
                    .put(JSONObject().put("text", prompt))
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                    .put("generationConfig", JSONObject().put("temperature", 0.3).put("maxOutputTokens", 500).also { GeminiBrain.thinkingOff(m, it) })
                val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent").openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = "POST"
                    conn.connectTimeout = 8000
                    conn.readTimeout = left.toInt()
                    conn.doOutput = true
                    conn.setRequestProperty("content-type", "application/json")
                    conn.setRequestProperty("x-goog-api-key", key)
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    if (code == 401 || code == 403) return null
                    if (code != 200) continue
                    val txt = conn.inputStream.bufferedReader().use { it.readText() }
                    val ps = JSONObject(txt).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                    val sb = StringBuilder()
                    for (i in 0 until ps.length()) sb.append(ps.getJSONObject(i).optString("text"))
                    val out = sb.toString().trim()
                    if (out.isNotEmpty()) return out
                } finally { conn.disconnect() }
            } catch (e: Exception) { }
        }
        return null
    }

    private fun showAnswer(svc: Context, text: String) {
        remove(svc, answerCard); answerCard = null
        val tv = TextView(svc).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 16f
            background = round(0xF2202124.toInt(), dp(svc, 20).toFloat())
            setPadding(dp(svc, 16), dp(svc, 14), dp(svc, 16), dp(svc, 14))
        }
        val p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, Gravity.BOTTOM)
        p.horizontalMargin = 0.03f
        p.y = dp(svc, 24)
        tv.setOnClickListener { remove(svc, tv); if (answerCard === tv) answerCard = null }
        if (add(svc, tv, p)) {
            answerCard = tv
            main.postDelayed({ if (answerCard === tv) { remove(svc, tv); answerCard = null } }, 30000L)
        }
        RiyaService.speak(text, Extras.detectLang(text))
    }

    // ---------------------------------------------------------------- pinned text (sticky notes over every app)

    fun pinText(text: String) {
        val svc = RiyaAccessibility.instance ?: return
        main.post {
            val box = LinearLayout(svc).apply {
                orientation = LinearLayout.HORIZONTAL
                background = round(0xFFFFF176.toInt(), dp(svc, 14).toFloat())
                setPadding(dp(svc, 12), dp(svc, 8), dp(svc, 8), dp(svc, 8))
            }
            val tv = TextView(svc).apply {
                this.text = text.take(400)
                setTextColor(0xFF202124.toInt())
                textSize = 15f
                maxWidth = (svc.resources.displayMetrics.widthPixels * 0.7f).toInt()
            }
            val x = TextView(svc).apply {
                this.text = "\u2715"
                setTextColor(0xFF5F6368.toInt())
                textSize = 16f
                setPadding(dp(svc, 10), 0, dp(svc, 4), 0)
            }
            box.addView(tv); box.addView(x)
            val p = lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, Gravity.TOP or Gravity.START)
            p.x = dp(svc, 16); p.y = dp(svc, 120) + (pins.size % 6) * dp(svc, 72)
            x.setOnClickListener { remove(svc, box); pins.remove(box) }
            var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
            tv.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { sx = p.x; sy = p.y; tx = e.rawX; ty = e.rawY }
                    MotionEvent.ACTION_MOVE -> {
                        p.x = sx + (e.rawX - tx).toInt(); p.y = sy + (e.rawY - ty).toInt()
                        try { wm(svc).updateViewLayout(box, p) } catch (ex: Exception) { }
                    }
                }
                true
            }
            if (add(svc, box, p)) pins.add(box)
        }
    }

    // ---------------------------------------------------------------- floating bubble

    fun setBubble(on: Boolean) {
        val svc = RiyaAccessibility.instance ?: return
        svc.getSharedPreferences("riya_sky", Context.MODE_PRIVATE).edit().putBoolean("bubble", on).apply()
        main.post { if (on) showBubble(svc) else { remove(svc, bubble); bubble = null } }
    }

    /** Called when Accessibility connects: bring the bubble back if it was on. */
    fun onConnected(svc: RiyaAccessibility) {
        if (svc.getSharedPreferences("riya_sky", Context.MODE_PRIVATE).getBoolean("bubble", false)) main.post { showBubble(svc) }
    }

    private fun showBubble(svc: Context) {
        if (bubble != null) return
        val v = TextView(svc).apply {
            text = "R"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = round(0xCC8B6CFF.toInt(), dp(svc, 26).toFloat())
        }
        val p = lp(dp(svc, 52), dp(svc, 52),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, Gravity.TOP or Gravity.START)
        p.x = dp(svc, 6); p.y = dp(svc, 220)
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false; var downAt = 0L
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = p.x; sy = p.y; tx = e.rawX; ty = e.rawY; moved = false; downAt = SystemClock.uptimeMillis() }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - tx).toInt(); val dy = (e.rawY - ty).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) { p.x = sx + dx; p.y = sy + dy; try { wm(svc).updateViewLayout(v, p) } catch (ex: Exception) { } }
                }
                MotionEvent.ACTION_UP -> if (!moved) { if (SystemClock.uptimeMillis() - downAt > 600) startDraw() else showBar() }
            }
            true
        }
        if (add(svc, v, p)) bubble = v
    }

    // ---------------------------------------------------------------- voice commands

    private val barRe = Regex("""^(?:(?:open|show|start|bring up|give me)\s+(?:the\s+|a\s+)?(?:command bar|text bar|typing bar|type bar|text box|typing box|keyboard)|let me type|type a command|i want to type|i will type)$""", IC)
    private val bubbleOnRe = Regex("""^(?:show|turn on|start|enable|open)\s+(?:the\s+)?(?:floating\s+)?(?:bubble|button|assistant bubble|overlay button)$""", IC)
    private val bubbleOffRe = Regex("""^(?:hide|turn off|stop|disable|remove|close)\s+(?:the\s+)?(?:floating\s+)?(?:bubble|button|overlay button)$""", IC)
    private val drawRe = Regex("""^(?:let me draw|start drawing|draw on (?:the |my )?screen|draw|mark (?:the |my )?screen|mark something|circle something|circle|highlight (?:something|on (?:the |my )?screen)|annotate(?: the screen)?|screen marker)$""", IC)
    private val askMarkedRe = Regex("""^(?:what(?:'s| is)|who(?:'s| is)|explain|identify|translate|read|tell me about|describe)\s+(?:this|that|it|these|those|the marked (?:part|area|thing)|what i (?:marked|circled|drew|highlighted))$""", IC)
    private val askMarkedQRe = Regex("""^(?:ask|about)\s+(?:about\s+)?(?:this|the marked(?: area| part)?|what i (?:marked|circled|drew))[,:]?\s+(.{3,})$""", IC)
    private val listPinRe = Regex("""^(?:my\s+)?(to[- ]?do|shopping|notes)(?:\s+list)?$""", IC)
    private val pinRe = Regex("""^(?:write|pin|stick|put|show|display)\s+(.+?)\s+on\s+(?:the\s+|my\s+)?screen$""", IC)
    private val clearRe = Regex("""^(?:(?:clear|remove|erase|hide|close)\s+(?:the\s+|my\s+|all\s+)?(?:drawings?|marks?|markings?|screen notes?|sticky notes?|pinned (?:notes?|text)|overlays?|annotations?)|clear (?:the )?screen)$""", IC)

    /** True when the sentence was an overlay command and has been handled. */
    fun handle(c: String, h: ExtrasHost): Boolean {
        val isOverlay = barRe.containsMatchIn(c) || bubbleOnRe.containsMatchIn(c) || bubbleOffRe.containsMatchIn(c) ||
            drawRe.containsMatchIn(c) || clearRe.containsMatchIn(c) || pinRe.containsMatchIn(c) ||
            (hasStrokes() && (askMarkedRe.containsMatchIn(c) || askMarkedQRe.containsMatchIn(c)))
        if (!isOverlay) return false
        if (h.isLocked()) { h.say("Please unlock your phone first, then ask me again.", false, EN); return true }
        if (RiyaAccessibility.instance == null) { h.say("Please turn on Riya in Accessibility settings first.", false, EN); return true }
        when {
            barRe.containsMatchIn(c) -> showBar()
            bubbleOnRe.containsMatchIn(c) -> { setBubble(true); h.say("The bubble is on. Tap it to type, hold it to draw.", false, EN) }
            bubbleOffRe.containsMatchIn(c) -> { setBubble(false); h.say("The bubble is off.", false, EN) }
            drawRe.containsMatchIn(c) -> { startDraw(); h.say("Draw on the screen, then press Ask, or say what is this.", false, EN) }
            clearRe.containsMatchIn(c) -> { clearAll(); h.say("Cleared.", false, EN) }
            hasStrokes() && askMarkedRe.containsMatchIn(c) -> askAboutMarks("")
            hasStrokes() && askMarkedQRe.containsMatchIn(c) -> askAboutMarks(askMarkedQRe.find(c)?.groupValues?.get(1)?.trim().orEmpty())
            else -> {
                val what = pinRe.find(c)?.groupValues?.get(1)?.trim().orEmpty()
                val lm = listPinRe.find(what)
                val text = if (lm != null) {
                    val key = lm.groupValues[1].lowercase()
                    val items = Sky.list(h.ctx, if (key.startsWith("shop")) "shopping" else if (key.startsWith("note")) "notes" else "todo")
                    if (items.isEmpty()) "(empty)" else items.takeLast(10).joinToString("\n") { "\u2022 $it" }
                } else what
                pinText(text)
                h.say("Pinned on your screen. Drag it, or tap the cross to remove it.", false, EN)
            }
        }
        return true
    }
}
