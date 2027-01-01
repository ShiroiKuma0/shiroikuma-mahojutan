package dev.spiegl.flyingcarpet

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.widget.TextView

// Fork: the icons of menus, sheets, pickers and UI-page rows, drawn in code on a 24-unit grid as
// plain outlines (after 白い熊 kxkb's ChromeIcons). Drawn rather than inflated so that no icon
// carries a colour of its own: each takes the colour of its row's role (Roles.icon) at any size,
// and none depends on which symbols the phone's font happens to carry.
object Icons {
    enum class Icon {
        EDIT, DELETE, COPY, EXPORT, IMPORT, ADD, CLOSE, CHECK, UP, RIGHT, SLIDERS, PALETTE, TEXT,
        SIZE, LIST, KEYBOARD, LOCK, DEVICE, INFO, RESET, EYE, BLOCK, TOGGLE, DIRECTORY, HISTORY,
        WIFI, BOLT, KEY, BATTERY, CAMERA, SEARCH, FILE, QR, FRAME, DIVIDER, LINK, BLUETOOTH, GLOBE,
        DIALOG, SHEET, MENU, WINDOW, LANES, WARNING, CABLE,
        GAUGE, HOURGLASS, STOPWATCH, COMPUTER,
        // The file dialog (FileDialogActivity) and its search.
        DIRECTORY_FULL, NEW_DIRECTORY, STORAGE, EYE_OFF, SEARCH_OFF, MARK_ALL, MARK_NONE, BOOK,
        ORDER_NAME, ORDER_NEWEST, ORDER_SIZE, ORDER_KIND,
        LOOK_COLUMNS, LOOK_LIST, LOOK_COMPACT, LOOK_TILES, LOOK_LARGE,
        PICTURE, VIDEO, AUDIO, PACKAGE, ARCHIVE, PDF, FONT, DOCUMENT, OTHER,
        LAYERS, CODE, YEAR, TAG, MORE, LESS,
    }

    fun drawable(context: Context, icon: Icon, color: Int, sizeDp: Float = 20f): Drawable {
        val size = (sizeDp * context.resources.displayMetrics.density).toInt()
        return IconDrawable(icon, color).apply { setBounds(0, 0, size, size) }
    }

    fun drawable(context: Context, icon: Icon, role: IconRole, sizeDp: Float = 20f): Drawable =
        drawable(context, icon, Roles.icon(context, role), sizeDp)

    /** Puts [icon] before the text of [label], in the colour of [role]: the row's icon. */
    fun lead(label: TextView, icon: Icon, role: IconRole = IconRole.VIEW, sizeDp: Float = 18f, color: Int? = null) {
        val context = label.context
        val d = drawable(context, icon, color ?: Roles.icon(context, role), sizeDp)
        label.setCompoundDrawablesRelative(d, null, null, null)
        label.compoundDrawablePadding = (8 * context.resources.displayMetrics.density).toInt()
    }

    private class IconDrawable(private val icon: Icon, color: Int) : Drawable() {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }
        private val path = Path()
        private val box = RectF()

        override fun getIntrinsicWidth() = bounds.width()
        override fun getIntrinsicHeight() = bounds.height()
        override fun setAlpha(alpha: Int) { line.alpha = alpha; solid.alpha = alpha; invalidateSelf() }
        override fun setColorFilter(colorFilter: ColorFilter?) {
            line.colorFilter = colorFilter; solid.colorFilter = colorFilter; invalidateSelf()
        }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT

        override fun draw(canvas: Canvas) {
            val b = bounds
            val s = minOf(b.width(), b.height()) / 24f
            if (s <= 0f) return
            canvas.save()
            canvas.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
            canvas.scale(s, s)
            line.strokeWidth = 1.8f
            paint(canvas)
            canvas.restore()
        }

