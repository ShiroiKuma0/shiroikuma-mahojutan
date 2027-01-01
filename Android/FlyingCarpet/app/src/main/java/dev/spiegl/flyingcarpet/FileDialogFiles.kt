package dev.spiegl.flyingcarpet

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContract
import java.io.File
import java.text.Collator
import java.util.Locale

// Fork: the parts of the file dialog that need no screen — how it is asked for, what lies in a
// directory and in which order, paths and the addresses Android's own picker gives, and what the
// dialog remembers. After 白い熊 走査 (sk/SkFiles.kt) and 白い熊 自由作業盤 (FileDialog.kt).

/** What the dialog is asked for. This app has no place where a file is saved under a name. */
enum class FileForm { DIRECTORY, OPEN, OPEN_SEVERAL }

/**
 * One question to the file dialog. [purpose] is the line under its title; [start] the path it
 * begins in, null for where it was used last; [endings] the kinds of file that can be taken,
 * empty for every one, and [prefix] what its name must begin with.
 */
class FileAsk(
    val form: FileForm,
    val purpose: String,
    val start: String? = null,
    val endings: Set<String> = emptySet(),
    val prefix: String = "",
)

/**
 * Asks for files or a directory, in the shape of the platform's own contracts: launch with a
 * [FileAsk], and the answer is a list of addresses, empty when nothing was chosen. With the
 * access to all files the app shows its own dialog ([FileDialogActivity]) and the addresses are
 * `file:` ones; without it Android's picker is asked, so that the action never fails, and they
 * are the picker's.
 */
class FileDialogContract : ActivityResultContract<FileAsk, List<Uri>>() {
    override fun createIntent(context: Context, input: FileAsk): Intent {
        if (FileDialogFiles.allowed) {
            return Intent(context, FileDialogActivity::class.java)
                .putExtra(FileDialogActivity.EXTRA_FORM, input.form.name)
                .putExtra(FileDialogActivity.EXTRA_PURPOSE, input.purpose)
                .putExtra(FileDialogActivity.EXTRA_START, input.start)
                .putExtra(FileDialogActivity.EXTRA_ENDINGS, input.endings.toTypedArray())
                .putExtra(FileDialogActivity.EXTRA_PREFIX, input.prefix)
        }
        val intent = if (input.form == FileForm.DIRECTORY) {
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, input.form == FileForm.OPEN_SEVERAL)
        }
        input.start?.let(FileDialogFiles::documentOf)?.let {
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, it)
        }
        return intent
    }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        // Our own answer comes in a file: "Mark all" may take more names than an intent holds.
        intent.getStringExtra(FileDialogActivity.EXTRA_ANSWER)?.let { path ->
            val answer = File(path)
            return try {
                answer.readText().split('\u0000').filter { it.isNotEmpty() }.map { Uri.fromFile(File(it)) }
            } catch (e: Exception) {
                emptyList()
            } finally {
                answer.delete()
            }
        }
        intent.clipData?.let { clip -> return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } }
        return listOfNotNull(intent.data)
    }
}

object FileDialogFiles {
    private const val PROVIDER = "com.android.externalstorage.documents"

    /** Whether the app may read and write every path, which its own dialog lives on. */
    val allowed: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    private fun primary(): String = Environment.getExternalStorageDirectory().path

    // ── Addresses and paths ─────────────────────────────────────────────────────────────────

    /** The path behind a document's id — "primary:tmp", "1A2B-3C4D:Books"; null for another kind of id. */
    fun pathOf(id: String, primary: String): String? {
        val volume = id.substringBefore(':', "")
        val rest = id.substringAfter(':', "").trim('/')
        if (rest.split('/').any { it == ".." }) return null
        val root = when {
            volume == "primary" -> primary
            VOLUME.matches(volume) -> "/storage/$volume"
            else -> return null
        }
        return if (rest.isEmpty()) root else "$root/$rest"
    }

