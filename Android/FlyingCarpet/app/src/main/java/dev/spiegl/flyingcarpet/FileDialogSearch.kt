package dev.spiegl.flyingcarpet

import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Fork: the search of the file dialog as it is seen: the input, the pills under it, the help with
 * the tags, and "How to search". One of these lives from the tap on the tool until the search
 * ends; it begins with the name. What it finds, and how the text changes, is FileSearch.kt's.
 * After 白い熊 走査 (sk/SkFileSearchUi.kt).
 */
class FileDialogSearch(
    private val dialog: FileDialogActivity,
    private val box: LinearLayout,
    private val helpBox: FrameLayout,
) {
    /** The three ways to search; the sign of each stands in the place of an icon. */
    private enum class Way(val sign: String, val label: Int, val role: String) {
        NAME("Aa", R.string.sk_search_name, "search.name"),
        TAGS("--", R.string.sk_search_tags, "search.tags"),
        REGEX("^…$", R.string.sk_search_regex, "search.regex"),
    }

    private enum class Panel { HOW, TAGS }

    /** The search is to end. */
    var onEnd: () -> Unit = {}
    /** Something else is looked for. */
    var onChange: () -> Unit = {}
    /** Only what stands in the place of the list changed. */
    var onPanel: () -> Unit = {}

    /** The tags of every name that was looked at. */
    var all = SkCounted()

    private var regex = false
    private var panel: Panel? = null
    private var kind: SkFoundKind? = null
    private var tags = emptySet<String>()
    private var untagged = false
    private var veryLow = false

    private val input = EditText(dialog)
    private val pills = SkFlow(dialog, dialog.dp(6f))
    private val offerRow = dialog.row()
    private val offers = dialog.row()
    private val offerScroll = HorizontalScrollView(dialog)
    private var listed = emptyList<SkTag>()
    private var tagPanel: RecyclerView? = null
    private var helpOf: Pair<Panel, Way>? = null

    private val text: String
        get() = input.text.toString()

    // The tags are searched as soon as " -- " stands in the text, and no longer when it is taken out.
    private val way: Way
        get() = when {
            regex -> Way.REGEX
            SkSearchText.tagsFrom(text) >= 0 -> Way.TAGS
            else -> Way.NAME
        }

    /** What is looked for; null with an empty input, where the open directory stays in sight. */
    val spec: SkSearchSpec?
        get() = if (text.isBlank()) null
        else SkSearchSpec(if (regex) text else text.trim(), regex, kind, tags, untagged)

    init {
        box.removeAllViews()
        box.addView(fieldRow(), dialog.place(left = 14f, right = 14f))
        box.addView(pills, dialog.place(left = 14f, top = 8f, right = 14f))
        offerScroll.isHorizontalScrollBarEnabled = false
        offerScroll.addView(offers)
        offerRow.addView(offerScroll, dialog.place(width = 0, weight = 1f))
        box.addView(offerRow, dialog.place(left = 14f, top = 8f, right = 14f))
    }

    private fun fieldRow(): View = dialog.row().apply {
        background = dialog.frame(dialog.role("dialog.pill.frame"), 1.25f, 60f)
        setPaddingRelative(dialog.dp(12f), 0, 0, 0)
        addView(ImageView(context).apply {
            setImageDrawable(Icons.drawable(context, Icons.Icon.SEARCH, dialog.role("files.tool"), 20f))
        }, LinearLayout.LayoutParams(dialog.dp(20f), dialog.dp(20f)))
        input.apply {
            Theme.styleField(this)
            background = null
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, dialog.dp(10f), 0, dialog.dp(10f))
            hint = context.getString(R.string.sk_search_field)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            // No separate full-screen editor on a low screen: the results are what is looked at.
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnEditorActionListener { _, _, _ -> closeKeyboard(); true }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable) {
                    colour(s)
                    if (panel == Panel.TAGS && way != Way.TAGS) panel = null
                    onChange()
                }
            })
        }
        addView(input, dialog.place(width = 0, weight = 1f, left = 8f))
        addView(dialog.round(Icons.Icon.CLOSE, 40f, 20f, context.getString(R.string.sk_search_empty)) {
            if (text.isEmpty()) onEnd() else {
                regex = false
                panel = null
                clearFiltersOnly()
                write("")
            }
        })
    }

    /** The part of the text that asks for tags, bold and in their colour. */
    private fun colour(s: Editable) {
        s.getSpans(0, s.length, TagInk::class.java).forEach { s.removeSpan(it) }
        s.getSpans(0, s.length, TagBold::class.java).forEach { s.removeSpan(it) }
        val from = if (regex) -1 else SkSearchText.tagsFrom(s.toString())
        if (from < 0) return
        s.setSpan(TagInk(dialog.role("search.tags")), from, s.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
        s.setSpan(TagBold(), from, s.length, Spanned.SPAN_EXCLUSIVE_INCLUSIVE)
    }

    private class TagInk(color: Int) : ForegroundColorSpan(color)
    private class TagBold : StyleSpan(Typeface.BOLD)

    private fun write(words: String) {
        input.setText(words)
        input.setSelection(input.text.length)
    }

    private fun go(to: Way) {
        if (to != Way.TAGS && panel == Panel.TAGS) panel = null
        if (to == way) {
            onPanel()
            return
        }
        when (to) {
            Way.NAME -> { regex = false; write(SkSearchText.toName(text)) }
            Way.TAGS -> { regex = false; write(SkSearchText.toTags(text)) }
            Way.REGEX -> {
                // A sign with nothing behind it was only the way of the tags.
                val bare = SkSearchText.word(text)?.isEmpty() == true && text.trimEnd().endsWith("--")
                regex = true
                write(if (bare) SkSearchText.toName(text) else text)
            }
        }
    }

    private fun clearFiltersOnly() {
        kind = null
        tags = emptySet()
        untagged = false
    }

    fun clearFilters() {
        clearFiltersOnly()
        onChange()
    }

    fun kind(to: SkFoundKind?) {
        kind = to
        onChange()
    }

    /** Switches the filter of a tag; null is "Untagged". */
    fun toggle(tag: String?) {
        if (tag == null) untagged = !untagged
        else tags = if (tag in tags) tags - tag else tags + tag
        onChange()
    }

    /** Closes the help or the tags; false where neither was open. */
    fun closePanel(): Boolean {
        if (panel == null) return false
        panel = null
        onPanel()
        return true
    }

    fun fit(veryLow: Boolean) {
        this.veryLow = veryLow
        pills.isVisible = !veryLow
        offerRow.isVisible = !veryLow && way == Way.TAGS && panel != Panel.HOW
    }

    private fun keyboard() = dialog.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun closeKeyboard() {
        keyboard().hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    fun focus() {
        input.requestFocus()
        input.post { keyboard().showSoftInput(input, InputMethodManager.SHOW_IMPLICIT) }
    }

    fun end() {
        closeKeyboard()
        box.removeAllViews()
        helpBox.removeAllViews()
    }

    // ── Drawing ─────────────────────────────────────────────────────────────────────────────

    /** Draws the pills and what is open; true where the help or the tags take the place of the list. */
    fun render(list: List<SkTag>): Boolean {
        listed = list
        val frame = dialog.role("dialog.pill.frame")
        val ink = dialog.role("dialog.pill.text")
        pills.removeAllViews()
        for (w in Way.entries) {
            val on = w == way
            pills.addView(small(on, frame, { go(w) }) {
                word(w.sign, dialog.role(w.role), 15f, bold = true)
                word(dialog.getString(w.label), ink, 15f, bold = on, gap = 6f)
            })
        }
        val open = panel == Panel.HOW
        pills.addView(small(open, frame, { turn(Panel.HOW) }) {
            addView(ImageView(context).apply {
                setImageDrawable(Icons.drawable(context, Icons.Icon.BOOK, dialog.role("search.how"), 18f))
            }, LinearLayout.LayoutParams(dialog.dp(18f), dialog.dp(18f)))
            word(dialog.getString(R.string.sk_search_how), ink, 15f, bold = open, gap = 6f)
        })
        fit(veryLow)
        renderTags(list)

        val now = panel?.let { it to way }
        if (now != helpOf) {
            helpOf = now
            helpBox.removeAllViews()
            tagPanel = null
            if (now != null) helpBox.addView(panelView(now.first))
        }
        return now != null
    }

    private fun turn(to: Panel) {
        panel = if (panel == to) null else to
        if (panel != null) closeKeyboard()
        onPanel()
    }

    /** The tags that begin with the word being typed, and the panel of all where it is open. */
    fun renderTags(list: List<SkTag>) {
        listed = list
        if (way != Way.TAGS) return
        offers.removeAllViews()
        SkSearchText.offers(text, all, list).forEachIndexed { i, offer ->
            offers.addView(
                tagChip(offer, false) { write(SkSearchText.completed(text, offer.tag)) },
                dialog.place(width = ViewGroup.LayoutParams.WRAP_CONTENT, left = if (i == 0) 0f else 6f),
            )
        }
        while (offerRow.childCount > 1) offerRow.removeViewAt(1)
        val open = panel == Panel.TAGS
        val ink = dialog.role("dialog.pill.text")
        offerRow.addView(small(open, dialog.role("dialog.pill.frame"), { turn(Panel.TAGS) }) {
            word(dialog.getString(R.string.sk_search_all_tags), ink, 14f, bold = open)
            addView(ImageView(context).apply {
                setImageDrawable(Icons.drawable(context, Icons.Icon.MORE, ink, 14f))
                scaleType = ImageView.ScaleType.CENTER
            }, LinearLayout.LayoutParams(dialog.dp(18f), dialog.dp(18f)))
        }, dialog.place(width = ViewGroup.LayoutParams.WRAP_CONTENT, left = 8f))
        (tagPanel?.adapter as? TagAdapter)?.refresh()
    }

    /** A small pill of the search: outlined, thick while it is [on]. */
    private fun small(on: Boolean, frame: Int, onClick: () -> Unit, content: LinearLayout.() -> Unit) = dialog.row().apply {
        minimumHeight = dialog.dp(34f)
        setPadding(dialog.dp(11f), dialog.dp(5f), dialog.dp(11f), dialog.dp(5f))
        background = Theme.pillBackground(context, frame, dialog.role("files.bg"), on)
        isSelected = on
        setOnClickListener { onClick() }
        content()
    }

    private fun LinearLayout.word(words: String, color: Int, sp: Float, bold: Boolean = false, gap: Float = 0f) = addView(
        dialog.text(words, sp, color, bold).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
        dialog.place(width = ViewGroup.LayoutParams.WRAP_CONTENT, left = gap),
    )

    private fun tagChip(offer: SkSearchText.Offer, on: Boolean, onClick: () -> Unit): View {
        val blue = dialog.role("search.tags")
        return small(on, blue, onClick) {
            word(offer.tag, dialog.role("files.text"), 14f, bold = on)
            if (offer.also.isNotEmpty()) word(offer.also, dialog.role("files.info"), 13f, gap = 6f)
            word(offer.count.toString(), blue, 13f, gap = 6f)
        }
    }

    /** The frame of what stands in the place of the path and the list, with its title and the way out. */
    private fun panelView(of: Panel): View = dialog.column().apply {
        background = dialog.frame(dialog.role("dialog.pill.frame"), 1.25f, 16f)
        val line = dialog.dp(1.25f)
        setPadding(line, line, line, line)
        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val title = when {
            of == Panel.TAGS -> R.string.sk_search_choose
            way == Way.TAGS -> R.string.sk_search_how_tags
            way == Way.REGEX -> R.string.sk_search_how_regex
            else -> R.string.sk_search_how_name
        }
        addView(dialog.row().apply {
            setPaddingRelative(dialog.dp(16f), dialog.dp(6f), dialog.dp(6f), 0)
            addView(
                dialog.text(dialog.getString(title), 18f, dialog.role("files.title"), bold = true)
                    .apply { isAccessibilityHeading = true },
                dialog.place(width = 0, weight = 1f),
            )
            addView(dialog.round(Icons.Icon.CLOSE, 40f, 20f, dialog.getString(R.string.sk_search_panel_close)) { closePanel() })
        })
        addView(if (of == Panel.TAGS) allTags() else how(), dialog.place(height = 0, weight = 1f))
    }

    private fun panelWord(words: String) =
        dialog.text(words, 14f, dialog.role("files.info"), bold = true).apply { setPadding(0, dialog.dp(8f), 0, 0) }

    private fun allTags(): View = RecyclerView(dialog).apply {
        layoutManager = LinearLayoutManager(context)
        itemAnimator = null
        clipToPadding = false
        setPadding(dialog.dp(16f), 0, dialog.dp(16f), dialog.dp(12f))
        adapter = TagAdapter().also { it.refresh() }
        tagPanel = this
    }

    /** Headings and blocks of chips, so that thousands of tags are not drawn at once. */
    private inner class TagAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var items = emptyList<Any>()

        @Suppress("NotifyDataSetChanged")
        fun refresh() {
            val of = SkSearchText.panel(text, all, listed)
            val next = mutableListOf<Any>()
            fun part(name: String, offers: List<SkSearchText.Offer>) {
                if (offers.isEmpty()) return
                next.add(name)
                next.addAll(offers.chunked(60))
            }
            fun word(id: Int) = dialog.getString(id)
            part(word(R.string.sk_search_chosen), of.chosen)
            of.groups.forEach { (name, offers) -> part(name.ifEmpty { word(R.string.sk_search_group_tags) }, offers) }
            part(word(R.string.sk_search_group_codes), of.codes)
            part(word(R.string.sk_search_group_years), of.years)
            // Without a list every tag is only what was found.
            part(word(if (listed.isEmpty()) R.string.sk_search_group_tags else R.string.sk_search_unlisted), of.unlisted)
            items = next
            notifyDataSetChanged()
        }

        override fun getItemCount() = items.size + 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            object : RecyclerView.ViewHolder(FrameLayout(dialog).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val into = holder.itemView as FrameLayout
            into.removeAllViews()
            into.setPadding(0, if (position == 0) 0 else dialog.dp(6f), 0, 0)
            val item = items.getOrNull(position - 1)
            into.addView(
                when (item) {
                    null -> dialog.text(dialog.getString(R.string.sk_search_choose_note), 14f, dialog.role("files.info"))
                    is String -> panelWord(item)
                    else -> SkFlow(dialog, dialog.dp(6f)).apply {
                        for (offer in item as List<*>) if (offer is SkSearchText.Offer) addView(
                            tagChip(offer, SkSearchText.has(text, offer.tag, listed)) {
                                write(SkSearchText.toggled(text, offer.tag, listed))
                            },
                        )
                    }
                },
            )
        }
    }

    /** How the way in use is searched; a tap on an example puts it into the field. */
    private fun how(): View {
        val ink = dialog.role("files.text")
        val note = dialog.role("files.info")
        // Side by side, or on a narrow screen under each other.
        val narrow = helpBox.width.let { if (it > 0) it else box.width } < dialog.dp(480f)
        val into = dialog.column().apply { setPadding(dialog.dp(16f), 0, dialog.dp(16f), dialog.dp(12f)) }
        fun add(view: View) = into.addView(view, dialog.place(top = if (into.childCount == 0) 0f else 6f))
        fun line(id: Int, color: Int) = add(dialog.text(dialog.getString(id), 15f, color))
        fun explained(what: View, says: Int) {
            val words = dialog.text(dialog.getString(says), if (narrow) 14f else 15f, ink)
            val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
            if (narrow) add(dialog.column().apply {
                addView(what, LinearLayout.LayoutParams(wrap, wrap))
                addView(words, dialog.place(left = 12f, top = 2f))
            }) else add(dialog.row().apply {
                addView(FrameLayout(context).apply { addView(what, FrameLayout.LayoutParams(wrap, wrap)) }, dialog.place(width = 0, weight = 0.35f))
                addView(words, dialog.place(width = 0, weight = 0.65f))
            })
        }
        fun samples(of: List<Pair<String, Int>>, role: String) {
            add(panelWord(dialog.getString(R.string.sk_search_examples)))
            for ((sample, says) in of) explained(
                small(false, dialog.role(role), { panel = null; write(sample) }) { word(sample, dialog.role(role), 14f, bold = true) },
                says,
            )
        }
        when (way) {
            Way.NAME -> {
                line(R.string.sk_search_name_1, ink)
                line(R.string.sk_search_name_2, ink)
                line(R.string.sk_search_name_3, note)
            }
            Way.TAGS -> {
                line(R.string.sk_search_tags_1, ink)
                line(R.string.sk_search_tags_2, ink)
                samples(TAG_SAMPLES, "search.tags")
                line(R.string.sk_search_tags_3, note)
                line(R.string.sk_search_tags_4, note)
            }
            Way.REGEX -> {
                line(R.string.sk_search_regex_1, ink)
                add(panelWord(dialog.getString(R.string.sk_search_signs)))
                for ((sign, says) in REGEX_SIGNS) {
                    explained(dialog.text(sign, 15f, dialog.role("search.regex"), bold = true), says)
                }
                samples(REGEX_SAMPLES, "search.regex")
            }
        }
        return ScrollView(dialog).apply {
            isVerticalScrollBarEnabled = false
            addView(into)
        }
    }

    private companion object {
        val TAG_SAMPLES = listOf(
            "sumo -- 相撲" to R.string.sk_search_eg_both,
            "-- [227]" to R.string.sk_search_eg_code,
            "-- 2019" to R.string.sk_search_eg_year,
            "-- 相撲 歴史" to R.string.sk_search_eg_and,
            "-- 相撲|歴史" to R.string.sk_search_eg_or,
            "-- 相撲 -歴史" to R.string.sk_search_eg_not,
            "--" to R.string.sk_search_eg_all,
        )
        val REGEX_SIGNS = listOf(
            "." to R.string.sk_search_sign_any,
            ".*" to R.string.sk_search_sign_many,
            "^   $" to R.string.sk_search_sign_ends,
            "[abc]   [0-9]" to R.string.sk_search_sign_set,
            "\\d" to R.string.sk_search_sign_digit,
            "*   +   ?   {4}" to R.string.sk_search_sign_times,
            "a|b   ( )" to R.string.sk_search_sign_or,
            "\\.   \\[   \\(" to R.string.sk_search_sign_self,
        )
        val REGEX_SAMPLES = listOf(
            "\\.pdf$" to R.string.sk_search_eg_pdf,
            "^IMG_2026" to R.string.sk_search_eg_img,
            "\\.(jpg|png)$" to R.string.sk_search_eg_pictures,
            "\\[227\\]" to R.string.sk_search_eg_contains,
        )
    }
}