        private fun Canvas.l(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(x1, y1, x2, y2, line)
        private fun Canvas.c(x: Float, y: Float, r: Float) = drawCircle(x, y, r, line)
        private fun Canvas.dot(x: Float, y: Float, r: Float = 1.3f) = drawCircle(x, y, r, solid)
        private fun Canvas.r(l: Float, t: Float, r: Float, b: Float, rad: Float = 2f) {
            box.set(l, t, r, b); drawRoundRect(box, rad, rad, line)
        }
        private fun Canvas.arc(l: Float, t: Float, r: Float, b: Float, start: Float, sweep: Float) {
            box.set(l, t, r, b); drawArc(box, start, sweep, false, line)
        }
        private fun Canvas.poly(vararg p: Float, close: Boolean = false) {
            path.reset()
            path.moveTo(p[0], p[1])
            var i = 2
            while (i < p.size) { path.lineTo(p[i], p[i + 1]); i += 2 }
            if (close) path.close()
            drawPath(path, line)
        }

        private fun paint(c: Canvas) {
            when (icon) {
                Icon.EDIT -> { c.poly(4f, 20f, 5f, 15.5f, 16f, 4.5f, 19.5f, 8f, 8.5f, 19f, close = true); c.l(13.5f, 7f, 17f, 10.5f) }
                Icon.DELETE -> {
                    c.l(4f, 7f, 20f, 7f); c.poly(9f, 7f, 9.5f, 4f, 14.5f, 4f, 15f, 7f)
                    c.poly(6f, 7f, 7f, 20f, 17f, 20f, 18f, 7f); c.l(10f, 10.5f, 10.3f, 16.5f); c.l(14f, 10.5f, 13.7f, 16.5f)
                }
                Icon.COPY -> { c.r(8.5f, 8.5f, 20f, 20f); c.poly(15.5f, 8.5f, 15.5f, 4f, 4f, 4f, 4f, 15.5f, 8.5f, 15.5f) }
                Icon.EXPORT -> { c.l(12f, 15f, 12f, 4f); c.poly(7.5f, 8.5f, 12f, 4f, 16.5f, 8.5f); c.poly(4f, 14f, 4f, 20f, 20f, 20f, 20f, 14f) }
                Icon.IMPORT -> { c.l(12f, 4f, 12f, 15f); c.poly(7.5f, 10.5f, 12f, 15f, 16.5f, 10.5f); c.poly(4f, 14f, 4f, 20f, 20f, 20f, 20f, 14f) }
                Icon.ADD -> { c.l(12f, 5f, 12f, 19f); c.l(5f, 12f, 19f, 12f) }
                Icon.CLOSE -> { c.l(6f, 6f, 18f, 18f); c.l(18f, 6f, 6f, 18f) }
                Icon.CHECK -> c.poly(4.5f, 12.5f, 9.5f, 17.5f, 19.5f, 6.5f)
                Icon.UP -> { c.l(12f, 19f, 12f, 5f); c.poly(6f, 11f, 12f, 5f, 18f, 11f) }
                Icon.RIGHT -> { c.l(5f, 12f, 19f, 12f); c.poly(13f, 6f, 19f, 12f, 13f, 18f) }
                Icon.SLIDERS -> {
                    c.l(4f, 7f, 20f, 7f); c.l(4f, 12f, 20f, 12f); c.l(4f, 17f, 20f, 17f)
                    c.dot(9f, 7f, 2.3f); c.dot(15f, 12f, 2.3f); c.dot(8f, 17f, 2.3f)
                }
                Icon.PALETTE -> {
                    path.reset(); path.moveTo(12f, 3.5f); path.cubicTo(8f, 9f, 5.5f, 11.5f, 5.5f, 14.5f)
                    path.cubicTo(5.5f, 18f, 8.5f, 20.5f, 12f, 20.5f); path.cubicTo(15.5f, 20.5f, 18.5f, 18f, 18.5f, 14.5f)
                    path.cubicTo(18.5f, 11.5f, 16f, 9f, 12f, 3.5f); path.close(); c.drawPath(path, line)
                    c.arc(8.5f, 11f, 15.5f, 18f, 100f, 70f)
                }
                Icon.TEXT -> { c.poly(5f, 20f, 12f, 4f, 19f, 20f); c.l(7.8f, 14f, 16.2f, 14f) }
                Icon.SIZE -> { c.l(5f, 19f, 19f, 5f); c.poly(12.5f, 5f, 19f, 5f, 19f, 11.5f); c.poly(5f, 12.5f, 5f, 19f, 11.5f, 19f) }
                Icon.LIST -> {
                    c.dot(5f, 7f); c.dot(5f, 12f); c.dot(5f, 17f)
                    c.l(9f, 7f, 20f, 7f); c.l(9f, 12f, 20f, 12f); c.l(9f, 17f, 20f, 17f)
                }
                Icon.KEYBOARD -> {
                    c.r(3f, 6f, 21f, 18f, 2.5f)
                    c.dot(7f, 10f, 1f); c.dot(10.3f, 10f, 1f); c.dot(13.7f, 10f, 1f); c.dot(17f, 10f, 1f)
                    c.l(8f, 14.5f, 16f, 14.5f)
                }
                Icon.LOCK -> { c.r(5.5f, 10.5f, 18.5f, 20f); c.arc(8f, 4f, 16f, 14f, 180f, 180f); c.dot(12f, 15f, 1.4f) }
                Icon.DEVICE -> { c.r(7f, 3.5f, 17f, 20.5f, 2.5f); c.l(10.5f, 17.5f, 13.5f, 17.5f) }
                Icon.INFO -> { c.c(12f, 12f, 8.5f); c.l(12f, 11f, 12f, 16.5f); c.dot(12f, 7.8f, 1.2f) }
                Icon.RESET -> { c.arc(4.5f, 4.5f, 19.5f, 19.5f, -60f, 300f); c.poly(11.5f, 2f, 15.8f, 5.5f, 11.5f, 9f) }
                Icon.EYE -> {
                    path.reset(); path.moveTo(2.5f, 12f); path.quadTo(12f, 2.5f, 21.5f, 12f); path.quadTo(12f, 21.5f, 2.5f, 12f)
                    c.drawPath(path, line); c.c(12f, 12f, 3f)
                }
                Icon.BLOCK -> { c.c(12f, 12f, 8.5f); c.l(6f, 6f, 18f, 18f) }
                Icon.TOGGLE -> { c.r(3f, 7.5f, 21f, 16.5f, 4.5f); c.dot(16.5f, 12f, 2.4f) }
                Icon.DIRECTORY -> c.poly(3.5f, 6f, 9.5f, 6f, 11.5f, 8.5f, 20.5f, 8.5f, 20.5f, 19f, 3.5f, 19f, close = true)
                Icon.HISTORY -> { c.c(12f, 12f, 8.5f); c.poly(12f, 7f, 12f, 12f, 15.5f, 14f) }
                Icon.WIFI -> {
                    c.arc(1.5f, 5.5f, 22.5f, 26.5f, 225f, 90f)
                    c.arc(5.5f, 9.5f, 18.5f, 22.5f, 225f, 90f)
                    c.arc(9f, 13f, 15f, 19f, 225f, 90f)
                    c.dot(12f, 18.5f, 1.4f)
                }
                // A USB plug on its lead: the route when the device hangs on the cable.
                Icon.CABLE -> {
                    c.r(8f, 9f, 16f, 15.5f, 2f); c.l(10f, 9f, 10f, 4f); c.l(14f, 9f, 14f, 4f)
                    c.l(12f, 15.5f, 12f, 21f)
                }
                // The transfer dialog's figures (QuickSendActivity) and the far end of its route.
                Icon.GAUGE -> { c.arc(3f, 6f, 21f, 24f, 180f, 180f); c.l(12f, 15f, 16.5f, 9f); c.dot(12f, 15f) }
                Icon.HOURGLASS -> {
                    c.l(6f, 3.5f, 18f, 3.5f); c.l(6f, 20.5f, 18f, 20.5f)
                    c.poly(7f, 3.5f, 7f, 7.5f, 17f, 16.5f, 17f, 20.5f); c.poly(17f, 3.5f, 17f, 7.5f, 7f, 16.5f, 7f, 20.5f)
                }
                Icon.STOPWATCH -> { c.c(12f, 13.5f, 7.5f); c.l(12f, 13.5f, 12f, 9f); c.l(10f, 2.5f, 14f, 2.5f); c.l(12f, 2.5f, 12f, 6f) }
                Icon.COMPUTER -> { c.r(2.5f, 4f, 21.5f, 16.5f, 1.8f); c.l(12f, 16.5f, 12f, 20.5f); c.l(8f, 20.5f, 16f, 20.5f) }
                Icon.BOLT -> c.poly(13.5f, 3f, 5.5f, 13.5f, 11.5f, 13.5f, 10.5f, 21f, 18.5f, 10.5f, 12.5f, 10.5f, close = true)
                Icon.KEY -> { c.c(8f, 12f, 4f); c.l(12f, 12f, 21f, 12f); c.l(17f, 12f, 17f, 15.5f); c.l(20.5f, 12f, 20.5f, 14.5f) }
                Icon.BATTERY -> { c.r(3f, 8f, 19f, 16f, 2f); c.l(21.5f, 10.5f, 21.5f, 13.5f); c.l(6.5f, 12f, 12.5f, 12f) }
                Icon.CAMERA -> { c.poly(3.5f, 7.5f, 8f, 7.5f, 9.5f, 5f, 14.5f, 5f, 16f, 7.5f, 20.5f, 7.5f, 20.5f, 19f, 3.5f, 19f, close = true); c.c(12f, 13f, 3.3f) }
                Icon.SEARCH -> { c.c(10.5f, 10.5f, 6f); c.l(15f, 15f, 20.5f, 20.5f) }
                Icon.FILE -> { c.poly(6f, 3.5f, 14f, 3.5f, 18.5f, 8f, 18.5f, 20.5f, 6f, 20.5f, close = true); c.poly(14f, 3.5f, 14f, 8f, 18.5f, 8f) }
                Icon.QR -> {
                    c.r(4f, 4f, 10f, 10f, 1f); c.r(14f, 4f, 20f, 10f, 1f); c.r(4f, 14f, 10f, 20f, 1f)
                    c.dot(15f, 15f, 1.2f); c.dot(19f, 15f, 1.2f); c.dot(15f, 19f, 1.2f); c.dot(19f, 19f, 1.2f)
                }
                Icon.FRAME -> c.r(4f, 6.5f, 20f, 17.5f, 5.5f)
                Icon.DIVIDER -> { c.l(4f, 12f, 20f, 12f); c.dot(12f, 6.5f, 1.2f); c.dot(12f, 17.5f, 1.2f) }
                Icon.LINK -> { c.r(3f, 9f, 13f, 15f, 3f); c.r(11f, 9f, 21f, 15f, 3f) }
                Icon.BLUETOOTH -> c.poly(7f, 8f, 17f, 16.5f, 12f, 20.5f, 12f, 3.5f, 17f, 7.5f, 7f, 16f)
                // A globe: the outline, one meridian and the equator with two parallels — the
                // App language section (black-yellow theme, “App language”).
                Icon.GLOBE -> {
                    c.c(12f, 12f, 8.5f); c.arc(8f, 3.5f, 16f, 20.5f, 0f, 360f); c.l(3.5f, 12f, 20.5f, 12f)
                    c.l(5f, 7.5f, 19f, 7.5f); c.l(5f, 16.5f, 19f, 16.5f)
                }
                // The section icons of the UI page (black-yellow theme, “Section icons”).
                // A dialog: a box with its title line and two buttons at the foot.
                Icon.DIALOG -> {
                    c.r(3.5f, 4.5f, 20.5f, 19.5f, 2.5f); c.l(7f, 9f, 17f, 9f)
                    c.r(7f, 13.5f, 11.5f, 16.5f, 1.5f); c.r(12.5f, 13.5f, 17f, 16.5f, 1.5f)
                }
                // A sheet risen from the foot of a phone, with its handle.
                Icon.SHEET -> { c.r(6f, 3f, 18f, 21f, 2.5f); c.poly(6f, 12f, 18f, 12f); c.l(10.5f, 14.5f, 13.5f, 14.5f) }
                // A popup menu: a box of three rows.
                Icon.MENU -> { c.r(5f, 3.5f, 19f, 20.5f, 2f); c.l(8f, 8f, 16f, 8f); c.l(8f, 12f, 16f, 12f); c.l(8f, 16f, 16f, 16f) }
                // A window with its title bar.
                Icon.WINDOW -> { c.r(3.5f, 4.5f, 20.5f, 19.5f, 2f); c.l(3.5f, 8.5f, 20.5f, 8.5f); c.dot(6.3f, 6.5f, 0.9f); c.dot(9f, 6.5f, 0.9f) }
                // Two transfer lanes, each with its progress bar.
                Icon.LANES -> {
                    c.r(3.5f, 5f, 20.5f, 10.5f, 2.5f); c.r(3.5f, 13.5f, 20.5f, 19f, 2.5f)
                    c.l(6f, 7.75f, 14f, 7.75f); c.l(6f, 16.25f, 10f, 16.25f)
                }
                // A warning triangle with its mark.
                Icon.WARNING -> { c.poly(12f, 3.5f, 21f, 19.5f, 3f, 19.5f, close = true); c.l(12f, 9f, 12f, 14f); c.dot(12f, 16.8f, 1.1f) }
                // ── The file dialog ──
                Icon.DIRECTORY_FULL -> {
                    path.reset(); path.moveTo(3.5f, 6f); path.lineTo(9.5f, 6f); path.lineTo(11.5f, 8.5f)
                    path.lineTo(20.5f, 8.5f); path.lineTo(20.5f, 19f); path.lineTo(3.5f, 19f); path.close()
                    c.drawPath(path, solid); c.drawPath(path, line)
                }
                Icon.NEW_DIRECTORY -> {
                    c.poly(3.5f, 6f, 9.5f, 6f, 11.5f, 8.5f, 20.5f, 8.5f, 20.5f, 19f, 3.5f, 19f, close = true)
                    c.l(12f, 11f, 12f, 16.5f); c.l(9.2f, 13.75f, 14.8f, 13.75f)
                }
                Icon.STORAGE -> { c.poly(7f, 3.5f, 17.5f, 3.5f, 17.5f, 20.5f, 6f, 20.5f, 6f, 7.5f, close = true); c.l(9.5f, 6.5f, 9.5f, 9f); c.l(12f, 6.5f, 12f, 9f); c.l(14.5f, 6.5f, 14.5f, 9f) }
                Icon.EYE_OFF -> {
                    path.reset(); path.moveTo(2.5f, 12f); path.quadTo(12f, 2.5f, 21.5f, 12f); path.quadTo(12f, 21.5f, 2.5f, 12f)
                    c.drawPath(path, line); c.c(12f, 12f, 3f); c.l(4f, 4f, 20f, 20f)
                }
                Icon.SEARCH_OFF -> { c.c(10.5f, 10.5f, 6f); c.l(15f, 15f, 20.5f, 20.5f); c.l(8.3f, 8.3f, 12.7f, 12.7f); c.l(12.7f, 8.3f, 8.3f, 12.7f) }
                Icon.MARK_ALL -> { c.poly(2.5f, 12.5f, 7f, 17f, 16f, 6.5f); c.poly(11.5f, 16f, 12.5f, 17f, 21.5f, 6.5f) }
                Icon.MARK_NONE -> { c.poly(2.5f, 12.5f, 7f, 17f, 16f, 6.5f); c.l(15f, 13f, 20.5f, 18.5f); c.l(20.5f, 13f, 15f, 18.5f) }
                // An open book: “How to search”.
                Icon.BOOK -> { c.poly(12f, 7f, 9.5f, 5.5f, 3f, 5.5f, 3f, 18f, 9.5f, 18f, 12f, 19.5f, 14.5f, 18f, 21f, 18f, 21f, 5.5f, 14.5f, 5.5f, close = true); c.l(12f, 7f, 12f, 19.5f) }
                // A over Z with a falling arrow.
                Icon.ORDER_NAME -> { c.poly(3.5f, 10.5f, 6.8f, 3.5f, 10.1f, 10.5f); c.l(4.7f, 8.2f, 8.9f, 8.2f); c.poly(4f, 13.5f, 9.6f, 13.5f, 4f, 20.5f, 9.6f, 20.5f); c.l(16.5f, 4f, 16.5f, 20f); c.poly(13f, 16.5f, 16.5f, 20f, 20f, 16.5f) }
                Icon.ORDER_NEWEST -> { c.c(12f, 12f, 8.5f); c.poly(12f, 7f, 12f, 12f, 15.5f, 14f) }
                Icon.ORDER_SIZE -> { c.l(4f, 6f, 20f, 6f); c.l(4f, 11f, 15.5f, 11f); c.l(4f, 16f, 11f, 16f); c.l(4f, 20f, 7f, 20f) }
                Icon.ORDER_KIND -> { c.poly(12f, 3f, 16.5f, 10.5f, 7.5f, 10.5f, close = true); c.r(3.5f, 13.5f, 10.5f, 20.5f, 1f); c.c(17f, 17f, 3.5f) }
                Icon.LOOK_COLUMNS -> { c.r(3.5f, 4.5f, 10.8f, 19.5f, 1f); c.r(13.2f, 4.5f, 20.5f, 19.5f, 1f) }
                Icon.LOOK_LIST -> { c.r(3.5f, 5f, 20.5f, 10.5f, 1f); c.r(3.5f, 13.5f, 20.5f, 19f, 1f) }
                Icon.LOOK_COMPACT -> { c.l(4f, 5f, 20f, 5f); c.l(4f, 9.7f, 20f, 9.7f); c.l(4f, 14.3f, 20f, 14.3f); c.l(4f, 19f, 20f, 19f) }
                Icon.LOOK_TILES -> for (x in 0..2) for (y in 0..2) c.r(3.5f + x * 6.2f, 3.5f + y * 6.2f, 8f + x * 6.2f, 8f + y * 6.2f, 0.8f)
                Icon.LOOK_LARGE -> for (x in 0..1) for (y in 0..1) c.r(3.5f + x * 9.5f, 3.5f + y * 9.5f, 11f + x * 9.5f, 11f + y * 9.5f, 1f)
                Icon.PICTURE -> { c.r(3.5f, 4.5f, 20.5f, 19.5f, 2f); c.poly(4.5f, 17f, 9f, 11.5f, 12.5f, 15.5f, 15f, 13f, 19.5f, 17f); c.dot(15.5f, 8.8f, 1.6f) }
                Icon.VIDEO -> { c.r(3.5f, 5f, 20.5f, 19f, 2f); c.poly(10f, 9f, 15f, 12f, 10f, 15f, close = true) }
                Icon.AUDIO -> { c.poly(9.5f, 17f, 9.5f, 5.5f, 18.5f, 3.5f, 18.5f, 15f); c.c(7f, 17.5f, 2.5f); c.c(16f, 15.5f, 2.5f) }
                // An app package: a box with its lid.
                Icon.PACKAGE -> { c.poly(12f, 3f, 20f, 7.5f, 20f, 16.5f, 12f, 21f, 4f, 16.5f, 4f, 7.5f, close = true); c.poly(4f, 7.5f, 12f, 12f, 20f, 7.5f); c.l(12f, 12f, 12f, 21f) }
                Icon.ARCHIVE -> { c.r(3.5f, 4f, 20.5f, 9f, 1f); c.poly(5f, 9f, 5f, 20f, 19f, 20f, 19f, 9f); c.l(10f, 13f, 14f, 13f) }
                Icon.PDF -> {
                    c.poly(6f, 3.5f, 14f, 3.5f, 18.5f, 8f, 18.5f, 20.5f, 6f, 20.5f, close = true); c.poly(14f, 3.5f, 14f, 8f, 18.5f, 8f)
                    c.poly(9.5f, 18f, 9.5f, 11.5f, 12f, 11.5f); c.arc(10f, 11.5f, 14.5f, 15f, -90f, 180f); c.l(12f, 15f, 9.5f, 15f)
                }
                Icon.FONT -> { c.poly(3.5f, 18.5f, 8.5f, 6f, 13.5f, 18.5f); c.l(5.5f, 14f, 11.5f, 14f); c.c(17f, 15.5f, 3f); c.l(20f, 12.5f, 20f, 18.5f) }
                Icon.DOCUMENT -> { c.poly(6f, 3.5f, 14f, 3.5f, 18.5f, 8f, 18.5f, 20.5f, 6f, 20.5f, close = true); c.l(9f, 9f, 12f, 9f); c.l(9f, 12.7f, 15.5f, 12.7f); c.l(9f, 16.4f, 15.5f, 16.4f) }
                Icon.OTHER -> { c.dot(5.5f, 12f, 1.8f); c.dot(12f, 12f, 1.8f); c.dot(18.5f, 12f, 1.8f) }
                Icon.LAYERS -> { c.poly(12f, 4f, 20.5f, 9f, 12f, 14f, 3.5f, 9f, close = true); c.poly(3.5f, 14f, 12f, 19f, 20.5f, 14f) }
                // Square brackets: a code of a name.
                Icon.CODE -> { c.poly(8.5f, 4.5f, 4.5f, 4.5f, 4.5f, 19.5f, 8.5f, 19.5f); c.poly(15.5f, 4.5f, 19.5f, 4.5f, 19.5f, 19.5f, 15.5f, 19.5f); c.dot(12f, 12f, 1.8f) }
                Icon.YEAR -> { c.r(4f, 5.5f, 20f, 20f, 2f); c.l(4f, 10f, 20f, 10f); c.l(8f, 3.5f, 8f, 7f); c.l(16f, 3.5f, 16f, 7f) }
                Icon.TAG -> { c.poly(3.5f, 6.5f, 15f, 6.5f, 20.5f, 12f, 15f, 17.5f, 3.5f, 17.5f, close = true); c.dot(14.5f, 12f, 1.3f) }
                Icon.MORE -> c.poly(6f, 9.5f, 12f, 15f, 18f, 9.5f)
                Icon.LESS -> c.poly(6f, 14.5f, 12f, 9f, 18f, 14.5f)
            }
        }
    }
}