    /** The document's id of a path, the way back of [pathOf]. */
    fun idOf(path: String, primary: String): String? {
        if (path == primary || path.startsWith("$primary/")) {
            return "primary:" + path.removePrefix(primary).trim('/')
        }
        val parts = path.removePrefix("/storage/").split('/', limit = 2)
        if (!path.startsWith("/storage/") || !VOLUME.matches(parts[0])) return null
        return parts[0] + ":" + parts.getOrElse(1) { "" }.trim('/')
    }

    private val VOLUME = Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")

    /** The file or directory an address names, as a path, whichever form it has; null where it has none. */
    fun pathAt(at: Uri?): String? = try {
        when {
            at == null -> null
            at.scheme == "file" -> at.path
            at.authority != PROVIDER -> null
            DocumentsContract.isTreeUri(at) -> pathOf(DocumentsContract.getTreeDocumentId(at), primary())
            else -> pathOf(DocumentsContract.getDocumentId(at), primary())
        }
    } catch (e: Exception) {
        null
    }

    /** Where Android's picker is to begin for a path. */
    fun documentOf(path: String): Uri? =
        idOf(path, primary())?.let { DocumentsContract.buildDocumentUri(PROVIDER, it) }

    /**
     * A path as it was typed or pasted, made plain; null where it is none. "/sdcard" is another
     * name of the phone's own storage, [primary].
     */
    fun typed(text: String, primary: String = primary()): File? {
        val path = text.trim().removePrefix("file://")
        if (!path.startsWith("/")) return null
        val plain = File(path).normalize().path
        val own = listOf("/sdcard", "/storage/self/primary")
            .firstOrNull { plain == it || plain.startsWith("$it/") } ?: return File(plain)
        return File(primary + plain.removePrefix(own))
    }

    // ── What lies in a directory ────────────────────────────────────────────────────────────

    /** An entry of the list; [path] leads to it from the open directory, also where a search found it further down. */
    class Entry(val name: String, val directory: Boolean, val path: String, read: () -> Pair<Long, Long>) {
        // Asked of the disk only when it is needed: a search may find a hundred thousand names.
        private val facts by lazy(read)
        val size: Long get() = facts.first
        val changed: Long get() = facts.second
    }

    enum class Order { NAME, NEWEST, SIZE, KIND }

    /** Rows in as many columns as there is room for, rows in one, one line an entry, tiles, large tiles. */
    enum class Look { COLUMNS, LIST, COMPACT, TILES, LARGE }

    /** What a name ends in, in small letters: "jpg"; empty where it ends in nothing. */
    fun ending(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.ROOT)

    /** A size in the unit that keeps it short: "1.15 MB". */
    fun size(bytes: Long): String {
        if (bytes < 1024) return "${bytes.coerceAtLeast(0)} B"
        var value = bytes / 1024.0
        var unit = 0
        while (value >= 1024 && unit < 3) { value /= 1024; unit++ }
        return String.format(Locale.ROOT, "%.2f %s", value, arrayOf("KB", "MB", "GB", "TB")[unit])
    }

    /** What lies in [dir]; null where it cannot be read. */
    fun list(dir: File): List<Entry>? = dir.listFiles()?.map { file ->
        val directory = file.isDirectory
        val facts = (if (directory) 0L else file.length()) to file.lastModified()
        Entry(file.name, directory, file.name) { facts }
    }

    /** The directories first; by name from A on, by date and size from the newest and the largest on. */
    fun sorted(all: List<Entry>, order: Order): List<Entry> {
        val names = Collator.getInstance()
        val keys = all.associateWith { names.getCollationKey(it.name) }
        val byName = Comparator<Entry> { a, b ->
            keys.getValue(a).compareTo(keys.getValue(b)).let { if (it != 0) it else a.name.compareTo(b.name) }
        }
        val within = when (order) {
            Order.NAME -> byName
            Order.NEWEST -> compareByDescending<Entry> { it.changed }.then(byName)
            // Directories have no size of their own here; they stay in the order of their names.
            Order.SIZE -> compareByDescending<Entry> { it.size }.then(byName)
            Order.KIND -> compareBy<Entry> { if (it.directory) "" else ending(it.name) }.then(byName)
        }
        return all.sortedWith(compareByDescending<Entry> { it.directory }.then(within))
    }

    // ── Storages ────────────────────────────────────────────────────────────────────────────

