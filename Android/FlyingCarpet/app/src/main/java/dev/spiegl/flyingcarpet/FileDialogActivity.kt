package dev.spiegl.flyingcarpet

import android.app.Dialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.graphics.text.LineBreakConfig
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fork: the one file dialog of the house (白い熊, 2026-12-31; the black-yellow theme's "File
 * dialog"), here in the two forms this app needs: files opened, and a directory chosen. Almost
 * the whole screen, the app dimmed around it. From the top: what is done; the list's tools, the
 * path, the storage; the list in a box of its own, in one of five looks; Cancel and the main
 * pill, which repeats the head's icon. In little room the head and the storage step aside, then
 * the tools.
 *
 * It is asked through [FileDialogContract], which also takes Android's picker where the access
 * to all files is missing. The search is [FileDialogSearch], the list [FileListAdapter]. After
 * the Compose dialog of 白い熊 走査 (sk/SkFileDialog.kt); the measures are the theme's.
 */
class FileDialogActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_FORM = "form"
        const val EXTRA_PURPOSE = "purpose"
        const val EXTRA_START = "start"
        const val EXTRA_ENDINGS = "endings"
        const val EXTRA_PREFIX = "prefix"
        /** The path of the file that holds the chosen paths, parted by NUL. */
        const val EXTRA_ANSWER = "answer"
        private const val KEY_AT = "at"
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val FULL = ViewGroup.LayoutParams.MATCH_PARENT
    }

    private enum class Menu { ORDER, LOOK, PLACES }

    private var form = FileForm.OPEN
    private var endings = emptySet<String>()
    private var prefix = ""
    private var volumes = emptyList<FileDialogFiles.Volume>()

    lateinit var at: File
        private set
    /** What lies in the open directory; null while it is read, and where it cannot be read. */
    private var read: List<FileDialogFiles.Entry>? = null
    private var reading = true
    private var order = FileDialogFiles.Order.NAME
    var hidden = false
        private set
    private var look = FileDialogFiles.Look.COLUMNS
    // By the path from the open directory, since a search finds what lies further down.
    private var marked = emptySet<String>()
    private var shown = emptyList<FileDialogFiles.Entry>()
    private var lately = emptyList<File>()

    /** The search while it is open. */
    private var search: FileDialogSearch? = null
    private var tree: SkFileTree? = null
    private var found: SkFound? = null
    private var tagList = emptyList<SkTag>()

    private var readJob: Job? = null
    private var walkJob: Job? = null
    private var findJob: Job? = null
    private var roomJob: Job? = null
    private var asking: Dialog? = null

    // The room there is, in dp, and what it leaves out.
    private var low = false
    private var veryLow = false

    private lateinit var panel: FrameLayout
    private lateinit var head: View
    private lateinit var tools: LinearLayout
    private lateinit var searchBox: LinearLayout
    private lateinit var helpBox: FrameLayout
    private lateinit var body: LinearLayout
    private lateinit var pathBox: LinearLayout
    private lateinit var room: LinearLayout
    private lateinit var filters: SkFilterHead
    private lateinit var countText: TextView
    private lateinit var headPill: Button
    private lateinit var saying: TextView
    private lateinit var listHolder: View
    private lateinit var list: RecyclerView
    private lateinit var adapter: FileListAdapter
    private lateinit var foot: LinearLayout
    private lateinit var mainPill: Button
    private var menuLayer: View? = null

    private val density by lazy { resources.displayMetrics.density }
    fun dp(v: Float) = Math.round(v * density)
    fun role(key: String) = Roles.color(this, key)

    private val directoryForm get() = form == FileForm.DIRECTORY
    private val formIcon get() = if (directoryForm) Icons.Icon.DIRECTORY_FULL else Icons.Icon.FILE
    private val formColor get() = role(if (directoryForm) "files.directory" else "files.open")

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguage.reassert(this)
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        form = FileForm.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_FORM) } ?: FileForm.OPEN
        endings = intent.getStringArrayExtra(EXTRA_ENDINGS).orEmpty().toSet()
        prefix = intent.getStringExtra(EXTRA_PREFIX).orEmpty()
        order = FileDialogFiles.order(this)
        hidden = FileDialogFiles.hidden(this)
        look = FileDialogFiles.look(this, form)
        volumes = FileDialogFiles.volumes(this)
        val used = FileDialogFiles.used(this)
        val start = savedInstanceState?.getString(KEY_AT) ?: intent.getStringExtra(EXTRA_START) ?: used.firstOrNull()
        at = FileDialogFiles.nearest(start?.let(::File), volumes.map { it.root })

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        setContentView(screen())
        onBackPressedDispatcher.addCallback(this) {
            when {
                menuLayer != null -> closeMenu()
                search?.closePanel() == true -> Unit
                else -> finish()
            }
        }
        lifecycleScope.launch {
            tagList = withContext(Dispatchers.IO) { SkTagStore.tags(applicationContext) }
            search?.let { find(); renderSearch() }
        }
        readDirectory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_AT, at.path)
    }

    override fun onDestroy() {
        asking?.dismiss()
        super.onDestroy()
    }

    // ── The parts ───────────────────────────────────────────────────────────────────────────

    fun text(words: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = words
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }

    fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun frame(color: Int, widthDp: Float, cornerDp: Float, ground: Int = Color.TRANSPARENT) = GradientDrawable().apply {
        setColor(ground)
        setStroke(dp(widthDp).coerceAtLeast(1), color)
        cornerRadius = cornerDp * density
    }

    /** A round place to tap with an icon in it. */
    fun round(icon: Icons.Icon, sizeDp: Float, iconDp: Float, label: String, onClick: () -> Unit) = ImageView(this).apply {
        setImageDrawable(Icons.drawable(context, icon, role("files.tool"), iconDp))
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = label
        tooltipText = label
        background = RippleDrawable(
            ColorStateList.valueOf(Theme.ripple(role("files.tool"))), null,
            GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) },
        )
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        setOnClickListener { onClick() }
    }

    fun place(
        width: Int = FULL, height: Int = WRAP, weight: Float = 0f,
        left: Float = 0f, top: Float = 0f, right: Float = 0f, bottom: Float = 0f,
    ) = LinearLayout.LayoutParams(width, height, weight).apply {
        marginStart = dp(left); topMargin = dp(top); marginEnd = dp(right); bottomMargin = dp(bottom)
    }

    private fun divider() = View(this).apply {
        setBackgroundColor(role("files.divider"))
        layoutParams = LinearLayout.LayoutParams(FULL, dp(1f))
    }

    private fun screen(): View {
        val inside = column()
        head = head()
        inside.addView(head)
        tools = row().apply { setPaddingRelative(dp(18f), 0, dp(10f), 0) }
        inside.addView(tools, LinearLayout.LayoutParams(FULL, dp(52f)))
        searchBox = column().apply { isVisible = false }
        inside.addView(searchBox, place(bottom = 8f))
        helpBox = FrameLayout(this).apply { isVisible = false }
        inside.addView(helpBox, place(height = 0, weight = 1f, left = 14f, right = 14f, bottom = 4f))
        body = body()
        inside.addView(body, place(height = 0, weight = 1f))
        foot = foot()
        inside.addView(foot, place(left = 14f, top = 18f, right = 14f, bottom = 14f))

        panel = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(role("files.bg")); cornerRadius = 24 * density }
            foreground = frame(role("files.frame"), 3f, 24f)
            setPadding(dp(3f), dp(3f), dp(3f), dp(3f))
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            addView(inside, FrameLayout.LayoutParams(FULL, FULL))
            addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                if (r - l != or - ol || b - t != ob - ot) post { fit() }
            }
        }
        return FrameLayout(this).apply {
            setBackgroundColor(Roles.alpha(role("files.surround"), 0.70f))
            // A tap beside the panel does nothing.
            isClickable = true
            isSoundEffectsEnabled = false
            addView(panel, FrameLayout.LayoutParams(FULL, FULL))
            ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                val taken = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime(),
                )
                val typing = insets.isVisible(WindowInsetsCompat.Type.ime())
                if (typing != keyboardOpen) {
                    keyboardOpen = typing
                    view.post { fit() }
                }
                val edge = dp(10f)
                view.setPadding(taken.left + edge, taken.top + edge, taken.right + edge, taken.bottom + edge)
                WindowInsetsCompat.CONSUMED
            }
        }
    }

    private fun head(): View = column().apply {
        addView(row().apply {
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            addView(ImageView(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2.5f), formColor) }
                setImageDrawable(Icons.drawable(context, formIcon, formColor, 28f))
                scaleType = ImageView.ScaleType.CENTER
            }, LinearLayout.LayoutParams(dp(50f), dp(50f)))
            addView(column().apply {
                addView(text(
                    getString(if (directoryForm) R.string.sk_files_directory_title else R.string.sk_files_open_title),
                    22f, role("files.title"), bold = true,
                ).apply { isAccessibilityHeading = true })
                val purpose = intent.getStringExtra(EXTRA_PURPOSE).orEmpty()
                if (purpose.isNotEmpty()) addView(text(purpose, 14f, role("files.info")).apply {
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }, place(top = 2f))
            }, place(width = 0, weight = 1f, left = 14f))
        })
        addView(divider())
    }

    private fun body(): LinearLayout = column().apply {
        pathBox = row().apply { background = frame(role("files.box"), 1.25f, 14f) }
        addView(pathBox, place(left = 14f, right = 14f))
        room = column()
        addView(room, place(left = 18f, top = 8f, right = 18f))
        filters = SkFilterHead(context).apply {
            screen = FileFilters.SCREEN
            isVisible = false
            listener = object : SkFilterHead.Listener {
                override fun onClearAll() { search?.clearFilters() }
                override fun onState(stateId: String?) {
                    search?.kind(SkFoundKind.entries.firstOrNull { it.name == stateId })
                }
                override fun onChip(group: SkFilterModel.Group, chip: SkFilterModel.Chip) {
                    search?.toggle(FileFilters.tagOf(chip))
                }
                override fun onOpen(open: Boolean) = fit()
            }
        }
        addView(filters, place(left = 4f, right = 4f))
        addView(listBox(), place(height = 0, weight = 1f, left = 14f, top = 10f, right = 14f, bottom = 4f))
    }

    /** The list, in a box of its own that takes the room that is left. */
    private fun listBox(): View = column().apply {
        background = GradientDrawable().apply { setColor(role("files.bg")); cornerRadius = 16 * density }
        foreground = frame(role("files.box"), 1.25f, 16f)
        val line = dp(1.25f)
        setPadding(line, line, line, line)
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
        countText = text("", 14f, role("files.info")).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            // Japanese breaks between phrases, not inside a word.
            if (Build.VERSION.SDK_INT >= 33) lineBreakWordStyle = LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE
        }
        headPill = ForkDialog.pill(context, "") { headPressed() }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
        }
        addView(row().apply {
            minimumHeight = dp(48f)
            setPaddingRelative(dp(16f), 0, dp(8f), 0)
            addView(countText, place(width = 0, weight = 1f, right = 8f))
            addView(headPill, LinearLayout.LayoutParams(WRAP, WRAP))
        })
        addView(divider())
        saying = text("", 15f, role("files.info")).apply { setPadding(dp(16f), dp(16f), dp(16f), dp(16f)) }
        addView(saying)
        this@FileDialogActivity.adapter = FileListAdapter(context, lifecycleScope, ::stand)
        list = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@FileDialogActivity.adapter
            itemAnimator = null
            clipToPadding = false
        }
        filters.attachScrolling(list)
        listHolder = FrameLayout(context).apply {
            addView(list, FrameLayout.LayoutParams(FULL, FULL))
            addView(ListGrip(context, list), FrameLayout.LayoutParams(dp(20f), FULL, Gravity.END))
        }
        addView(listHolder, LinearLayout.LayoutParams(FULL, 0, 1f))
    }

    private fun foot(): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        addView(ForkDialog.pill(context, getString(R.string.ui_s_cancel)) { finish() }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            ForkDialog.icon(this, Icons.Icon.CLOSE, IconRole.VIEW, 18)
        }, LinearLayout.LayoutParams(WRAP, WRAP))
        mainPill = ForkDialog.pill(context, "", main = true) { done() }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }
        addView(mainPill, LinearLayout.LayoutParams(WRAP, WRAP))
    }

    // ── Fitting the room ────────────────────────────────────────────────────────────────────

    /** The keyboard is open. */
    private var keyboardOpen = false

    /** A search in so little room that the path, the filters and mostly the tools step aside for what is found. */
    private var tight = false

    /** The filters are open on the folded or half-open screen. */
    private var filtering = false

    private fun isFiltering(): Boolean =
        search?.spec != null && found?.let { it.error == null } == true && !helpBox.isVisible &&
            filters.isOpen && panel.height / density < 1100

    private fun fit() {
        val high = panel.height / density
        // While the filters are open there, the head, the path and the storage step aside, so that
        // the list keeps its room (白い熊, 2026-12-31); on the unfolded screen all of it has room.
        filtering = isFiltering()
        val short = high < if (search == null) 560 else 700
        low = short || filtering
        veryLow = high < 330
        head.isVisible = !low
        room.isVisible = !low
        // While a search is typed in little room, the path, the filters and the foot step aside, so
        // that what is found can be seen; they are back as soon as the keyboard is closed. A screen
        // that is low without a keyboard keeps the foot.
        val typing = search != null && short && keyboardOpen
        tight = typing || search != null && high < 450
        pathBox.isVisible = !tight && !filtering
        val toolless = veryLow || search != null && high < 450
        tools.isVisible = !toolless
        foot.isVisible = !typing
        // Without head and tools the first thing keeps its distance from the frame.
        (searchBox.parent as View).setPadding(0, if (toolless) dp(10f) else 0, 0, 0)
        filters.little = low
        filters.linesMost = Math.round(panel.height * 0.3f)
        search?.fit(veryLow)
        closeMenu()
        renderFilters()
        renderList(toTop = false)
        layFoot()
    }

    /** Side by side, 12 dp apart; where they do not fit, under each other at the right, Cancel above. */
    private fun layFoot() {
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val cancel = foot.getChildAt(0)
        cancel.measure(any, any)
        mainPill.measure(any, any)
        val stacked = cancel.measuredWidth + dp(12f) + mainPill.measuredWidth > panel.width - 2 * dp(3f) - 2 * dp(14f)
        foot.orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        mainPill.layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply {
            if (stacked) topMargin = dp(8f) else marginStart = dp(12f)
        }
    }

    // ── Directories ─────────────────────────────────────────────────────────────────────────

    /** The marks are dropped, and a search ends, where another directory is entered. */
    private fun enter(dir: File) {
        closeMenu()
        if (dir == at) return
        marked = emptySet()
        at = dir
        endSearch()
        readDirectory()
    }

    private fun readDirectory() {
        readJob?.cancel()
        read = null
        reading = true
        renderTools()
        renderPath()
        renderRoom()
        renderList(toTop = true)
        val dir = at
        readJob = lifecycleScope.launch {
            val (lies, places) = withContext(Dispatchers.IO) {
                FileDialogFiles.list(dir) to FileDialogFiles.used(this@FileDialogActivity).map(::File)
                    .filter { it != dir && it.isDirectory }.take(6)
            }
            read = lies
            reading = false
            lately = places
            renderList(toTop = true)
        }
    }

    /** The storage that holds the open directory; null above all of them, where a typed path may lead. */
    private fun volume() = volumes.filter { FileDialogFiles.within(at, it.root) }.maxByOrNull { it.root.path.length }

    private fun takes(e: FileDialogFiles.Entry) =
        !directoryForm && !e.directory && (endings.isEmpty() || FileDialogFiles.ending(e.name) in endings) &&
            e.name.startsWith(prefix)

    private fun stand(e: FileDialogFiles.Entry): Stand = when {
        e.directory -> Stand(marked = false, bright = true) { enter(File(at, e.path)) }
        takes(e) -> Stand(e.path in marked, bright = true) {
            marked = when {
                form != FileForm.OPEN_SEVERAL -> setOf(e.path)
                e.path in marked -> marked - e.path
                else -> marked + e.path
            }
            renderMarks()
        }
        else -> Stand(marked = false, bright = false, tap = null)
    }

    // What is out of sight is not taken along.
    private fun taken() = if (marked.isEmpty()) emptyList() else shown.map { it.path }.filter { it in marked }

    private fun done() {
        val chosen = if (directoryForm) listOf(at.path) else taken().map { File(at, it).path }
        if (chosen.isEmpty()) return
        val answer = File.createTempFile("chosen", null, cacheDir)
        answer.writeText(chosen.joinToString("\u0000"))
        // One file that was found further down was found in its own directory.
        FileDialogFiles.keepUsed(this, if (chosen.size == 1 && !directoryForm) File(chosen[0]).parent ?: at.path else at.path)
        setResult(RESULT_OK, Intent().putExtra(EXTRA_ANSWER, answer.path))
        finish()
    }

    // ── Drawing ─────────────────────────────────────────────────────────────────────────────

    private fun renderTools() {
        tools.removeAllViews()
        tools.addView(text(getString(R.string.sk_files_location), 20f, role("files.title")).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, place(width = 0, weight = 1f))
        val searching = search != null
        tools.addView(round(
            if (searching) Icons.Icon.SEARCH_OFF else Icons.Icon.SEARCH, 44f, 24f,
            getString(if (searching) R.string.sk_files_search_end else R.string.sk_files_search_by),
        ) { if (searching) stopSearch() else startSearch() })
        tools.addView(round(icon(order), 44f, 24f, getString(R.string.sk_files_sort)) { openMenu(Menu.ORDER) })
        tools.addView(round(icon(look), 44f, 24f, getString(R.string.sk_files_look)) { openMenu(Menu.LOOK) })
        tools.addView(round(
            if (hidden) Icons.Icon.EYE else Icons.Icon.EYE_OFF, 44f, 24f,
            getString(if (hidden) R.string.sk_files_hidden else R.string.sk_files_hidden_off),
        ) {
            hidden = !hidden
            FileDialogFiles.keepHidden(this, hidden)
            renderTools()
            if (searching) walk()
            renderList(toTop = true)
        })
    }

    private fun icon(order: FileDialogFiles.Order) = when (order) {
        FileDialogFiles.Order.NAME -> Icons.Icon.ORDER_NAME
        FileDialogFiles.Order.NEWEST -> Icons.Icon.ORDER_NEWEST
        FileDialogFiles.Order.SIZE -> Icons.Icon.ORDER_SIZE
        FileDialogFiles.Order.KIND -> Icons.Icon.ORDER_KIND
    }

    private fun icon(look: FileDialogFiles.Look) = when (look) {
        FileDialogFiles.Look.COLUMNS -> Icons.Icon.LOOK_COLUMNS
        FileDialogFiles.Look.LIST -> Icons.Icon.LOOK_LIST
        FileDialogFiles.Look.COMPACT -> Icons.Icon.LOOK_COMPACT
        FileDialogFiles.Look.TILES -> Icons.Icon.LOOK_TILES
        FileDialogFiles.Look.LARGE -> Icons.Icon.LOOK_LARGE
    }

    /**
     * The path in its box: the storage, which opens the places, and every directory down to the
     * open one, each a way there. A long press anywhere on it asks for a path to be typed.
     */
    private fun renderPath() {
        pathBox.removeAllViews()
        val ink = role("files.text")
        val dim = role("files.info")
        val volume = volume()
        val parts = generateSequence(at) { if (it == volume?.root) null else it.parentFile }.toList().reversed()
        val typing = View.OnLongClickListener { typePath(); true }
        pathBox.setOnLongClickListener(typing)
        pathBox.addView(row().apply {
            contentDescription = getString(R.string.sk_files_places)
            setPaddingRelative(dp(12f), 0, 0, 0)
            background = Theme.rowRipple(role("files.tool"))
            setOnClickListener { openMenu(Menu.PLACES) }
            setOnLongClickListener(typing)
            addView(ImageView(context).apply {
                setImageDrawable(Icons.drawable(context, Icons.Icon.DIRECTORY_FULL, role("files.directory"), 22f))
            }, LinearLayout.LayoutParams(dp(22f), dp(22f)))
            val alone = parts.size == 1
            addView(text(volume?.label ?: "/", 15f, if (alone) ink else dim, bold = alone).apply {
                maxWidth = dp(180f)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPaddingRelative(dp(8f), dp(10f), 0, dp(10f))
            })
            addView(ImageView(context).apply {
                setImageDrawable(Icons.drawable(context, Icons.Icon.MORE, dim, 16f))
                scaleType = ImageView.ScaleType.CENTER
            }, LinearLayout.LayoutParams(dp(20f), dp(20f)))
        })
        val steps = row().apply { setPaddingRelative(0, 0, dp(8f), 0) }
        for (dir in parts.drop(1)) {
            val last = dir == at
            steps.addView(text("›", 17f, dim).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(18f), WRAP))
            steps.addView(text(dir.name, 15f, if (last) ink else dim, bold = last).apply {
                maxLines = 1
                setPadding(dp(8f), dp(10f), dp(8f), dp(10f))
                if (!last) {
                    background = Theme.rowRipple(role("files.tool"))
                    setOnClickListener { enter(dir) }
                }
                setOnLongClickListener(typing)
            })
        }
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(steps)
        }
        pathBox.addView(scroll, place(width = 0, weight = 1f))
        // The open directory is the end of the path, and the end is what is in sight.
        scroll.post { scroll.scrollTo(steps.width, 0) }
    }

    /** How full the storage is, in words and as a bar; in the warning's colour where less than a tenth is free. */
    private fun renderRoom() {
        roomJob?.cancel()
        val root = volume()?.root ?: at
        roomJob = lifecycleScope.launch {
            val (all, free) = withContext(Dispatchers.IO) { root.totalSpace to root.usableSpace }
            room.removeAllViews()
            val low = all > 0 && free < all / 10
            val dim = role("files.info")
            val ink = role(if (low) "files.storage.low" else "files.storage")
            fun size(bytes: Long) = FileDialogFiles.size(bytes)
            room.addView(row().apply {
                addView(text(if (all > 0) getString(R.string.sk_files_used, size(all - free), size(all)) else " ", 12f, dim)
                    .apply { maxLines = 1 }, place(width = 0, weight = 1f))
                addView(text(if (all > 0) getString(R.string.sk_files_free, size(free)) else " ", 12f, if (low) ink else dim)
                    .apply { maxLines = 1 })
            })
            val part = if (all > 0) ((all - free).toFloat() / all).coerceIn(0f, 1f) else 0f
            room.addView(row().apply {
                background = GradientDrawable().apply { setColor(role("files.line")); cornerRadius = 2 * density }
                outlineProvider = ViewOutlineProvider.BACKGROUND
                clipToOutline = true
                addView(View(context).apply { setBackgroundColor(ink) }, LinearLayout.LayoutParams(0, FULL, part))
                addView(View(context), LinearLayout.LayoutParams(0, FULL, 1f - part))
            }, LinearLayout.LayoutParams(FULL, dp(4f)).apply { topMargin = dp(2f) })
        }
    }

    private val looking get() = search?.spec != null

    /** What lies here, or what the search found, by directory. */
    private fun groups(): List<Pair<String?, List<FileDialogFiles.Entry>>> {
        if (looking) return found?.groups.orEmpty()
        val lying = FileDialogFiles.sorted(read.orEmpty().filter { hidden || !it.name.startsWith(".") }, order)
        return if (lying.isEmpty()) emptyList() else listOf(null to lying)
    }

    private fun renderList(toTop: Boolean) {
        val wide = panel.width / density
        if (wide <= 0) return
        val groups = groups()
        shown = groups.flatMap { it.second }
        val room = wide - 2 * 14 - 2 * 3
        val columns = when (look) {
            FileDialogFiles.Look.COLUMNS -> (room / 300).toInt()
            FileDialogFiles.Look.LIST, FileDialogFiles.Look.COMPACT -> 1
            FileDialogFiles.Look.TILES -> (room / 104).toInt()
            FileDialogFiles.Look.LARGE -> (room / 168).toInt()
        }.coerceAtLeast(1)
        val here = volume()?.takeIf { it.root == at }?.label ?: at.name
        val lines = groups.flatMap { (dir, of) ->
            val heading = when {
                dir == null -> emptyList()
                dir.isEmpty() -> listOf(FileLine(here, of.size, emptyList()))
                else -> listOf(FileLine("/ " + dir.replace("/", " / "), of.size, emptyList()))
            }
            heading + of.chunked(columns).map { FileLine(null, 0, it) }
        }
        val tiles = look == FileDialogFiles.Look.TILES || look == FileDialogFiles.Look.LARGE
        list.setPadding(0, if (tiles) dp(2f) else 0, 0, dp(8f))
        adapter.at = at
        adapter.show(lines, look, columns, wide >= 560)
        if (toTop) list.scrollToPosition(0)

        val error = found?.error?.takeIf { looking }
        val says = when {
            error != null -> getString(R.string.sk_search_regex_error, error)
            shown.isNotEmpty() -> null
            looking -> if (found?.done == true) getString(R.string.sk_files_none) else null
            reading -> null
            read == null -> getString(R.string.sk_files_unreadable)
            read.isNullOrEmpty() -> getString(R.string.sk_files_empty)
            else -> getString(R.string.sk_files_none)
        }
        saying.text = says
        saying.setTextColor(role(if (error != null || !looking && !reading && read == null) "warn.warning" else "files.info"))
        saying.isVisible = says != null
        listHolder.isVisible = says == null
        countText.text = when {
            looking -> getString(if (found?.done == true) R.string.sk_search_results else R.string.sk_search_running)
            reading -> getString(R.string.sk_files_reading)
            read == null -> ""
            else -> getString(R.string.sk_files_count, shown.count { it.directory }, shown.count { !it.directory })
        }
        renderMarks()
    }

    /** What the marks change: the entries, the pill over the list, the main pill. */
    private fun renderMarks() {
        adapter.restand()
        val can = if (form == FileForm.OPEN_SEVERAL) shown.filter { takes(it) } else emptyList()
        val all = can.isNotEmpty() && can.all { it.path in marked }
        headPill.isVisible = directoryForm || can.isNotEmpty()
        if (directoryForm) {
            headPill.text = getString(R.string.sk_files_new_directory)
            lead(headPill, Icons.Icon.NEW_DIRECTORY, role("files.directory"), 18f)
        } else {
            headPill.text = getString(if (all) R.string.sk_files_mark_none else R.string.sk_files_mark_all)
            lead(headPill, if (all) Icons.Icon.MARK_NONE else Icons.Icon.MARK_ALL, role("files.tool"), 18f)
        }
        val taken = taken().size
        mainPill.text = when {
            directoryForm -> getString(R.string.sk_files_use)
            form == FileForm.OPEN_SEVERAL && taken > 0 -> getString(R.string.sk_files_open_several, taken)
            else -> getString(R.string.sk_files_open)
        }
        // Nothing is chosen in a directory that cannot be read.
        val ready = !reading && read != null && (directoryForm || taken > 0)
        mainPill.isEnabled = ready
        lead(mainPill, formIcon, if (ready) formColor else Roles.alpha(formColor, 0.38f), 20f)
        layFoot()
    }

    fun lead(view: TextView, icon: Icons.Icon, color: Int, sizeDp: Float) {
        view.setCompoundDrawablesRelative(Icons.drawable(this, icon, color, sizeDp), null, null, null)
        view.compoundDrawablePadding = dp(6f)
    }

    private fun headPressed() {
        if (directoryForm) {
            newDirectory()
            return
        }
        val can = shown.filter { takes(it) }.map { it.path }
        marked = if (marked.containsAll(can)) emptySet() else marked + can
        renderMarks()
    }

    // ── The search ──────────────────────────────────────────────────────────────────────────

    private fun startSearch() {
        search = FileDialogSearch(this, searchBox, helpBox).apply {
            onEnd = { stopSearch() }
            onChange = { find(); renderSearch() }
            onPanel = { renderSearch() }
        }
        searchBox.isVisible = true
        renderTools()
        // Walked from the opening of the search on, so that the names are there when something is typed.
        walk()
        fit()
        renderSearch()
        search?.focus()
    }

    private fun stopSearch() {
        endSearch()
        renderTools()
        renderList(toTop = true)
    }

    private fun endSearch() {
        search ?: return
        search?.end()
        search = null
        walkJob?.cancel()
        findJob?.cancel()
        tree = null
        found = null
        searchBox.isVisible = false
        fit()
        renderSearch()
    }

    private fun walk() {
        walkJob?.cancel()
        val walked = SkFileTree(at, hidden)
        tree = walked
        walkJob = lifecycleScope.launch(Dispatchers.IO) { walked.walk { isActive } }
        find()
    }

    private fun find() {
        findJob?.cancel()
        val spec = search?.spec
        // What was found before stays in sight until the new search has something to show.
        if (spec == null) found = null
        val tree = tree
        // The tags are counted from the names also while nothing is looked for.
        if (tree == null) return
        val finder = tree.Finder(spec ?: SkSearchSpec("", false), tagList, order)
        var first = true
        findJob = lifecycleScope.launch {
            var wait = 100L
            while (isActive) {
                val now = withContext(Dispatchers.Default) { finder.more { isActive } } ?: break
                search?.all = now.all
                if (spec != null) {
                    found = now
                    renderFilters()
                    renderList(toTop = first)
                    first = false
                }
                search?.renderTags(tagList)
                if (now.done) break
                delay(wait)
                wait = (wait * 2).coerceAtMost(1000)
            }
        }
        if (spec == null) renderList(toTop = true)
    }

    /** What stands under the field: the way in use, the help or the tags in the place of the list. */
    private fun renderSearch() {
        val help = search?.render(tagList) == true
        helpBox.isVisible = help
        body.isVisible = !help
        renderFilters()
    }

    private fun renderFilters() {
        if (filtering != isFiltering()) {
            fit()
            return
        }
        val now = found
        val spec = search?.spec
        val visible = !veryLow && !tight && now != null && spec != null && now.error == null
        filters.isVisible = visible
        if (visible) filters.setModel(FileFilters.model(this, now!!, spec!!))
    }

    // ── The menus ───────────────────────────────────────────────────────────────────────────

    private fun closeMenu() {
        menuLayer?.let { panel.removeView(it) }
        menuLayer = null
    }

    /** Drawn inside the panel, not as a popup, so that it stays within it in every size. */
    private fun openMenu(menu: Menu) {
        closeMenu()
        val rows = column().apply {
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        }
        when (menu) {
            Menu.ORDER -> FileDialogFiles.Order.entries.forEach { of ->
                val label = when (of) {
                    FileDialogFiles.Order.NAME -> R.string.sk_files_sort_name
                    FileDialogFiles.Order.NEWEST -> R.string.sk_files_sort_date
                    FileDialogFiles.Order.SIZE -> R.string.sk_files_sort_size
                    FileDialogFiles.Order.KIND -> R.string.sk_files_sort_kind
                }
                rows.addView(menuRow(icon(of), role("files.tool"), getString(label), chosen = of == order) {
                    order = of
                    FileDialogFiles.keepOrder(this, of)
                    renderTools()
                    if (search != null) find()
                    renderList(toTop = true)
                })
            }
            Menu.LOOK -> FileDialogFiles.Look.entries.forEach { of ->
                val label = when (of) {
                    FileDialogFiles.Look.COLUMNS -> R.string.sk_files_look_columns
                    FileDialogFiles.Look.LIST -> R.string.sk_files_look_list
                    FileDialogFiles.Look.COMPACT -> R.string.sk_files_look_compact
                    FileDialogFiles.Look.TILES -> R.string.sk_files_look_tiles
                    FileDialogFiles.Look.LARGE -> R.string.sk_files_look_large
                }
                rows.addView(menuRow(icon(of), role("files.tool"), getString(label), chosen = of == look) {
                    look = of
                    FileDialogFiles.keepLook(this, form, of)
                    renderTools()
                    renderList(toTop = true)
                })
            }
            Menu.PLACES -> {
                val directory = role("files.directory")
                val current = volume()
                rows.addView(menuWord(getString(R.string.sk_files_storages)))
                volumes.forEach { v ->
                    rows.addView(menuRow(Icons.Icon.STORAGE, directory, v.label, chosen = v === current) { enter(v.root) })
                }
                if (lately.isNotEmpty()) rows.addView(menuWord(getString(R.string.sk_files_used_last)))
                lately.forEach { dir ->
                    val name = volumes.firstOrNull { it.root == dir }?.label ?: dir.name
                    rows.addView(menuRow(Icons.Icon.HISTORY, directory, name, below = dir.path) { enter(dir) })
                }
                rows.addView(menuRow(Icons.Icon.KEYBOARD, role("files.tool"), getString(R.string.sk_files_type_path)) { typePath() })
            }
        }
        for (i in 1 until rows.childCount) {
            (rows.getChildAt(i).layoutParams as LinearLayout.LayoutParams).topMargin = dp(8f)
        }
        val under = if (menu == Menu.PLACES) pathBox else tools
        val spot = IntArray(2)
        val origin = IntArray(2)
        under.getLocationInWindow(spot)
        panel.getLocationInWindow(origin)
        val inner = panel.width - 2 * dp(3f)
        val box = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            background = GradientDrawable().apply { setColor(role("menu.bg")); cornerRadius = 18 * density }
            foreground = frame(role("menu.frame"), 1.5f, 18f)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            isClickable = true
            addView(rows, FrameLayout.LayoutParams(FULL, WRAP))
        }
        val layer = FrameLayout(this).apply {
            // A tap beside the menu closes it.
            setOnClickListener { closeMenu() }
            isSoundEffectsEnabled = false
            addView(box, FrameLayout.LayoutParams(
                minOf(dp(if (menu == Menu.PLACES) 360f else 250f), inner - 2 * dp(14f)), WRAP,
                Gravity.TOP or if (menu == Menu.PLACES) Gravity.START else Gravity.END,
            ).apply {
                topMargin = spot[1] - origin[1] + under.height - dp(3f)
                marginStart = dp(14f)
                marginEnd = dp(14f)
                bottomMargin = dp(14f)
            })
        }
        panel.addView(layer, FrameLayout.LayoutParams(FULL, FULL))
        menuLayer = layer
    }

    private fun menuWord(word: String) = text(word, 13f, role("menu.note")).apply {
        layoutParams = LinearLayout.LayoutParams(FULL, WRAP)
        setPaddingRelative(dp(6f), dp(2f), 0, 0)
    }

    /** A pill as wide as the menu; the one in use has the thick frame, bold words and a tick. */
    private fun menuRow(
        icon: Icons.Icon, tint: Int, label: String, chosen: Boolean = false, below: String = "", onClick: () -> Unit,
    ) = row().apply {
        val ink = role("menu.row.text")
        layoutParams = LinearLayout.LayoutParams(FULL, WRAP)
        minimumHeight = dp(42f)
        setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
        background = Theme.pillBackground(context, role("menu.row.frame"), role("menu.bg"), chosen)
        isSelected = chosen
        setOnClickListener { closeMenu(); onClick() }
        addView(ImageView(context).apply {
            setImageDrawable(Icons.drawable(context, icon, tint, 22f))
        }, LinearLayout.LayoutParams(dp(22f), dp(22f)))
        addView(column().apply {
            addView(text(label, 16f, ink, bold = chosen).apply {
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.MIDDLE
            })
            if (below.isNotEmpty()) addView(text(below, 12f, role("menu.note")).apply {
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.START
            })
        }, place(width = 0, weight = 1f, left = 12f))
        if (chosen) addView(ImageView(context).apply {
            setImageDrawable(Icons.drawable(context, Icons.Icon.CHECK, ink, 20f))
        }, place(width = dp(20f), height = dp(20f), left = 8f))
    }

    // ── Questions ───────────────────────────────────────────────────────────────────────────

    /** One line to be typed; [take] says whether it could be used, else [failure] is shown. */
    private fun ask(title: String, value: String, hint: String, yes: String, failure: String, take: (String) -> Boolean) {
        val input = EditText(this).apply {
            setText(value)
            setSelection(value.length)
            this.hint = hint
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val wrong = ForkDialog.label(this, failure, 13f, color = Roles.warning(this)).apply { isVisible = false }
        val content = column().apply {
            setPadding(0, dp(10f), 0, 0)
            addView(input, LinearLayout.LayoutParams(FULL, WRAP))
            addView(wrong, place(top = 6f))
        }
        Theme.styleField(input)
        asking = ForkDialog.custom(
            this, title, content,
            listOf(
                getString(R.string.ui_s_cancel) to { d: Dialog -> d.dismiss() },
                yes to { d: Dialog -> if (take(input.text.toString())) d.dismiss() else wrong.isVisible = true },
            ),
        )
    }

    private fun newDirectory() = ask(
        getString(R.string.sk_files_new_directory), "", getString(R.string.sk_files_directory_name),
        getString(R.string.sk_files_make), getString(R.string.sk_files_make_failed),
    ) { typed ->
        val name = typed.trim()
        val made = File(at, name)
        val good = name.isNotEmpty() && '/' !in name && name != "." && name != ".." && made.mkdir()
        if (good) enter(made)
        good
    }

    private fun typePath() {
        closeMenu()
        ask(
            getString(R.string.sk_files_go_path), at.path, getString(R.string.sk_files_path),
            getString(R.string.sk_files_go), getString(R.string.sk_files_no_path),
        ) { typed ->
            val there = FileDialogFiles.typed(typed)
            val dir = there?.takeIf { it.isDirectory } ?: there?.takeIf { it.isFile }?.parentFile
            if (dir != null) enter(dir)
            dir != null
        }
    }
}
