package dev.spiegl.flyingcarpet

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.button.MaterialButton
import java.io.File

// The "白い熊 魔法絨毯 UI" customization page. Built in code: the Export / Import and Paired
// devices sections, one section per area of UiCatalog, one per family of colour roles (Roles.kt),
// and Maintenance. Each text surface carries a live preview that reflects its text, colour, font,
// style, and size as they are edited.
//
// The page is the black-yellow theme's UI page (白い熊, 2026-11-20):
//
//   - under the title, a wrapping index of small chips, one for every top-level section — a tap
//     unfolds the section and scrolls to it, a long press drags the chip and the sections follow;
//   - every section folds, › when folded and ⌄ when open, and every one starts folded; the rows
//     of a folded section are not built until it is first opened, which keeps the page quick;
//   - the order of the sections and what is unfolded are remembered (Settings: "page.*" keys)
//     and travel in the export; "Reset section order" is in Maintenance;
//   - every row carries an icon coloured by what the row does, every row that does something
//     when pressed is a pill as wide as its label, and rows are only as tall as their content.
//
// The look of the rows is the shiroikuma-kxkb settings page (白い熊, 2026-07-25): every heading
// carries a **text-width** underline, top-level sections are separated by a full-width 1 px line,
// and the indentation ladder is kxkb's — section 36 dp → element 54 dp → control 72 dp.
//
// No colour comes from the theme: every TextView, field, slider, switch and pill here is painted
// from a role, and the page's own roles are set in its "This settings page" section.
class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: Settings
    // The file dialog, at each place of this page that asks for a file or a directory.
    private lateinit var fontPicker: ActivityResultLauncher<FileAsk>
    private lateinit var backupDirPicker: ActivityResultLauncher<FileAsk>
    private lateinit var backupPicker: ActivityResultLauncher<FileAsk>
    private lateinit var tagListPicker: ActivityResultLauncher<FileAsk>
    private var previewBaseColor: Int = Roles.ACCENT

    // The Export/Import panel while it is open, so onResume can re-render it (it may have sent
    // 白い熊 to the All-Files-Access screen, and the grant prompt has to clear on the way back).
    private var exportPanel: ExportImportPanel? = null

    // The surface key whose font row launched the file picker, so the new font lands there.
    private var pendingFontKey: String? = null

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics,
    ).toInt()

    // kxkb's indentation ladder: section headings sit at 36 dp, element headings at 54 dp, and the
    // controls (and every settings row) at 72 dp — so the section → element → control hierarchy
    // reads at a glance without the page marching off the right edge.
    private val sectionIndent get() = dp(36)
    private val elementIndent get() = dp(54)
    private val indent get() = dp(72)

    private val sampleText = "Aa Gg 0123 — 白い熊 魔法絨毯"

    /** A catalogue or role text (written in English in its table) in the app's language. */
    private fun tr(english: String) = UiText.tr(this, english)

    // ── Sections, folding, index ─────────────────────────────────────────────────────────────

    /** One top-level section: a stable key (what the stored order and fold state name), and its rows. */
    //
    // Every section carries its icon and the section-icon colour of what it is (black-yellow
    // theme, “Section icons”), here beside its title, so that heading and chip cannot drift apart.
    private class PageSection(
        val key: String,
        val title: String,
        val icon: Icons.Icon,
        val tint: SectionTint,
        val build: (LinearLayout) -> Unit,
    )

    private lateinit var scroll: ScrollView
    private lateinit var indexHolder: LinearLayout
    private lateinit var sectionHolder: LinearLayout
    private val sectionWrappers = HashMap<String, View>()
    private val sectionBodies = HashMap<String, LinearLayout>()
    private val sectionChevrons = HashMap<String, TextView>()
    private val builtSections = HashSet<String>()

    // Stable keys for the catalogue's sections. A title is what 白い熊 reads and may be reworded;
    // the key is what the stored order names and must not move.
    private val catalogKeys = mapOf(
        "Main page" to "main",
        "Title bar" to "titleBar",
        "Step instructions" to "steps",
        "Peer OS buttons" to "peerOs",
        "Cancel button" to "cancel",
        "Transfer output" to "output",
        "Window" to "window",
        "About page" to "about",
        "This settings page" to "page",
    )

    private fun catalogKey(title: String) =
        catalogKeys[title] ?: title.lowercase().filter { it.isLetterOrDigit() }

    // The icon and section-icon colour of each catalogue section, by its stable key. In the
    // default order no two neighbouring sections share a colour (black-yellow theme, “No slabs”).
    private val catalogLooks = mapOf(
        "main" to (Icons.Icon.TOGGLE to SectionTint.CONTROLS),
        "titleBar" to (Icons.Icon.WINDOW to SectionTint.FRAME),
        "steps" to (Icons.Icon.LIST to SectionTint.WORDS),
        "peerOs" to (Icons.Icon.DEVICE to SectionTint.CONTROLS),
        // Cancelling throws a running transfer away; the button wears the delete red.
        "cancel" to (Icons.Icon.CLOSE to SectionTint.WARNING),
        "output" to (Icons.Icon.TEXT to SectionTint.WORDS),
        "window" to (Icons.Icon.FRAME to SectionTint.FRAME),
        "about" to (Icons.Icon.INFO to SectionTint.BASE),
        "page" to (Icons.Icon.SLIDERS to SectionTint.BASE),
    )

    private fun catalogSection(area: Section): PageSection {
        val key = catalogKey(area.title)
        val (icon, tint) = catalogLooks[key] ?: (Icons.Icon.SLIDERS to SectionTint.BASE)
        return PageSection(key, tr(area.title), icon, tint) { addCatalogSection(it, area) }
    }

    /** Every section in its built order. The stored order is laid over this (SectionIndex.ordered). */
    private fun sections(): List<PageSection> {
        val list = mutableListOf<PageSection>()
        // The app's language first, in every app (black-yellow theme, “App language”); then
        // backup, as on the Kōjiki UI page; then this device among its devices.
        list += PageSection(LANGUAGE_KEY, getString(R.string.ui_s_language), Icons.Icon.GLOBE, SectionTint.WORDS) {
            addLanguageSection(it)
        }
        list += PageSection("export", getString(R.string.ui_s_export), Icons.Icon.EXPORT, SectionTint.REACH) {
            addExportSection(it)
        }
        list += PageSection("paired", getString(R.string.ui_s_paired), Icons.Icon.LINK, SectionTint.BASE) {
            addPairedSection(it)
        }
        // One block per logical area of the main screen (UiCatalog.sections). The page's own
        // section comes after the role sections, so it is taken out here and added below.
        val (pageStyle, areas) = UiCatalog.sections.partition { it.pageStyle }
        for (area in areas) list += catalogSection(area)
        // What the catalogue never covered: one section per family of colour roles.
        // Sheets sit between Dialogs and Menus, so that the two orange sections are kept apart.
        list += PageSection("dialogs", tr(Roles.S_DIALOGS), Icons.Icon.DIALOG, SectionTint.REACH) {
            addRoleSection(
                it, Roles.S_DIALOGS,
                getString(R.string.ui_s_dialogs_note),
            )
        }
        list += PageSection("sheets", tr(Roles.S_SHEETS), Icons.Icon.SHEET, SectionTint.FRAME) {
            addRoleSection(
                it, Roles.S_SHEETS,
                getString(R.string.ui_s_sheets_note),
            )
        }
        list += PageSection("menus", tr(Roles.S_MENUS), Icons.Icon.MENU, SectionTint.REACH) {
            addRoleSection(
                it, Roles.S_MENUS,
                getString(R.string.ui_s_menus_note),
            )
        }
        list += PageSection("lanes", tr(Roles.S_LANES), Icons.Icon.LANES, SectionTint.FRAME) {
            addRoleSection(it, Roles.S_LANES, getString(R.string.ui_s_lanes_note))
        }
        list += PageSection("files", tr(Roles.S_FILES), Icons.Icon.DIRECTORY, SectionTint.WORDS) {
            addFilesSection(it)
        }
        list += PageSection("filters", tr(Roles.S_FILTERS), Icons.Icon.SLIDERS, SectionTint.CONTROLS) {
            addFiltersSection(it)
        }
        list += PageSection("icons", tr(Roles.S_ICONS), Icons.Icon.PALETTE, SectionTint.BASE) {
            addRoleSection(
                it, Roles.S_ICONS,
                getString(R.string.ui_s_icons_note),
            )
            addSectionIconGroup(it)
        }
        list += PageSection("warnings", tr(Roles.S_WARNINGS), Icons.Icon.WARNING, SectionTint.WARNING) {
            addRoleSection(it, Roles.S_WARNINGS, getString(R.string.ui_s_warnings_note))
        }
        for (area in pageStyle) list += catalogSection(area)
        list += PageSection("maintenance", getString(R.string.ui_s_maintenance), Icons.Icon.RESET, SectionTint.WARNING) {
            addMaintenanceSection(it)
        }
        return list
    }

    private fun orderedSections(): List<PageSection> {
        val built = sections()
        val byKey = built.associateBy { it.key }
        // A section added in an update goes first even in an order 白い熊 dragged: nothing has
        // moved it anywhere yet (black-yellow theme, “App language”, point 4).
        val stored = settings.sectionOrder().let { if (it.isNotEmpty() && LANGUAGE_KEY !in it) listOf(LANGUAGE_KEY) + it else it }
        return SectionIndex.ordered(stored, built.map { it.key }).mapNotNull { byKey[it] }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        // The page is yellow-on-black by default, so previews start from the page's label colour.
        previewBaseColor = Roles.color(this, "page.label.color")
        fontPicker = registerForActivityResult(FileDialogContract()) { uris ->
            val uri = uris.firstOrNull()
            if (uri != null) onFontPicked(uri) else pendingFontKey = null
        }
        backupDirPicker = registerForActivityResult(FileDialogContract()) { uris ->
            pathOf(uris)?.let { path ->
                Backup.setExportDir(this, path)
                refreshExportSummary()
                exportPanel?.refresh()
            }
        }
        backupPicker = registerForActivityResult(FileDialogContract()) { uris ->
            pathOf(uris)?.let { exportPanel?.runImport(File(it)) }
        }
        tagListPicker = registerForActivityResult(FileDialogContract()) { uris ->
            pathOf(uris)?.let { path ->
                SkTagStore.setPath(this, path)
                repaint()
            }
        }

        // What the theme paints before this runs is literal black; from here the roles decide.
        val ground = Roles.color(this, "page.bg")
        window.setBackgroundDrawable(ColorDrawable(ground))
        window.statusBarColor = Roles.color(this, "page.statusBar")
        window.navigationBarColor = Roles.color(this, "page.navBar")

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(32))
        }
        // Every text field, slider and switch added anywhere below is dressed from the page's
        // roles as it joins the tree, whichever builder made it.
        Theme.watch(content, Theme.Surface.PAGE)

        // ── Header ── (the page styles itself from the "page.*" keys; see applyKind / "This settings page")
        // The title, and beside it the one way out. The app has no settings screen of its own,
        // so there is no settings-link pill under the title — the chip index comes right after.
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@SettingsActivity).apply {
                text = getString(R.string.uiSettingsTitle)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                setTypeface(typeface, Typeface.BOLD)
                applyKind(this, "page.title")
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(pageButton(getString(R.string.ui_s_done), main = true, icon = Icons.Icon.CHECK) { finish() })
        })
        content.addView(TextView(this).apply {
            val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" }
            text = getString(R.string.ui_s_build, ver.toString())
            setPadding(0, dp(2), 0, 0)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            applyKind(this, "page.note")
        })

        // The chip index, right under the title; what the page asks of 白い熊 comes after it.
        indexHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        content.addView(indexHolder)
        content.addView(TextView(this).apply {
            text = getString(R.string.ui_s_index_hint)
            setPadding(0, dp(2), 0, dp(4))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            applyKind(this, "page.note")
        })
        sectionHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(sectionHolder)
        buildIndex()
        buildSections()

        scroll = ScrollView(this).apply {
            addView(content)
            setBackgroundColor(ground)
        }
        setContentView(scroll)
        // A repaint rebuilds the page; put 白い熊 back where the change was made.
        val y = restoreScrollY
        restoreScrollY = 0
        if (y > 0) scroll.post { scroll.scrollTo(0, y) }
    }

    /** Rebuilds the page so that a changed setting shows, keeping the place it was changed at. */
    private fun repaint() {
        restoreScrollY = scroll.scrollY
        recreate()
    }

    /** The chip index: one small outlined chip per section; a tap jumps, a long press drags. */
    private fun buildIndex() {
        indexHolder.removeAllViews()
        indexHolder.addView(
            SectionIndex.build(
                this,
                orderedSections().map {
                    SectionIndex.Item(it.key, it.title, it.icon, Roles.section(this, it.tint))
                },
                frame = Roles.color(this, "page.chip.frame"),
                ink = Roles.color(this, "page.chip.text"),
                onJump = { jumpToSection(it) },
                onReordered = {
                    settings.setSectionOrder(it)
                    buildSections()
                },
            ),
        )
    }

    private fun buildSections() {
        sectionHolder.removeAllViews()
        sectionWrappers.clear()
        sectionBodies.clear()
        sectionChevrons.clear()
        builtSections.clear()
        exportSummaryView = null
        orderedSections().forEach { addSection(it) }
    }

    /**
     * A folding section: the 1 px line that parts it from the one above — kept whether it is
     * folded or open — then the settled heading with a › (folded) or ⌄ (open) at the row's
     * right, and its rows in a box that folds away. Folded unless the stored state says
     * otherwise; the rows are not built until the section is first opened.
     */
    private fun addSection(section: PageSection) {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = fullWidth()
            setPadding(0, dp(10), 0, dp(2))
        }
        wrapper.addView(
            View(this).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
                setBackgroundColor(Roles.color(this@SettingsActivity, "page.divider"))
            },
        )
        val chevron = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Roles.color(this@SettingsActivity, "page.chevron"))
            setPadding(dp(12), 0, dp(8), 0)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = fullWidth()
            background = Theme.rowRipple(Roles.color(this@SettingsActivity, "page.section.color"))
            isClickable = true
            isFocusable = true
            setOnClickListener { toggleSection(section) }
            // The section's icon, in its section-icon colour, sits in the indent at the heading's
            // left, so the heading's words stay on the ladder and its underline stays text-wide.
            val iconPx = dp(SECTION_ICON_DP)
            addView(
                ImageView(this@SettingsActivity).apply {
                    setImageDrawable(
                        Icons.drawable(
                            this@SettingsActivity, section.icon,
                            Roles.section(this@SettingsActivity, section.tint), SECTION_ICON_DP.toFloat(),
                        ),
                    )
                    // Lined up with the words, above the underline beneath them.
                    setPadding(0, dp(8), 0, dp(5))
                },
                LinearLayout.LayoutParams(iconPx, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = sectionIndent - iconPx - dp(8)
                },
            )
            addView(
                underlinedHeading(
                    section.title, sizeSp = 20f, indentPx = dp(8), rulePx = dp(3),
                    kind = "page.section", ruleRole = "page.section.rule",
                ),
            )
            addView(View(this@SettingsActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(chevron)
        }
        wrapper.addView(header)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = fullWidth()
            setPadding(0, 0, 0, dp(6))
        }
        wrapper.addView(body)
        sectionHolder.addView(wrapper)
        sectionWrappers[section.key] = wrapper
        sectionBodies[section.key] = body
        sectionChevrons[section.key] = chevron
        showSection(section, section.key in settings.openSections())
    }

    private fun toggleSection(section: PageSection) {
        val open = section.key !in settings.openSections()
        settings.setSectionOpen(section.key, open)
        showSection(section, open)
    }

    private fun showSection(section: PageSection, open: Boolean) {
        val body = sectionBodies[section.key] ?: return
        if (open && builtSections.add(section.key)) section.build(body)
        body.visibility = if (open) View.VISIBLE else View.GONE
        sectionChevrons[section.key]?.text = if (open) "⌄" else "›"
    }

    /** A tap on an index chip: unfold the section and scroll to it. */
    private fun jumpToSection(key: String) {
        val section = sections().firstOrNull { it.key == key } ?: return
        val wrapper = sectionWrappers[key] ?: return
        settings.setSectionOpen(key, true)
        showSection(section, true)
        scroll.post { scroll.smoothScrollTo(0, sectionHolder.top + wrapper.top) }
    }

    // ── The catalogue's sections ─────────────────────────────────────────────────────────────

    private fun addCatalogSection(parent: LinearLayout, section: Section) {
        section.note?.let { parent.addView(sectionNote(tr(it))) }

        // The self-styling section's changes affect this very page, so offer a repaint button.
        if (section.pageStyle) {
            parent.addView(
                LinearLayout(this).apply {
                    setPadding(elementIndent, dp(3), 0, dp(3))
                    addView(pageButton(getString(R.string.ui_s_apply_page), icon = Icons.Icon.CHECK) { repaint() })
                },
            )
        }

        for (surface in section.surfaces) {
            parent.addView(elementHeader(tr(surface.title)))
            val box = sectionBox()
            val preview = makePreview()
            val update = { stylePreview(preview, surface) }
            for (field in surface.labels) addTextField(box, field, update)
            if (surface.hasTextColor) {
                addColorControl(box, "${surface.key}.color", surface.colorLabel, null, update)
            }
            addFontControls(box, surface.key, update)
            addNumberField(box, "${surface.key}.size", getString(R.string.ui_s_size_sp), update)
            // Folded-in colours / borders / radii for this element (fills, strokes, sliders).
            for (color in surface.extraColors) addColorControl(box, color.key, color.label, color.default, null)
            for (dim in surface.extraDims) addSliderField(box, dim.key, dim.label, dim.max, dim.default, null)
            box.addView(propertyLabel(getString(R.string.ui_s_preview), Icons.Icon.EYE))
            box.addView(preview)
            addResetButton(box, surfaceKeys(surface))
            update()
            parent.addView(box)
        }

        for (group in section.colorGroups) {
            parent.addView(elementHeader(tr(group.title)))
            val box = sectionBox()
            for (color in group.colors) addColorControl(box, color.key, color.label, color.default, null)
            for (dim in group.dims) addSliderField(box, dim.key, dim.label, dim.max, dim.default, null)
            addResetButton(box, group.colors.map { it.key } + group.dims.map { it.key })
            parent.addView(box)
        }

        // The roles of this area that the catalogue has no field for (the page's own chips,
        // rules, fields and sliders), in the section their items belong to.
        val roles = Roles.inSection(section.title)
        if (roles.isNotEmpty()) {
            parent.addView(elementHeader(getString(R.string.ui_s_other_parts)))
            val box = sectionBox()
            for (role in roles) addRoleRow(box, role)
            addResetButton(box, roles.map { it.key })
            parent.addView(box)
        }
    }

    // ── The role sections ────────────────────────────────────────────────────────────────────

    /** A section of colour roles: a swatch row with an icon for each, and one reset for them all. */
    private fun addRoleSection(parent: LinearLayout, sectionTitle: String, note: String) {
        parent.addView(sectionNote(note))
        val box = sectionBox()
        val roles = Roles.inSection(sectionTitle)
        for (role in roles) addRoleRow(box, role)
        addResetButton(box, roles.map { it.key }, getString(R.string.ui_s_reset_these))
        parent.addView(box)
    }

    /** The file dialog: the access it lives on, the tag list its search reads, its colours. */
    private fun addFilesSection(parent: LinearLayout) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val allowed = FileDialogFiles.allowed
            parent.addView(
                actionRow(
                    getString(R.string.sk_files_access),
                    rowSummary(
                        getString(if (allowed) R.string.sk_files_access_on else R.string.sk_files_access_off),
                        if (allowed) null else Roles.warning(this),
                    ),
                    icon = Icons.Icon.LOCK, role = IconRole.VIEW,
                ) { openAllFilesAccess(this) },
            )
        }
        val tagList = SkTagStore.path(this)
        parent.addView(
            actionRow(
                getString(R.string.files_tag_list),
                rowSummary(tagList.ifEmpty { getString(R.string.files_tag_list_none) }, null),
                icon = Icons.Icon.TAG, role = IconRole.VIEW,
            ) {
                tagListPicker.launch(
                    FileAsk(
                        FileForm.OPEN, getString(R.string.files_for_tags),
                        tagList.takeIf { it.isNotEmpty() }?.let { File(it).parent }, endings = setOf("org"),
                    ),
                )
            },
        )
        if (tagList.isNotEmpty()) parent.addView(
            actionRow(
                getString(R.string.files_tag_list_clear),
                rowSummary(getString(R.string.files_tag_list_clear_note), null),
                opens = false, icon = Icons.Icon.CLOSE, role = IconRole.VIEW,
            ) {
                SkTagStore.setPath(this, "")
                repaint()
            },
        )
        addRoleSection(parent, Roles.S_FILES, getString(R.string.files_section_note))
    }

    /** The filters over what the search found: their colours, and the measures 白い熊 may set. */
    private fun addFiltersSection(parent: LinearLayout) {
        addRoleSection(parent, Roles.S_FILTERS, getString(R.string.files_filters_note))
        val box = sectionBox()
        for (m in SkFilterMeasure.entries) {
            addSliderField(box, m.key, m.label, m.max, m.default.toFloat(), null, min = m.min)
        }
        addResetButton(box, SkFilterMeasure.entries.map { it.key }, getString(R.string.files_filters_reset))
        parent.addView(box)
    }

    /** The seven section-icon colours, as their own group inside the Icons section. */
    private fun addSectionIconGroup(parent: LinearLayout) {
        parent.addView(elementHeader(tr(Roles.S_SECTION_ICONS)))
        parent.addView(sectionNote(getString(R.string.ui_s_section_icons_note)))
        val box = sectionBox()
        val roles = Roles.inSection(Roles.S_SECTION_ICONS)
        for (role in roles) addRoleRow(box, role)
        addResetButton(box, roles.map { it.key })
        parent.addView(box)
    }

    private fun addRoleRow(parent: LinearLayout, role: Role) =
        addColorControl(parent, role.key, role.label, null, null, role.icon)

    // ── Maintenance ──────────────────────────────────────────────────────────────────────────

    private fun addMaintenanceSection(parent: LinearLayout) {
        parent.addView(sectionNote(getString(R.string.ui_s_maint_note)))
        parent.addView(
            actionRow(
                getString(R.string.ui_s_reset_order),
                rowSummary(getString(R.string.ui_s_reset_order_note), null),
                opens = false, icon = Icons.Icon.RESET, role = IconRole.VIEW,
            ) {
                settings.resetSectionOrder()
                buildIndex()
                buildSections()
            },
        )
        parent.addView(
            actionRow(
                getString(R.string.files_reset_filter_order),
                rowSummary(getString(R.string.files_reset_filter_order_note), null),
                opens = false, icon = Icons.Icon.RESET, role = IconRole.VIEW,
            ) {
                SkFilterPrefs.resetOrder(this)
                toast(getString(R.string.files_reset_filter_order_done))
            },
        )
        parent.addView(
            actionRow(
                getString(R.string.ui_s_reset_colours),
                rowSummary(getString(R.string.ui_s_reset_colours_note), null),
                opens = false, icon = Icons.Icon.PALETTE, destructive = true,
            ) { confirmResetColours() },
        )
        parent.addView(
            actionRow(
                getString(R.string.ui_s_reset_all),
                rowSummary(getString(R.string.ui_s_reset_all_note), null),
                opens = false, icon = Icons.Icon.DELETE, destructive = true,
            ) { confirmResetAll() },
        )
    }

    // ── Builders ──

    /** Middle level: one customizable element within a section. Indented one step, thinner rule. */
    private fun elementHeader(title: String) =
        underlinedHeading(
            title, sizeSp = 17f, indentPx = elementIndent, rulePx = dp(2),
            kind = "page.element", ruleRole = "page.element.rule",
        ).apply { setPadding(0, dp(12), 0, dp(2)) }

    /**
     * A heading whose underline is **text-wide, never full-width** (白い熊, 2026-07-25): the label and
     * the rule share a wrap_content column, so the rule stops where the words do.
     */
    private fun underlinedHeading(title: String, sizeSp: Float, indentPx: Int, rulePx: Int, kind: String, ruleRole: String) =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = indentPx }
            setPadding(0, dp(8), 0, 0)
            addView(
                TextView(this@SettingsActivity).apply {
                    text = title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
                    setTypeface(typeface, Typeface.BOLD)
                    applyKind(this, kind)
                },
            )
            addView(
                View(this@SettingsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rulePx)
                        .apply { topMargin = dp(2) }
                    setBackgroundColor(Roles.color(this@SettingsActivity, ruleRole))
                },
            )
        }

    // The one-line explanation shown under some section titles.
    // Dim gold, with no rule: it belongs to the section, not to any one row.
    private fun sectionNote(text: String) = TextView(this).apply {
        this.text = text
        setPadding(elementIndent, dp(4), dp(16), dp(2))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        applyKind(this, "page.note")
    }

    // Explanations: the theme's dim gold, which 白い熊 can change as "Notes, hints and
    // explanations" under "This settings page". The rule beside a described row has a role of
    // its own that follows it until set.
    private val dimGold: Int get() = Theme.dimGold(this)

    private fun dpPx(v: Float) = (v * resources.displayMetrics.density).toInt()

    // Every preference key a text surface owns, for its "Reset to default" button.
    private fun surfaceKeys(s: TextSurface): List<String> {
        val keys = s.labels.map { it.key }.toMutableList()
        if (s.hasTextColor) keys.add("${s.key}.color")
        keys.add("${s.key}.family"); keys.add("${s.key}.style"); keys.add("${s.key}.size")
        s.extraColors.forEach { keys.add(it.key) }
        s.extraDims.forEach { keys.add(it.key) }
        return keys
    }

    // A per-group reset: clears that group's keys and rebuilds the page. It throws settings
    // away, so the pill is red — frame, icon and label — and still unfilled.
    private fun addResetButton(parent: LinearLayout, keys: List<String>, label: String = getString(R.string.ui_s_reset_default)) {
        parent.addView(
            LinearLayout(this).apply {
                setPadding(0, dp(6), 0, dp(3))
                addView(
                    pageButton(label, icon = Icons.Icon.RESET, destructive = true) {
                        settings.remove(keys)
                        repaint()
                    }.apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f) },
                )
            },
        )
    }

    // The page's own buttons (Done / Reset / Apply): the theme's pills (Theme.pill), as wide as
    // their label, Done the main one. Colours, font, radius and — when set — the frame come from
    // "page.button.*"; a destructive one takes the delete red instead. Each carries its icon.
    private fun pageButton(
        label: String,
        main: Boolean = false,
        icon: Icons.Icon? = null,
        destructive: Boolean = false,
        onClick: () -> Unit,
    ) = MaterialButton(this).apply {
        text = label
        setOnClickListener { onClick() }
        stylePageButton(this, main, destructive)
        if (icon != null) {
            val tint = if (destructive) Roles.delete(this@SettingsActivity)
            else Roles.icon(this@SettingsActivity, IconRole.VIEW)
            this.icon = Icons.drawable(this@SettingsActivity, icon, tint, 16f)
            iconTint = null
            iconSize = dp(16)
            iconPadding = dp(6)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    private fun stylePageButton(b: MaterialButton, main: Boolean, destructive: Boolean) {
        val delete = Roles.delete(this)
        Theme.pill(
            b,
            accent = if (destructive) delete else settings.colorOrNull("page.button.stroke") ?: Roles.ACCENT,
            background = settings.colorOrNull("page.button.bg") ?: Roles.GROUND,
            main = main,
            width = settings.sizeOrNull("page.button.strokeWidth"),
        )
        b.setTextColor(
            Theme.enabledList(if (destructive) delete else settings.colorOrNull("page.button.color") ?: Roles.ACCENT),
        )
        b.minWidth = 0
        b.minimumWidth = 0
        b.minHeight = 0
        b.minimumHeight = 0
        b.insetTop = 0
        b.insetBottom = 0
        b.setPadding(dp(16), dp(6), dp(16), dp(6))
        val family = settings.family("page.button.family")
        val style = settings.style("page.button.style")
        if (family.isNotEmpty() || style >= 0) {
            val eff = if (style >= 0) style else (b.typeface?.style ?: Typeface.NORMAL)
            b.typeface = FontUtil.typeface(family, eff) ?: Typeface.create(b.typeface, eff)
        }
        settings.size("page.button.size").let { if (it > 0f) b.setTextSize(TypedValue.COMPLEX_UNIT_SP, it) }
        b.cornerRadius = dpPx(settings.sizeOrNull("page.button.cornerRadius") ?: Theme.PILL_RADIUS_DP)
    }

    // Applies the settings page's own "page.<kind>.*" styling (colour / font / style / size) to one of
    // its chrome TextViews, on top of the builder's default look. Lets this screen restyle itself.
    // The colour is always set — the theme supplies none — to the kind's own or its default.
    private fun applyKind(tv: TextView, kind: String) {
        tv.setTextColor(Roles.color(this, "$kind.color"))
        val family = settings.family("$kind.family")
        val style = settings.style("$kind.style")
        if (family.isNotEmpty() || style >= 0) {
            val eff = if (style >= 0) style else (tv.typeface?.style ?: Typeface.NORMAL)
            tv.typeface = FontUtil.typeface(family, eff) ?: Typeface.create(tv.typeface, eff)
        }
        settings.size("$kind.size").let { if (it > 0f) tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, it) }
    }

    // The indented container holding an element's controls (the ladder's bottom step, 72 dp).
    private fun sectionBox() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(indent, 0, 0, 0)
    }

    /** A control's label, with the row's icon before it. Minimal padding: 2 dp above and below. */
    private fun propertyLabel(
        text: String,
        icon: Icons.Icon,
        role: IconRole = IconRole.VIEW,
    ) = TextView(this).apply {
        this.text = text
        setPadding(0, dp(2), 0, dp(2))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        applyKind(this, "page.label")
        Icons.lead(this, icon, role, sizeDp = 16f)
    }

    private fun fullWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
    )

    private fun makePreview() = TextView(this).apply {
        setPadding(dp(12), dp(8), dp(12), dp(8))
        setBackgroundColor(Roles.color(this@SettingsActivity, "page.preview.bg"))
        layoutParams = fullWidth().apply { topMargin = dp(2) }
    }

    // Render the preview with the surface's current text + colour + font + style + size. Surfaces with
    // no editable labels (the "This settings page" text kinds) just preview the sample string.
    private fun stylePreview(preview: TextView, surface: TextSurface) {
        val key = surface.key
        val labelKey = surface.labels.firstOrNull()?.key
        preview.text = (labelKey?.let { settings.text(it) } ?: "").ifEmpty { sampleText }
        preview.setTextColor(settings.colorOrNull("$key.color") ?: previewBaseColor)
        val size = settings.size("$key.size")
        preview.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (size > 0f) size else 18f)
        val style = settings.style("$key.style").let { if (it >= 0) it else Typeface.NORMAL }
        preview.typeface = FontUtil.typeface(settings.family("$key.family"), style)
            ?: Typeface.create(Typeface.DEFAULT, style)
    }

    /** A text field of the page: no minimum height, 2 dp above its text, coloured from the page's field roles. */
    private fun field() = EditText(this).apply {
        layoutParams = fullWidth()
        hint = getString(R.string.ui_s_default)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        minHeight = 0
        minimumHeight = 0
        setPadding(paddingLeft, dp(2), paddingRight, dp(6))
        Theme.styleField(this, Theme.Surface.PAGE)
    }

    private fun addTextField(parent: LinearLayout, field: LabelField, onChanged: (() -> Unit)?) {
        parent.addView(propertyLabel(tr(field.label), Icons.Icon.EDIT, IconRole.MESSAGE))
        parent.addView(field().apply {
            setText(settings.text(field.key))
            inputType = InputType.TYPE_CLASS_TEXT
            addTextChangedListener(simpleWatcher {
                settings.setText(field.key, it)
                onChanged?.invoke()
            })
        })
    }

    private fun addNumberField(parent: LinearLayout, key: String, label: String, onChanged: (() -> Unit)?) {
        parent.addView(propertyLabel(label, Icons.Icon.SIZE))
        parent.addView(field().apply {
            val v = settings.size(key)
            if (v > 0f) setText(if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString())
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            addTextChangedListener(simpleWatcher {
                settings.setSize(key, it.toFloatOrNull() ?: 0f)
                onChanged?.invoke()
            })
        })
    }

    /**
     * A plain control row — the value on the right is the affordance: icon and label, then the
     * value, and the theme's picker when the row is tapped. Replaces the stock dropdowns, whose
     * popups could not be given the theme's colours.
     */
    private fun valueRow(
        label: String,
        icon: Icons.Icon,
        value: () -> String,
        typeface: (() -> Typeface?)? = null,
        onClick: (refresh: () -> Unit) -> Unit,
    ): View {
        val valueText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Roles.color(this@SettingsActivity, "page.value"))
            gravity = Gravity.END
        }
        val refresh = {
            valueText.text = value()
            valueText.typeface = typeface?.invoke() ?: Typeface.DEFAULT
        }
        refresh()
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = fullWidth()
            setPadding(0, dp(2), dp(4), dp(2))
            background = Theme.rowRipple(Roles.color(this@SettingsActivity, "page.label.color"))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick(refresh) }
            addView(
                propertyLabel(label, icon).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                },
            )
            addView(valueText)
        }
    }

    private fun addFontControls(parent: LinearLayout, key: String, onChanged: (() -> Unit)?) {
        // System families + any external fonts already added; each is shown in its own glyphs.
        parent.addView(
            valueRow(
                getString(R.string.ui_s_font), Icons.Icon.TEXT,
                value = {
                    val values = settings.familyValues()
                    tr(
                        settings.familyLabels().getOrNull(values.indexOf(settings.family("$key.family")))
                            ?: Settings.FONT_LABELS.first(),
                    )
                },
                typeface = { FontUtil.previewTypeface(settings.family("$key.family")) },
            ) { refresh -> pickFont(key) { refresh(); onChanged?.invoke() } },
        )
        parent.addView(
            valueRow(
                getString(R.string.ui_s_style), Icons.Icon.TEXT,
                value = {
                    tr(Settings.STYLE_LABELS[Settings.STYLE_VALUES.indexOf(settings.style("$key.style")).coerceAtLeast(0)])
                },
            ) { refresh ->
                ForkDialog.picker(
                    this, getString(R.string.ui_s_style), Settings.STYLE_LABELS.map { tr(it) },
                    selected = Settings.STYLE_VALUES.indexOf(settings.style("$key.style")).coerceAtLeast(0),
                    typefaces = Settings.STYLE_VALUES.map { Typeface.create(Typeface.DEFAULT, it.coerceAtLeast(0)) },
                ) { which ->
                    settings.setStyle("$key.style", Settings.STYLE_VALUES[which])
                    refresh()
                    onChanged?.invoke()
                }
            },
        )
    }

    /**
     * The font picker: the families as a list of choices, each drawn in its own face, and at
     * its foot the one action — adding a font file — which then becomes a choice everywhere.
     */
    private fun pickFont(key: String, onPicked: () -> Unit) {
        val values = settings.familyValues()
        val labels = settings.familyLabels().map { tr(it) } + getString(R.string.ui_s_add_font)
        ForkDialog.picker(
            this, getString(R.string.ui_s_font), labels,
            selected = values.indexOf(settings.family("$key.family")).coerceAtLeast(0),
            typefaces = values.map { FontUtil.previewTypeface(it) } + listOf<Typeface?>(null),
        ) { which ->
            if (which >= values.size) {
                pendingFontKey = key               // the new font should land on this surface
                fontPicker.launch(
                    FileAsk(FileForm.OPEN, getString(R.string.files_for_font), endings = setOf("ttf", "otf", "ttc")),
                )
            } else {
                settings.setFamily("$key.family", values[which])
                onPicked()
            }
        }
    }

    /** The icon a colour row gets when it has none of its own: what kind of thing is coloured. */
    private fun colorIcon(label: String): Icons.Icon = when {
        label.contains("border", ignoreCase = true) || label.contains("frame", ignoreCase = true) -> Icons.Icon.FRAME
        label.contains("text", ignoreCase = true) || label.contains("placeholder", ignoreCase = true) -> Icons.Icon.TEXT
        label == "On" || label == "Off" -> Icons.Icon.TOGGLE
        else -> Icons.Icon.PALETTE
    }

    /**
     * A colour as one plain row: icon and label, the value, and its swatch — the swatch is the
     * affordance. A tap opens the picker, whose “Default” puts this one colour back. [default] is
     * what the catalogue names for an unset field; a role knows its own.
     */
    private fun addColorControl(
        parent: LinearLayout,
        key: String,
        label: String,
        default: Int?,
        onChanged: (() -> Unit)?,
        icon: Icons.Icon = colorIcon(label),
    ) {
        fun fallback(): Int =
            if (Roles.find(key) != null || default == null) Roles.default(this, key) else default

        val swatchFrame = Roles.color(this, "page.swatch.frame")
        val swatch = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(24)).apply { marginStart = dp(10) }
        }
        val valueText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Roles.color(this@SettingsActivity, "page.value"))
            typeface = Typeface.MONOSPACE
        }

        fun refresh() {
            val c = settings.colorOrNull(key)
            val shown = c ?: fallback()
            // An outline round the swatch, so a ground-coloured one can still be seen.
            swatch.background = GradientDrawable().apply {
                setColor(shown)
                setStroke(dp(1).coerceAtLeast(1), swatchFrame)
                cornerRadius = dp(4).toFloat()
            }
            valueText.text = if (c == null) getString(R.string.ui_s_default) else String.format("#%08X", c)
        }
        refresh()

        parent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = fullWidth()
            setPadding(0, dp(2), dp(4), dp(2))
            background = Theme.rowRipple(Roles.color(this@SettingsActivity, "page.label.color"))
            isClickable = true
            isFocusable = true
            addView(
                propertyLabel(tr(label), icon).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                },
            )
            addView(valueText)
            addView(swatch)
            setOnClickListener {
                showColorPicker(this@SettingsActivity, settings.colorOrNull(key) ?: fallback()) { result ->
                    settings.setColor(key, result); refresh(); onChanged?.invoke()
                }
            }
        })
    }

    // A 0..max dp slider for border widths and corner radii. The track starts at 0, but the initial
    // position reflects the field's default (e.g. 1 dp border, 10 dp radius) until 白い熊 drags it.
    // Stored via setDim, so dragging to 0 stores an explicit 0 (no border) rather than reverting.
    private fun addSliderField(parent: LinearLayout, key: String, label: String, max: Int, default: Float, onChanged: (() -> Unit)?, min: Int = 0) {
        val current = (settings.sizeOrNull(key) ?: default).toInt().coerceIn(min, max)
        val valueLabel = propertyLabel(getString(R.string.ui_s_dp_value, tr(label), current), Icons.Icon.SLIDERS)
        parent.addView(valueLabel)
        parent.addView(SeekBar(this).apply {
            layoutParams = fullWidth()
            // Only as tall as its thumb: no minimum height, 2 dp above and below.
            minimumHeight = 0
            setPadding(dp(10), dp(2), dp(14), dp(2))
            Theme.styleSeekBar(this, Theme.Surface.PAGE)
            this.min = min
            this.max = max
            progress = current
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    settings.setDim(key, value.toFloat())
                    valueLabel.text = getString(R.string.ui_s_dp_value, tr(label), value)
                    onChanged?.invoke()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        })
    }

    private fun simpleWatcher(onText: (String) -> Unit) = object : TextWatcher {
        override fun afterTextChanged(e: Editable?) = onText(e?.toString() ?: "")
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    }

    /** The path of what was chosen; null when nothing was, or when it has none (Android's picker). */
    private fun pathOf(uris: List<Uri>): String? {
        val uri = uris.firstOrNull() ?: return null
        return FileDialogFiles.pathAt(uri).also { if (it == null) toast(getString(R.string.files_no_real_path)) }
    }

    // ── Custom font picking ──

    private fun onFontPicked(uri: Uri) {
        try {
            val dir = File(filesDir, "fonts").apply { mkdirs() }
            val dest = File(dir, sanitizeName(queryDisplayName(uri)))
            contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { input.copyTo(it) }
            } ?: run { toast(getString(R.string.ui_s_font_unopened)); return }
            Typeface.createFromFile(dest) // validate it really is a font
            settings.addFontFile(dest.absolutePath)
            // Select the just-added font on the surface whose font row launched the picker.
            pendingFontKey?.let { settings.setFamily("$it.family", "file:${dest.absolutePath}") }
            pendingFontKey = null
            repaint()
        } catch (e: Exception) {
            pendingFontKey = null
            toast(getString(R.string.ui_s_font_unusable))
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0)?.let { name -> return name }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "font.ttf"
    }

    private fun sanitizeName(name: String): String {
        val cleaned = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").trim()
        return cleaned.ifEmpty { "font.ttf" }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ── App language ─────────────────────────────────────────────────────────────────────────

    /**
     * UI → App language: one main pill, “Language: ‹current›”, that opens the language dialog
     * (LanguagePicker). Choosing applies at once; AppCompat recreates the open activities.
     */
    private fun addLanguageSection(parent: LinearLayout) {
        parent.addView(sectionNote(getString(R.string.ui_s_language_note)))
        val tag = AppLanguage.tag(this)
        val current = if (tag.isEmpty()) getString(R.string.ui_s_language_system) else AppLanguage.displayName(tag)
        parent.addView(
            actionRow(
                getString(R.string.ui_s_language_row, current),
                rowSummary("", null).apply { visibility = View.GONE },
                main = true, icon = Icons.Icon.GLOBE, role = IconRole.MESSAGE,
            ) {
                LanguagePicker.show(this) { picked ->
                    if (picked != AppLanguage.tag(this)) {
                        restoreScrollY = scroll.scrollY
                        AppLanguage.set(this, picked)
                    }
                }
            },
        )
    }

    // ── Export / Import section ──────────────────────────────────────────────────────────────

    // The directory line under "Export / Import", kept so it can be refreshed in place after the
    // panel closes or after a trip to the All-Files-Access screen. Null while the section is folded.
    private var exportSummaryView: TextView? = null

    override fun onResume() {
        super.onResume()
        refreshExportSummary()
        exportPanel?.refresh()
    }

    private fun refreshExportSummary() {
        val view = exportSummaryView ?: return
        val (summary, warn) = ExportImportStatus.summary(this)
        view.text = summary
        view.setTextColor(ExportImportStatus.color(this, warn))
    }

    /**
     * The Export/Import section's rows. The automation controls sit **inside** this section,
     * directly below the panel entry — the sister-app convention: this is a backup feature, so
     * 白い熊 finds it where backup lives, and every app looks the same.
     *
     * Four rows in contract order: the panel, the master switch (default ON),
     * 「Use authorization token?」 (default OFF), and the token itself — which is shown only while
     * the switch above it is on.
     */
    private fun addExportSection(parent: LinearLayout) {
        parent.addView(sectionNote(getString(R.string.ui_s_export_note)))
        val (summary, warn) = ExportImportStatus.summary(this)
        val summaryView = rowSummary(summary, ExportImportStatus.color(this, warn))
        exportSummaryView = summaryView
        parent.addView(
            actionRow(
                getString(R.string.ui_s_export), summaryView, main = true,
                icon = Icons.Icon.EXPORT, role = IconRole.SHARE,
            ) {
                val panel = ExportImportPanel(this, backupDirPicker::launch, backupPicker::launch) { finish() }
                exportPanel = panel
                panel.show(onDismiss = { exportPanel = null; refreshExportSummary() })
            },
        )

        // Master switch — default ON since v2 of the contract. It stays a switch rather than being
        // removed because it is the only way to close this app off, and a feature that can be
        // turned on but never off is one 白い熊 cannot retreat from.
        val switch = SwitchCompat(this).apply {
            Theme.styleSwitch(this)
            isChecked = AutomationAuth.enabled(this@SettingsActivity)
            setOnCheckedChangeListener { _, checked -> AutomationAuth.setEnabled(this@SettingsActivity, checked) }
        }
        parent.addView(
            settingRow(
                getString(R.string.ui_s_automation),
                rowSummary(getString(R.string.ui_s_automation_note), null),
                widget = switch, icon = Icons.Icon.LINK, role = IconRole.SHARE,
            ) { switch.toggle() },
        )

        // Token row — tap copies the WHOLE token, "Regenerate" replaces it. Built before the switch
        // that governs it so the switch's listener has a row to show and hide.
        val tokenSummary = rowSummary(AutomationAuth.abbreviate(AutomationAuth.token(this)), null)
        val regenerate = ForkDialog.pill(this, getString(R.string.ui_s_regenerate)) {
            tokenSummary.text = AutomationAuth.abbreviate(AutomationAuth.regenerateToken(this@SettingsActivity))
            toast(getString(R.string.ui_s_token_new))
        }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        val tokenRow = settingRow(
            getString(R.string.ui_s_token), tokenSummary, widget = regenerate,
            icon = Icons.Icon.KEY, role = IconRole.SHARE,
        ) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(
                ClipData.newPlainText("mahojutan automation token", AutomationAuth.token(this)),
            )
            toast(getString(R.string.ui_s_token_copied))
        }

        // 「Use authorization token?」 — default OFF (v2). A pasted secret cannot survive a wipe, and
        // the case this contract now serves is 応用管理 restoring apps onto a clean phone where
        // nothing has been configured and nobody has pasted anything.
        val requireToken = SwitchCompat(this).apply {
            Theme.styleSwitch(this)
            isChecked = AutomationAuth.requireToken(this@SettingsActivity)
            setOnCheckedChangeListener { _, checked ->
                AutomationAuth.setRequireToken(this@SettingsActivity, checked)
                // Hidden when the token is not being asked for: a 48-character secret sitting under
                // an off switch invites 白い熊 to paste it somewhere it will do nothing.
                tokenRow.visibility = if (checked) View.VISIBLE else View.GONE
            }
        }
        parent.addView(
            settingRow(
                getString(R.string.ui_s_use_token),
                rowSummary(getString(R.string.ui_s_use_token_note), null),
                widget = requireToken, icon = Icons.Icon.LOCK, role = IconRole.BLOCK,
            ) { requireToken.toggle() },
        )

        tokenRow.visibility = if (AutomationAuth.requireToken(this)) View.VISIBLE else View.GONE
        parent.addView(tokenRow)
    }

    // ── Paired devices ─────────────────────────────────────────────────────────────────────

    private val pairing by lazy { Pairing(applicationContext) }

    private fun addPairedSection(container: LinearLayout) {
        container.addView(
            sectionNote(getString(R.string.ui_s_paired_note)),
        )
        container.addView(
            settingRow(
                getString(R.string.ui_s_device_name),
                rowSummary(pairing.name, null),
                icon = Icons.Icon.DEVICE, role = IconRole.CONTACT,
                onClick = { renameDevice() },
            )
        )

        val warning = Roles.warning(this)
        val reachable = SwitchCompat(this).apply {
            Theme.styleSwitch(this)
            // The setting alone, as on the main page: the service follows it (MainActivity
            // restarts a killed one on resume), so "on but not running" is a moment, not a
            // state worth a different switch position.
            isChecked = pairing.stayReachable
            setOnCheckedChangeListener { _, checked ->
                if (checked) requestReachable() else stopReachable()
            }
        }
        container.addView(
            settingRow(
                getString(R.string.ui_s_reachable),
                // Red, like every other "this is not configured the way you think" line on
                // this page. The cost belongs on the switch, not in a document.
                rowSummary(
                    if (pairing.stayReachable) getString(R.string.ui_s_reachable_on) else getString(R.string.ui_s_reachable_off),
                    if (pairing.stayReachable) warning else null,
                ),
                widget = reachable, icon = Icons.Icon.WIFI, role = IconRole.CONNECT,
            )
        )

        val wake = SwitchCompat(this).apply {
            Theme.styleSwitch(this)
            isChecked = pairing.bleWake
            isEnabled = pairing.stayReachable
            setOnCheckedChangeListener { _, checked ->
                pairing.bleWake = checked
                // Taking effect means restarting the service, which is where the scan is
                // registered — a switch that only works after a reboot is not a switch.
                if (pairing.stayReachable) {
                    PresenceService.stop(this@SettingsActivity)
                    PresenceService.start(this@SettingsActivity)
                }
                repaint()
            }
        }
        container.addView(
            settingRow(
                getString(R.string.ui_s_wake),
                rowSummary(
                    when {
                        !pairing.stayReachable -> getString(R.string.ui_s_wake_needs)
                        pairing.bleWake -> getString(R.string.ui_s_wake_on)
                        else -> getString(R.string.ui_s_wake_off)
                    },
                    if (pairing.stayReachable && pairing.bleWake) warning else null,
                ),
                widget = wake, icon = Icons.Icon.BLUETOOTH, role = IconRole.CONNECT,
            )
        )

        container.addView(
            actionRow(
                getString(R.string.ui_s_battery),
                rowSummary(getString(R.string.ui_s_battery_note), null),
                icon = Icons.Icon.BATTERY, role = IconRole.VIEW,
            ) { openBatterySettings() }
        )

        val peers = pairing.peers()
        container.addView(
            actionRow(
                getString(R.string.ui_s_devices),
                rowSummary(
                    when {
                        !pairing.isPaired -> getString(R.string.ui_s_not_paired)
                        peers.isEmpty() -> getString(R.string.ui_s_no_devices)
                        else -> peers.joinToString(", ") { it.displayName }
                    },
                    if (pairing.isPaired) null else warning,
                ),
                main = true, icon = Icons.Icon.DEVICE, role = IconRole.CONTACT,
            ) {
                // The list, the pairing codes and the per-device rules all live on one
                // sheet, reached from the main screen too: two places that both half-do
                // it would be worse than one that does all of it.
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .setAction(MainActivity.ACTION_OPEN_DEVICES)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
                finish()
            }
        )
    }

    private fun renameDevice() {
        // Coloured from the dialog's text-field roles when the dialog is built (Theme.watch).
        val field = EditText(this).apply {
            setText(pairing.name)
            setSingleLine()
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(
                ForkDialog.note(this@SettingsActivity, getString(R.string.ui_s_name_note))
                    .apply { setPadding(0, dp(8), 0, dp(4)) },
            )
            addView(field)
        }
        ForkDialog.custom(
            this,
            getString(R.string.ui_s_device_name),
            body,
            listOf(
                getString(R.string.ui_s_cancel) to { d: android.app.Dialog -> d.dismiss() },
                getString(R.string.ui_s_set) to { d: android.app.Dialog ->
                    d.dismiss()
                    pairing.name = field.text.toString()
                    repaint()
                },
            ),
        )
    }

    /**
     * Turning the switch on needs the notification permission first: a foreground service
     * whose notification cannot be shown is a service Android will not let run.
     */
    private fun requestReachable() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 77)
            return
        }
        if (!pairing.isPaired) {
            ForkDialog.alert(
                this,
                getString(R.string.ui_s_nothing_reachable),
                getString(R.string.ui_s_nothing_reachable_body),
            )
            return
        }
        pairing.stayReachable = true
        PresenceService.start(this)
        repaint()
    }

    private fun stopReachable() {
        pairing.stayReachable = false
        PresenceService.stop(this)
        repaint()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 77) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            requestReachable()
        } else {
            // Said plainly rather than leaving a switch that silently refuses to stay on.
            ForkDialog.alert(
                this,
                getString(R.string.ui_s_notif_required),
                getString(R.string.ui_s_notif_required_body),
            )
            repaint()
        }
    }

    private fun openBatterySettings() {
        // The generic screen, not REQUEST_IGNORE_BATTERY_OPTIMIZATIONS: that one is a
        // policy-restricted intent, and EMUI's protected-app list is a separate thing again
        // that no intent reaches at all — which is why the summary above names it in words.
        val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.fromParts("package", packageName, null))
        try {
            startActivity(intent)
        } catch (e: Exception) {
            ForkDialog.alert(
                this,
                getString(R.string.ui_s_settings_unopened),
                getString(R.string.ui_s_settings_unopened_body, e.message.toString()),
            )
        }
    }

    /**
     * kxkb's settings-row shape, as the theme's explained row: a bold label with the row's icon
     * before it, its dim-gold explanation beneath, the 2 dp rule down the left edge, and an
     * optional control at the right. Minimal padding: the row is as tall as its content.
     */
    private fun settingRow(
        title: String,
        summaryView: TextView,
        widget: View? = null,
        icon: Icons.Icon,
        role: IconRole = IconRole.VIEW,
        onClick: (() -> Unit)? = null,
    ): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        // Minimal padding: the row is as tall as its content, never a 48 dp list item.
        setPadding(indent, dp(2), dp(16), dp(2))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        // The thin dim-gold rule down the item's left edge, ~10 dp before its text.
        addView(
            View(this@SettingsActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(2), ViewGroup.LayoutParams.MATCH_PARENT)
                    .apply { marginEnd = dp(10) }
                setBackgroundColor(Roles.color(this@SettingsActivity, "page.rule"))
            },
        )
        onClick?.let {
            isClickable = true
            isFocusable = true
            background = Theme.rowRipple(Roles.color(this@SettingsActivity, "page.label.color"))
            setOnClickListener { _ -> it() }
        }
        addView(
            LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(8) }
                addView(
                    TextView(this@SettingsActivity).apply {
                        text = title
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        setTypeface(typeface, Typeface.BOLD)
                        applyKind(this, "page.label")
                        Icons.lead(this, icon, role)
                    },
                )
                addView(summaryView)
            },
        )
        widget?.let { addView(it) }
    }

    /**
     * A row that does something when pressed, drawn so that it says so (the black-yellow theme's
     * settings-page rule): an outlined pill as wide as its label, never filled and never stretched
     * across the line, with its icon inside and the explanation beneath it aligned with the
     * label. A 3 dp frame and bold for the main action of its section, 1.25 dp otherwise; › when
     * it opens something; the delete red on frame, icon and label when it is [destructive]. The
     * pill alone is the touch target — the explanation is not. Rows with their own control
     * (a switch, a value) stay [settingRow]s.
     */
    private fun actionRow(
        title: String,
        summaryView: TextView,
        main: Boolean = false,
        opens: Boolean = true,
        icon: Icons.Icon,
        role: IconRole = IconRole.VIEW,
        destructive: Boolean = false,
        onClick: () -> Unit,
    ): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(indent, dp(3), dp(16), dp(3))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        // The same thin rule as an explained row, spanning the pill and its explanation.
        addView(
            View(this@SettingsActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(2), ViewGroup.LayoutParams.MATCH_PARENT)
                    .apply { marginEnd = dp(10) }
                setBackgroundColor(Roles.color(this@SettingsActivity, "page.rule"))
            },
        )
        val column = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        addView(column)
        val delete = Roles.delete(this@SettingsActivity)
        val frame = if (destructive) delete else Roles.color(this@SettingsActivity, "page.pill.frame")
        val ink = if (destructive) delete else Roles.color(this@SettingsActivity, "page.pill.text")
        val stroke = dpPx(if (main) Theme.PILL_MAIN_DP else Theme.PILL_REGULAR_DP)
        val padH = dp(14)
        val pill = TextView(this@SettingsActivity).apply {
            text = if (opens) "$title  ›" else title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            applyKind(this, "page.label")
            setTextColor(ink)
            if (main) setTypeface(typeface, Typeface.BOLD)
            Icons.lead(this, icon, role, color = if (destructive) delete else null)
            setPadding(padH, dp(9), padH, dp(9))
            background = Theme.pillBackground(this@SettingsActivity, frame, Color.TRANSPARENT, main)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        column.addView(pill)
        // Under the label — past the pill's edge and its icon — not under the pill's edge.
        summaryView.setPadding(stroke + padH + dp(18 + 8), dp(3), 0, 0)
        column.addView(summaryView)
    }

    // Dim gold, never grey; a colour that means something (red: "fix this") overrides it.
    private fun rowSummary(text: String, color: Int?) = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        applyKind(this, "page.note")
        color?.let { setTextColor(it) }
    }

    private fun confirmResetColours() {
        ForkDialog.info(
            this,
            getString(R.string.ui_s_reset_colours_q),
            getString(R.string.ui_s_reset_colours_note),
            listOf(
                getString(R.string.ui_s_cancel) to { d: android.app.Dialog -> d.dismiss() },
                getString(R.string.ui_s_reset) to { d: android.app.Dialog ->
                    d.dismiss()
                    Roles.resetAll(this)
                    repaint()
                },
            ),
            cancelable = true,
            destructive = true,
        )
    }

    private fun confirmResetAll() {
        ForkDialog.info(
            this,
            getString(R.string.ui_s_reset_all_q),
            getString(R.string.ui_s_reset_all_body),
            listOf(
                getString(R.string.ui_s_cancel) to { d: android.app.Dialog -> d.dismiss() },
                getString(R.string.ui_s_reset) to { d: android.app.Dialog ->
                    d.dismiss()
                    settings.clearAll()
                    repaint()
                },
            ),
            cancelable = true,
            destructive = true,
        )
    }

    companion object {
        /** The App language section's key in the stored order. */
        private const val LANGUAGE_KEY = "language"
        /** A section heading's icon: 1.25 × its 20 sp words (black-yellow theme, “Row icons”). */
        private const val SECTION_ICON_DP = 25

        // Where the page was scrolled to when it last rebuilt itself; consumed by the next onCreate.
        private var restoreScrollY = 0
    }
}
