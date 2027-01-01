package dev.spiegl.flyingcarpet

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.media.ThumbnailUtils
import android.text.TextUtils
import android.util.LruCache
import android.util.Size
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.drawable.toBitmap
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Fork: the list of the file dialog — its five looks, the small pictures of the tiles, the grip.
// The measures are 白い熊's ("make it tight", 2026-12-31): none is made larger without asking.

/** How an entry stands: what a tap does (null: nothing), whether it is marked, whether it is in full colour. */
class Stand(val marked: Boolean, val bright: Boolean, val tap: (() -> Unit)?)

/** A line of the list: the heading of a directory with how much was found in it, or entries side by side. */
class FileLine(val heading: String?, val count: Int, val entries: List<FileDialogFiles.Entry>)

/** The kind of a file by the ending of its name. */
fun fileIcon(name: String): Icons.Icon = when (val ending = FileDialogFiles.ending(name)) {
    "pdf" -> Icons.Icon.PDF
    "ttf", "otf", "ttc", "woff", "woff2" -> Icons.Icon.FONT
    else -> when {
        ending in SkFoundKind.PICTURES.endings -> Icons.Icon.PICTURE
        ending in SkFoundKind.VIDEOS.endings -> Icons.Icon.VIDEO
        ending in SkFoundKind.AUDIO.endings -> Icons.Icon.AUDIO
        ending in SkFoundKind.APPS.endings -> Icons.Icon.PACKAGE
        ending in SkFoundKind.ARCHIVES.endings -> Icons.Icon.ARCHIVE
        ending in SkFoundKind.DOCUMENTS.endings -> Icons.Icon.DOCUMENT
        else -> Icons.Icon.FILE
    }
}

