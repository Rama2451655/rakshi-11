package com.rama.riya

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/** Parrots flying behind the orb. Count and speed come from Settings. Sleeps while the page is hidden. */
class ParrotView(ctx: Context) : View(ctx) {
    private class Bird(var x: Float, val y: Float, val size: Float, val pace: Float, val dir: Int, val phase: Float)

    private val store = ctx.getSharedPreferences("riya", Context.MODE_PRIVATE)
    var prefsSource: android.content.SharedPreferences? = null
    private val birds = ArrayList<Bird>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = if (Build.VERSION.SDK_INT >= 30) "🦜" else "🐦"
    private var last = 0L
    private var running = false

    private val frame = object : Runnable {
        override fun run() {
            if (!running) return
            if (isShown) { invalidate(); postOnAnimation(this) } else { last = 0L; postDelayed(this, 500) }
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); running = true; post(frame) }
    override fun onDetachedFromWindow() { running = false; removeCallbacks(frame); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        val p = prefsSource ?: store
        val count = p.getInt("parrot_count", 6)
        val speed = p.getInt("parrot_speed", 5)
        val d = resources.displayMetrics.density
        while (birds.size < count) birds.add(Bird(Random.nextFloat() * width, 0.12f + Random.nextFloat() * 0.82f,
            (16f + Random.nextFloat() * 14f) * d, 0.7f + Random.nextFloat() * 0.6f,
            if (birds.size % 2 == 0) 1 else -1, Random.nextFloat() * 6.28f))
        while (birds.size > count) birds.removeAt(birds.size - 1)
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0f else ((now - last) / 1000f).coerceAtMost(0.05f)
        last = now
        for (b in birds) {
            b.x += b.dir * speed * 18f * d * b.pace * dt
            if (b.x > width + b.size) b.x = -b.size
            if (b.x < -b.size) b.x = width + b.size
            val y = height * b.y + sin(now / 300f + b.phase) * 6f * d
            paint.textSize = b.size
            canvas.save()
            if (b.dir > 0) canvas.scale(-1f, 1f, b.x + b.size / 2f, y)   // the emoji faces left
            canvas.drawText(icon, b.x, y, paint)
            canvas.restore()
        }
    }
}
