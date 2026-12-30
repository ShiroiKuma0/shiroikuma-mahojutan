package dev.spiegl.flyingcarpet

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import kotlin.math.min

// Fork: what the quick target's transfer dialog is drawn with, after 白い熊 自由作業盤's
// TransferDialogViews.kt. Nothing blurs: a glow is two wider, fainter strokes under the line.
// Every colour comes in from a role (Roles.kt); the fainter ones are the same colour, thinned.

/**
 * The share that is through, as a ring with the percentage in it. Below 0, not measured yet: a
 * short arc that goes round. With [doneColor] set: a full ring in that colour around a tick.
 */
class SendRingView(context: Context, private val accent: Int) : View(context) {
    var fraction = -1f
        set(value) { if (field != value) { field = value; invalidate() } }
    var doneColor: Int? = null
        set(value) { if (field != value) { field = value; invalidate() } }

    /** 0 to 1, again and again: only the arc that goes round reads it. */
    var phase = 0f
        set(value) { field = value; if (fraction < 0f && doneColor == null) invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
        color = accent
    }
    private val rect = RectF()
    private val tick = Path()

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        if (size <= 0f) return
        val stroke = size * 0.06f
        val radius = (size - stroke * 2.4f) / 2f
        val cx = width / 2f
        val cy = height / 2f
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        val done = doneColor
        val color = done ?: accent
        paint.strokeWidth = stroke
        paint.color = Roles.alpha(color, 0.19f)
        canvas.drawCircle(cx, cy, radius, paint)

        val measured = fraction >= 0f
        val sweep = if (done != null) 360f else if (measured) 360f * fraction.coerceAtMost(1f) else 80f
        val start = if (done == null && !measured) 360f * phase - 90f else -90f
        if (sweep > 0f) {
            for ((wide, strength) in listOf(2.3f to 0.12f, 1.6f to 0.22f, 1f to 1f)) {
                paint.strokeWidth = stroke * wide
                paint.color = Roles.alpha(color, strength)
                canvas.drawArc(rect, start, sweep, false, paint)
            }
        }
        if (done != null) {
            tick.rewind()
            tick.moveTo(cx - radius * 0.44f, cy + radius * 0.04f)
            tick.lineTo(cx - radius * 0.12f, cy + radius * 0.36f)
            tick.lineTo(cx + radius * 0.46f, cy - radius * 0.34f)
            paint.strokeWidth = stroke * 1.5f
            canvas.drawPath(tick, paint)
        } else if (measured) {
            text.textSize = size * 0.24f
            val figure = "${(fraction.coerceAtMost(1f) * 100f).toInt()}%"
            canvas.drawText(figure, cx, cy - (text.descent() + text.ascent()) / 2f, text)
        }
    }
}

/** A dashed line along the route, with dots that travel along it while bytes move. */
class SendFlowView(context: Context, private val accent: Int) : View(context) {
    var moving = false
        set(value) { if (field != value) { field = value; invalidate() } }
    var phase = 0f
        set(value) { field = value; if (moving) invalidate() }

    private val density = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = Roles.alpha(accent, 0.55f)
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 4f * density), 0f)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val y = height / 2f
        path.rewind()
        path.moveTo(0f, y)
        path.lineTo(width.toFloat(), y)
        canvas.drawPath(path, line)
        if (!moving) return
        val dots = (width / (40f * density)).toInt().coerceIn(1, 3)
        for (i in 0 until dots) {
            // Kept its own radius away from both ends, where the view would cut it.
            val edge = 5f * density
            val x = edge + (width - 2 * edge) * ((i + phase) / dots)
            dot.color = Roles.alpha(accent, 0.25f)
            canvas.drawCircle(x, y, 5f * density, dot)
            dot.color = accent
            canvas.drawCircle(x, y, 2.5f * density, dot)
        }
    }
}

/** The speed of the last half minute as a filled line. */
class SendGraphView(context: Context, private val accent: Int) : View(context) {
    private val values = ArrayDeque<Float>()
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val line = Path()
    private val area = Path()
    private var shade: Shader? = null

    /** One more reading, in bytes a second. */
    fun push(value: Float) {
        values.addLast(value.coerceAtLeast(0f))
        while (values.size > CAPACITY) values.removeFirst()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (h > 0) shade = LinearGradient(
            0f, 0f, 0f, h.toFloat(), Roles.alpha(accent, 0.55f), Roles.alpha(accent, 0f), Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 4f * density
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = Roles.alpha(accent, 0.19f)
        canvas.drawLine(0f, h - density, w, h - density, paint)
        if (values.size < 2) return
        val top = maxOf(values.max(), 1f) * 1.18f
        val step = (w - pad) / (CAPACITY - 1)
        line.rewind()
        var x = 0f
        var y = 0f
        values.forEachIndexed { i, value ->
            x = i * step
            y = pad + (h - pad - density) * (1f - value / top)
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        area.set(line)
        area.lineTo(x, h)
        area.lineTo(0f, h)
        area.close()
        paint.color = accent
        paint.style = Paint.Style.FILL
        paint.shader = shade
        canvas.drawPath(area, paint)
        paint.shader = null
        canvas.drawCircle(x, y, 3.5f * density, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * density
        canvas.drawPath(line, paint)
    }

    private companion object {
        const val CAPACITY = 60
    }
}