    /** One storage of the phone: its own, a card, a stick. */
    class Volume(val root: File, val label: String)

    fun volumes(context: Context): List<Volume> {
        val internal = context.getString(R.string.sk_files_internal)
        val own = Volume(Environment.getExternalStorageDirectory(), internal)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return listOf(own)
        return context.getSystemService(StorageManager::class.java)?.storageVolumes.orEmpty()
            .filter { it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY }
            .mapNotNull { volume ->
                volume.directory?.let {
                    Volume(it, if (volume.isPrimary) internal else volume.getDescription(context) ?: it.name)
                }
            }
            .ifEmpty { listOf(own) }
    }

    /** Whether [dir] lies in the storage at [root]. */
    fun within(dir: File, root: File): Boolean = dir == root || dir.path.startsWith(root.path + "/")

    /** The nearest directory from [at] upwards that is there, within the [roots]; the first of them otherwise. */
    fun nearest(at: File?, roots: List<File>): File {
        var dir = at
        while (dir != null && roots.any { within(dir!!, it) }) {
            if (dir.isDirectory) return dir
            dir = dir.parentFile
        }
        return roots.first()
    }

    // ── What the dialog remembers ───────────────────────────────────────────────────────────
    // The look, the order and the hidden ones are settings and travel in the export; the
    // directories used last belong to this phone and do not.
    private const val ORDER = "files.order"
    private const val HIDDEN = "files.hidden"
    private const val LOOK = "files.look."
    private const val LOCAL = "mahojutan_files"
    private const val USED = "used"

    fun order(context: Context): Order =
        Settings(context).text(ORDER).let { kept -> Order.entries.firstOrNull { it.name == kept } } ?: Order.NAME

    fun keepOrder(context: Context, order: Order) = Settings(context).setText(ORDER, order.name)

    fun hidden(context: Context): Boolean = Settings(context).text(HIDDEN) == "1"

    fun keepHidden(context: Context, hidden: Boolean) = Settings(context).setText(HIDDEN, if (hidden) "1" else "")

    // The look is kept apart for choosing a directory and for opening files.
    private fun use(form: FileForm) = if (form == FileForm.DIRECTORY) "directory" else "open"

    fun look(context: Context, form: FileForm): Look =
        Settings(context).text(LOOK + use(form)).let { kept -> Look.entries.firstOrNull { it.name == kept } }
            ?: Look.COLUMNS

    fun keepLook(context: Context, form: FileForm, look: Look) =
        Settings(context).setText(LOOK + use(form), look.name)

    private fun local(context: Context) = context.getSharedPreferences(LOCAL, Context.MODE_PRIVATE)

    /** The directories the dialog was finished in, the newest first. */
    fun used(context: Context): List<String> =
        local(context).getString(USED, null).orEmpty().split('\n').filter { it.isNotEmpty() }

    /** [dir] put in front of [before]: a few more than are shown, since some may be gone by then. */
    fun used(before: List<String>, dir: String): List<String> =
        (listOf(dir) + before.filter { it != dir }).take(12)

    fun keepUsed(context: Context, dir: String) =
        local(context).edit().putString(USED, used(used(context), dir).joinToString("\n")).apply()
}

/**
 * The tag list: an Org file that all of 白い熊's apps share ([SkTagList] reads it); its path is set
 * on the UI page. This app only reads it. Without it the search works, but other words do not
 * find a tag.
 */
object SkTagStore {
    private const val PATH = "files.tagList"

    private var kept: List<SkTag> = emptyList()
    private var keptOf = ""

    fun path(context: Context): String = Settings(context).text(PATH)

    fun setPath(context: Context, path: String) = Settings(context).setText(PATH, path)

    /** The tags of the list, read again when the file has changed. Not for the main thread. */
    @Synchronized
    fun tags(context: Context): List<SkTag> {
        val path = path(context)
        if (path.isEmpty()) return emptyList()
        val file = File(path)
        val state = "$path|${file.length()}|${file.lastModified()}"
        if (state != keptOf) {
            kept = try { SkTagList.parse(file.readText()) } catch (e: Exception) { emptyList() }
            keptOf = state
        }
        return kept
    }
}
