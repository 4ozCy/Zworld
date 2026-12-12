package com.zworld.conquest

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val STEP = 0.1 // fixed logic timestep (10 ticks/s); rendering runs at display rate
private const val DEEP = 0xFF2E5A88.toInt()
private const val SHALLOW = 0xFF4A78A8.toInt()
private const val LAND = 0xFFD9D4BE.toInt()

/** Draws the map as one bitmap (1 pixel = 1 tile, scaled without filtering) plus labels, with pan and pinch zoom. */
class GameView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    var onTick: () -> Unit = {}
    var onTileTap: (Int) -> Unit = {}
    var game = Game()
        set(v) {
            field = v
            drawn = -1
            if (width > 0) centerOnPlayer()
        }

    private val bitmap = Bitmap.createBitmap(game.w, game.h, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(game.w * game.h)
    private var drawn = -1
    private val mapPaint = Paint().apply { isFilterBitmap = false } // crisp pixel tiles
    private val dp = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        color = Color.WHITE
    }
    private val stroke = Paint(fill).apply {
        style = Paint.Style.STROKE
        color = 0xCC102030.toInt()
    }
    private val m = Matrix()
    private var scale = 1f // screen px per tile
    private var ox = 0f
    private var oy = 0f
    private var last = 0L
    private var acc = 0.0

    private val minScale get() = max(width.toFloat() / game.w, height.toFloat() / game.h)

    private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val s = (scale * d.scaleFactor).coerceIn(minScale, 48 * dp)
            ox = d.focusX - (d.focusX - ox) * s / scale
            oy = d.focusY - (d.focusY - oy) * s / scale
            scale = s
            clamp()
            return true
        }
    })

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            ox -= dx
            oy -= dy
            clamp()
            return true
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val x = ((e.x - ox) / scale).toInt()
            val y = ((e.y - oy) / scale).toInt()
            if (x in 0 until game.w && y in 0 until game.h) onTileTap(y * game.w + x)
            return true
        }
    })

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        gestures.onTouchEvent(e)
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        scale = minScale * 2.5f
        centerOnPlayer()
    }

    fun centerOnPlayer() {
        ox = width / 2f - game.player.cx * scale
        oy = height / 2f - game.player.cy * scale
        clamp()
    }

    fun resetClock() {
        last = 0L
    }

    private fun clamp() {
        ox = ox.coerceIn(width - game.w * scale, 0f)
        oy = oy.coerceIn(height - game.h * scale, 0f)
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        if (last != 0L) acc += min((now - last) / 1e9, 0.5)
        last = now
        var ticked = false
        while (acc >= STEP) {
            game.step(STEP)
            acc -= STEP
            ticked = true
        }
        if (ticked) onTick()
        if (game.version != drawn) repaint()

        canvas.drawColor(DEEP)
        m.setScale(scale, scale)
        m.postTranslate(ox, oy)
        canvas.drawBitmap(bitmap, m, mapPaint)

        if (scale >= 3 * dp) {
            fill.textSize = max(2.5f * scale, 12 * dp)
            for (b in game.buildings) {
                val x = ox + (b.x + 0.5f) * scale
                val y = oy + (b.y + 0.5f) * scale
                if (x in -50f..width + 50f && y in -50f..height + 50f) canvas.drawText(b.type.icon, x, y + fill.textSize / 3, fill)
            }
        }
        for (n in game.nations) if (n.alive) label(canvas, n)
        postInvalidateOnAnimation()
    }

    private fun label(canvas: Canvas, n: Nation) {
        val size = min(sqrt(n.tiles.toFloat()) * 0.35f * scale, 40 * dp)
        if (size < 9 * dp && !n.isPlayer) return
        val x = ox + n.cx * scale
        val y = oy + n.cy * scale
        if (x !in -200f..width + 200f || y !in -100f..height + 100f) return
        text(canvas, n.name, x, y, max(size, 11 * dp))
        text(canvas, fmt(n.troops), x, y + max(size, 11 * dp) * 0.9f, max(size * 0.6f, 9 * dp))
    }

    private fun text(canvas: Canvas, s: String, x: Float, y: Float, size: Float) {
        fill.textSize = size
        stroke.textSize = size
        stroke.strokeWidth = size / 6
        canvas.drawText(s, x, y, stroke)
        canvas.drawText(s, x, y, fill)
    }

    private fun repaint() {
        val g = game
        val w = g.w
        val o = g.owner
        for (y in 0 until g.h) for (x in 0 until w) {
            val i = y * w + x
            val c = o[i]
            val edge = (x > 0 && o[i - 1] != c) || (x < w - 1 && o[i + 1] != c) ||
                (y > 0 && o[i - w] != c) || (y < g.h - 1 && o[i + w] != c)
            pixels[i] = when (c) {
                WATER -> if (edge) SHALLOW else DEEP
                NEUTRAL -> LAND
                else -> g.nation(c).color.let { if (edge) darken(it) else it }
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, g.h)
        drawn = g.version
    }

    private fun darken(c: Int) =
        Color.rgb(Color.red(c) * 55 / 100, Color.green(c) * 55 / 100, Color.blue(c) * 55 / 100)
}