class FileListAdapter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val stand: (FileDialogFiles.Entry) -> Stand,
) : RecyclerView.Adapter<FileListAdapter.Holder>() {
    class Holder(val line: LinearLayout) : RecyclerView.ViewHolder(line)

    /** The directory the entries' paths begin in. */
    var at = File("/")
    private var lines: List<FileLine> = emptyList()
    private var look = FileDialogFiles.Look.COLUMNS
    private var columns = 1
    private var wide = false

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float) = Math.round(v * density)
    private val ink = Roles.color(context, "files.text")
    private val back = Roles.color(context, "files.back")
    private val info = Roles.color(context, "files.info")
    private val directory = Roles.color(context, "files.directory")
    private val mark = Roles.color(context, "files.mark")
    private val rule = Roles.color(context, "files.line")
    // When an entry was changed, the same in every language.
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT)

    @SuppressLint("NotifyDataSetChanged")
    fun show(lines: List<FileLine>, look: FileDialogFiles.Look, columns: Int, wide: Boolean) {
        this.lines = lines
        this.look = look
        this.columns = columns
        this.wide = wide
        notifyDataSetChanged()
    }

    /** The marks changed, nothing else. */
    fun restand() = notifyItemRangeChanged(0, lines.size, Unit)

    override fun getItemCount() = lines.size

    // Lines of different looks and column counts are never given to one another.
    override fun getItemViewType(position: Int) =
        if (lines[position].heading != null) 0 else 1 + look.ordinal + 10 * columns

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            if (viewType == 0) addView(Heading()) else repeat(columns) { i ->
                addView(
                    when (look) {
                        FileDialogFiles.Look.TILES, FileDialogFiles.Look.LARGE -> Tile(look == FileDialogFiles.Look.LARGE)
                        FileDialogFiles.Look.COMPACT -> Compact()
                        else -> Row(beside = i < columns - 1)
                    },
                )
            }
        },
    )

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val line = lines[position]
        if (line.heading != null) {
            (holder.line.getChildAt(0) as Heading).show(line)
            return
        }
        for (i in 0 until holder.line.childCount) {
            val cell = holder.line.getChildAt(i) as Cell
            val entry = line.entries.getOrNull(i)
            cell.visibility = if (entry == null) View.INVISIBLE else View.VISIBLE
            if (entry != null) cell.show(entry, stand(entry))
        }
    }

    private fun text(sp: Float, lineSp: Float, color: Int) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        includeFontPadding = false
        // Every line exactly this high, a Japanese one and a Latin one alike.
        isFallbackLineSpacing = false
        lineHeight = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, lineSp, resources.displayMetrics))
    }

    private inner class Heading : LinearLayout(context) {
        private val name = text(15f, 20f, ink).apply {
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.START
        }
        private val count = text(14f, 18f, info)
        private val line = Paint().apply { color = rule; strokeWidth = density }

        init {
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            setWillNotDraw(false)
            isAccessibilityHeading = true
            addView(ImageView(context).apply {
                setImageDrawable(Icons.drawable(context, Icons.Icon.DIRECTORY_FULL, directory, 20f))
            }, LayoutParams(dp(20f), dp(20f)))
            addView(name, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10f) })
            addView(count, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8f) })
        }

        fun show(of: FileLine) {
            name.text = of.heading
            count.text = of.count.toString()
        }

        override fun onDraw(canvas: Canvas) {
            val y = height - density / 2
            canvas.drawLine(0f, y, width.toFloat(), y, line)
        }
    }

    /** One entry in its place: the thin line under it and beside it, its mark, its tap. */
    private abstract inner class Cell(
        private val lined: Boolean,
        private val beside: Boolean,
        around: Int,
        private val markDp: Float,
    ) : FrameLayout(context) {
        protected val body = LinearLayout(context)
        private val line = Paint().apply { color = rule; strokeWidth = density }

        init {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            setWillNotDraw(false)
            addView(
                body,
                LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    .apply { if (lined) { leftMargin = around; rightMargin = around } else setMargins(around, around, around, around) },
            )
        }

        open fun show(entry: FileDialogFiles.Entry, stand: Stand) {
            body.foreground = if (!stand.marked) null else GradientDrawable().apply {
                cornerRadius = 12 * density
                setStroke(dp(markDp), mark)
            }
            body.isSelected = stand.marked
            val tap = stand.tap
            if (tap == null) {
                body.setOnClickListener(null)
                body.isClickable = false
                body.background = null
            } else {
                body.setOnClickListener { tap() }
                if (body.background == null) body.background = RippleDrawable(
                    ColorStateList.valueOf(Theme.ripple(mark)), null,
                    GradientDrawable().apply { cornerRadius = 12 * density; setColor(Color.WHITE) },
                )
            }
        }

        override fun onDraw(canvas: Canvas) {
            if (!lined) return
            val y = height - density / 2
            canvas.drawLine(0f, y, width.toFloat(), y, line)
            if (beside) {
                val x = width - density / 2
                canvas.drawLine(x, 0f, x, height.toFloat(), line)
            }
        }
    }

    private fun iconOf(entry: FileDialogFiles.Entry) =
        if (entry.directory) Icons.Icon.DIRECTORY_FULL else fileIcon(entry.name)

    private fun inkOf(entry: FileDialogFiles.Entry, stand: Stand) =
        if (entry.directory) directory else if (stand.bright) ink else back

    /** Columns and One column: 40 dp for a name of one line. */
    private inner class Row(beside: Boolean) : Cell(lined = true, beside = beside, around = dp(4f), markDp = 3f) {
        private val icon = ImageView(context)
        private val name = text(16f, 19f, ink).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        private val about = text(13f, 15f, info).apply { maxLines = 1 }

        init {
            body.gravity = Gravity.CENTER_VERTICAL
            body.setPadding(dp(10f), dp(3f), dp(10f), dp(3f))
            body.addView(icon, LinearLayout.LayoutParams(dp(24f), dp(24f)))
            body.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(name)
                addView(about)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12f) })
        }

        override fun show(entry: FileDialogFiles.Entry, stand: Stand) {
            super.show(entry, stand)
            icon.setImageDrawable(Icons.drawable(context, iconOf(entry), inkOf(entry, stand), 24f))
            name.text = entry.name
            name.setTextColor(if (stand.bright) ink else back)
            val date = stamp.format(Date(entry.changed))
            about.text = if (entry.directory) date else date + " · " + FileDialogFiles.size(entry.size)
        }
    }

    /** One line an entry, its name cut in the middle: 19 dp. */
    private inner class Compact : Cell(lined = true, beside = false, around = dp(4f), markDp = 2f) {
        private val icon = ImageView(context)
        private val name = text(14f, 17f, ink).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE }
        private val about = text(12f, 16f, info).apply { maxLines = 1 }

        init {
            body.gravity = Gravity.CENTER_VERTICAL
            body.setPadding(dp(8f), dp(1f), dp(8f), dp(1f))
            body.addView(icon, LinearLayout.LayoutParams(dp(16f), dp(16f)))
            body.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8f) })
            body.addView(about, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(10f) })
        }

        override fun show(entry: FileDialogFiles.Entry, stand: Stand) {
            super.show(entry, stand)
            icon.setImageDrawable(Icons.drawable(context, iconOf(entry), inkOf(entry, stand), 16f))
            name.text = entry.name
            name.setTextColor(if (stand.bright) ink else back)
            about.text = listOfNotNull(
                if (wide) stamp.format(Date(entry.changed)) else null,
                if (entry.directory) null else FileDialogFiles.size(entry.size),
            ).joinToString(" · ")
        }
    }

    /** A tile: the picture of a file that has one, else its icon as large as a picture would be. */
    private inner class Tile(private val large: Boolean) :
        Cell(lined = false, beside = false, around = dp(1f), markDp = 3f) {
        private val box = TileBox(context, if (large) 3f / 4f else 4f / 5f)
        private val name = text(13f, 15f, ink).apply {
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_HORIZONTAL
        }
        private val about = text(12f, 14f, info).apply { maxLines = 1; gravity = Gravity.CENTER_HORIZONTAL }
        private var loading: Job? = null

        init {
            body.orientation = LinearLayout.VERTICAL
            body.setPadding(dp(4f), dp(4f), dp(4f), dp(2f))
            val full = ViewGroup.LayoutParams.MATCH_PARENT
            val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
            body.addView(box, LinearLayout.LayoutParams(full, wrap))
            body.addView(name, LinearLayout.LayoutParams(full, wrap).apply { topMargin = dp(1f) })
            if (large) body.addView(about, LinearLayout.LayoutParams(full, wrap))
        }

        override fun show(entry: FileDialogFiles.Entry, stand: Stand) {
            super.show(entry, stand)
            name.text = entry.name
            name.setTextColor(if (stand.bright) ink else back)
            about.text =
                if (entry.directory) stamp.format(Date(entry.changed)) else FileDialogFiles.size(entry.size)
            loading?.cancel()
            val file = File(at, entry.path)
            val kept = if (entry.directory) null else FilePictures.kept(file, entry)
            box.icon(iconOf(entry), inkOf(entry, stand), entry.directory)
            box.picture(kept, stand.bright)
            if (kept == null && !entry.directory && FilePictures.has(entry)) loading = scope.launch {
                val made = withContext(FilePictures.maker) {
                    FilePictures.make(context.applicationContext, file, entry)
                }
                if (made != null) box.picture(made, stand.bright)
            }
        }
    }

    /** The picture box of a tile, [ratio] as high as it is wide. */
    private class TileBox(context: Context, private val ratio: Float) : FrameLayout(context) {
        private val picture = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        private var icon: Drawable? = null
        private var whole = false

        init {
            setWillNotDraw(false)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) =
                    outline.setRoundRect(0, 0, view.width, view.height, 8 * view.resources.displayMetrics.density)
            }
            addView(picture, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        fun icon(icon: Icons.Icon, color: Int, whole: Boolean) {
            this.icon = Icons.drawable(context, icon, color)
            this.whole = whole
            invalidate()
        }

        fun picture(of: Bitmap?, bright: Boolean) {
            picture.setImageBitmap(of)
            picture.alpha = if (bright) 1f else 0.45f
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(width * ratio), MeasureSpec.EXACTLY),
            )
        }

        override fun onDraw(canvas: Canvas) {
            val icon = icon?.takeIf { picture.drawable == null || (picture.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap == null } ?: return
            // An icon is drawn with a margin inside its square of 24 units: it is enlarged by it.
            // A directory is 17 units wide and 13 high, the others about 19 high.
            val side = Math.round(if (whole) minOf(width * 24f / 19f, height * 24f / 15f) else height * 24f / 20f)
            // The directory's middle lies half a unit under the square's.
            val top = (height - side) / 2 - if (whole) side / 48 else 0
            icon.setBounds((width - side) / 2, top, (width + side) / 2, top + side)
            icon.draw(canvas)
        }
    }
}

