package dev.spiegl.flyingcarpet

import android.content.Context

/**
 * Fork: the filters over what the file dialog's search found, for the filter head
 * ([SkFilterHead]): the kinds of file as the exclusive states, then a line each for codes, years
 * and tags. After 白い熊 書類管理 (skui/SkSearchFilters.kt).
 *
 * The chips of codes, years and tags are what was found, the most used first: their order is not
 * 白い熊's to set, but each can be carried up into the row and stays pinned there. A chip that is
 * on or pinned is always there, also when nothing carries it now — else it could not be switched
 * off.
 */
object FileFilters {
    /** The key of this screen in [SkFilterPrefs]. Stored: never rename. */
    const val SCREEN = "search"

    private const val TAG = "tag:"
    private const val UNTAGGED = "untagged"

    // Chips of one line: the most used; the rest is reached by typing.
    private const val CHIPS_MOST = 80

    /** The tag a chip stands for; null for "Untagged". */
    fun tagOf(chip: SkFilterModel.Chip): String? = if (chip.id == UNTAGGED) null else chip.id.removePrefix(TAG)

    fun model(context: Context, found: SkFound, spec: SkSearchSpec): SkFilterModel {
        val model = SkFilterModel()
        val pins = SkFilterPrefs.pins(SCREEN)
        fun pinned(group: String): List<String> {
            val prefix = group + SkFilterPrefs.PIN_SEPARATOR
            return pins.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
        }

        model.found = found.count
        model.total = found.total
        model.isCounting = !found.done

        // The kinds: every entry is of exactly one.
        model.stateLabel = context.getString(R.string.sk_search_group_kind)
        model.stateIcon = Icons.Icon.LAYERS
        model.allColor = Roles.color(context, "found.kinds")
        model.chosenState = spec.kind?.name
        val pinnedKinds = pinned(SkFilterHead.GROUP_STATE)
        for (kind in SkFoundKind.entries) {
            val count = found.kinds[kind] ?: 0
            if (count > 0 || kind == spec.kind || kind.name in pinnedKinds) {
                val (label, icon, role) = look(kind)
                model.states += SkFilterModel.State(
                    kind.name, context.getString(label), icon, Roles.color(context, role), count,
                )
            }
        }

        fun group(
            id: String, label: Int, icon: Icons.Icon, role: String,
            counted: List<Pair<String, Int>>, untagged: Boolean = false, mine: (String) -> Boolean,
        ) {
            val ink = Roles.color(context, role)
            val group = SkFilterModel.Group(id, context.getString(label), icon, ink)
            val pinnedHere = pinned(id)
            if (untagged && (found.tags.untagged > 0 || spec.untagged || UNTAGGED in pinnedHere)) {
                group.chips += SkFilterModel.Chip(
                    UNTAGGED, context.getString(R.string.sk_search_untagged), icon, ink,
                ).apply {
                    count = found.tags.untagged
                    on = spec.untagged
                    movable = false
                    help = context.getString(R.string.sk_filter_untagged_help)
                }
            }
            val counts = counted.toMap()
            val tags = LinkedHashSet<String>()
            counted.take(CHIPS_MOST).forEach { tags += it.first }
            tags += spec.tags.filter(mine)
            tags += pinnedHere.filter { it.startsWith(TAG) }.map { it.removePrefix(TAG) }
            for (tag in tags) {
                group.chips += SkFilterModel.Chip(TAG + tag, tag, icon, ink).apply {
                    count = counts[tag] ?: 0
                    on = tag in spec.tags
                    movable = false
                    help = context.getString(R.string.sk_filter_tag_help, tag)
                }
            }
            if (group.chips.isNotEmpty()) model.groups += group
        }
        group("codes", R.string.sk_search_group_codes, Icons.Icon.CODE, "found.codes", found.tags.codes) {
            SkTags.isCode(it)
        }
        group("years", R.string.sk_search_group_years, Icons.Icon.YEAR, "found.years", found.tags.years) {
            !SkTags.isCode(it) && SkTags.isYear(it)
        }
        group("tags", R.string.sk_search_group_tags, Icons.Icon.TAG, "search.tags", found.tags.words, untagged = true) {
            !SkTags.isCode(it) && !SkTags.isYear(it)
        }
        return model
    }

    private fun look(kind: SkFoundKind): Triple<Int, Icons.Icon, String> = when (kind) {
        SkFoundKind.DIRECTORIES ->
            Triple(R.string.sk_search_kind_directories, Icons.Icon.DIRECTORY_FULL, "found.directories")
        SkFoundKind.PICTURES -> Triple(R.string.sk_search_kind_pictures, Icons.Icon.PICTURE, "found.pictures")
        SkFoundKind.VIDEOS -> Triple(R.string.sk_search_kind_videos, Icons.Icon.VIDEO, "found.videos")
        SkFoundKind.AUDIO -> Triple(R.string.sk_search_kind_audio, Icons.Icon.AUDIO, "found.audio")
        SkFoundKind.DOCUMENTS -> Triple(R.string.sk_search_kind_documents, Icons.Icon.DOCUMENT, "found.documents")
        SkFoundKind.ARCHIVES -> Triple(R.string.sk_search_kind_archives, Icons.Icon.ARCHIVE, "found.archives")
        SkFoundKind.APPS -> Triple(R.string.sk_search_kind_apps, Icons.Icon.PACKAGE, "found.apps")
        SkFoundKind.OTHER -> Triple(R.string.sk_search_kind_other, Icons.Icon.OTHER, "found.other")
    }
}