/**
 * The small pictures of the tiles: a picture or a video as it looks, a package by its icon. Made
 * off the main thread, only for the tiles on the screen, and kept in memory while the app runs.
 */
private object FilePictures {
    private const val EDGE = 360

    val maker = Dispatchers.IO.limitedParallelism(4)

    /** Counted in kilobytes. */
    private val kept = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    private fun key(file: File, entry: FileDialogFiles.Entry) = "${file.path}|${entry.changed}|${entry.size}"

    fun kept(file: File, entry: FileDialogFiles.Entry): Bitmap? = kept[key(file, entry)]

    fun has(entry: FileDialogFiles.Entry): Boolean = when (SkFoundKind.of(entry.name, entry.directory)) {
        SkFoundKind.PICTURES, SkFoundKind.VIDEOS -> true
        else -> FileDialogFiles.ending(entry.name) == "apk"
    }

    /** Null where no picture can be made. */
    fun make(context: Context, file: File, entry: FileDialogFiles.Entry): Bitmap? = try {
        when (SkFoundKind.of(entry.name, false)) {
            SkFoundKind.PICTURES -> image(file)
            SkFoundKind.VIDEOS -> ThumbnailUtils.createVideoThumbnail(file, Size(EDGE, EDGE), null)
            else -> context.packageManager.getPackageArchiveInfo(file.path, 0)?.applicationInfo
                ?.apply { sourceDir = file.path; publicSourceDir = file.path }
                ?.loadIcon(context.packageManager)?.toBitmap(192, 192)
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }?.also { kept.put(key(file, entry), it) }

    private fun image(file: File): Bitmap? {
        try {
            return ThumbnailUtils.createImageThumbnail(file, Size(EDGE, EDGE), null)
        } catch (e: Exception) {
            // Not a kind it knows: by hand below.
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var by = 1
        while (bounds.outWidth / (by * 2) >= EDGE && bounds.outHeight / (by * 2) >= EDGE) by *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = by })
    }
}

/**
 * The grip of a list that does not fit, on a thin line at its right edge. Only the grip is
 * dragged; every other touch goes to the list underneath. While it is held it follows the finger,
 * and the list follows it.
 */
class ListGrip(context: Context, private val list: RecyclerView) : View(context) {
    private val density = resources.displayMetrics.density
    private val rule = Paint().apply { color = Roles.color(context, "files.divider") }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Roles.color(context, "files.grip") }
    private var held = false
    private var pulled = 0f
    private var lastY = 0f

    init {
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = invalidate()
        })
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> invalidate() }
    }

    private val manager get() = list.layoutManager as LinearLayoutManager
    private val long get() = minOf(72 * density, height / 3f)

    /** How many lines of the list are out of sight. */
    private fun more(): Int {
        if (!list.canScrollVertically(1) && !list.canScrollVertically(-1)) return 0
        val shown = manager.findLastVisibleItemPosition() - manager.findFirstVisibleItemPosition() + 1
        return ((list.adapter?.itemCount ?: 0) - shown).coerceAtLeast(1)
    }

    /** How far down the list stands, from 0 to 1. */
    private fun part(): Float {
        if (!list.canScrollVertically(1)) return 1f
        val first = manager.findFirstVisibleItemPosition()
        val view = manager.findViewByPosition(first) ?: return 0f
        val off = if (view.height == 0) 0f else (list.paddingTop - view.top).toFloat() / view.height
        return ((first + off) / more()).coerceIn(0f, 1f)
    }

    private fun top() = (height - long) * if (held) pulled else part()

    override fun onDraw(canvas: Canvas) {
        if (more() == 0) return
        val right = width - 2.5f * density
        canvas.drawRect(right - 1.25f * density, 0f, right, height.toFloat(), rule)
        val wide = (if (held) 8 else 6) * density
        val top = top()
        canvas.drawRoundRect(width - wide, top, width.toFloat(), top + long, wide / 2, wide / 2, ink)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val top = top()
                val near = 10 * density
                if (more() == 0 || event.y < top - near || event.y > top + long + near) return false
                parent.requestDisallowInterceptTouchEvent(true)
                list.stopScroll()
                pulled = part()
                held = true
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> if (held) {
                pulled = (pulled + (event.y - lastY) / (height - long).coerceAtLeast(1f)).coerceIn(0f, 1f)
                lastY = event.y
                val count = list.adapter?.itemCount ?: 0
                // At the very end the last entry is laid bare whole.
                if (pulled >= 1f) list.scrollToPosition(count - 1) else {
                    val to = pulled * more()
                    val high = list.getChildAt(0)?.height ?: 0
                    manager.scrollToPositionWithOffset(to.toInt(), -((to - to.toInt()) * high).toInt())
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> held = false
        }
        invalidate()
        return true
    }
}
