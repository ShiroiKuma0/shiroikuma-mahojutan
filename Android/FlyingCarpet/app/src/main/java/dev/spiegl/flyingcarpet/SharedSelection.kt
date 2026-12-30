package dev.spiegl.flyingcarpet

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream

/**
 * Fork: what another app shared, opened and ready to send. [files], [streams] and [paths] are
 * paired by position, so they are only ever added to together.
 */
class SharedSelection private constructor() {
    val files = mutableListOf<FileToSend>()
    val streams = mutableListOf<InputStream>()
    val paths = mutableListOf<String>()

    /** Names of the directories among the share, in quotes, for a summary line. */
    val directoryNames = mutableListOf<String>()

    fun close() = streams.forEach { runCatching { it.close() } }

    // Returns false if the file would not open; throws UnknownSizeException.
    private fun add(context: Context, document: DocumentFile, path: String): Boolean {
        val (file, stream) = openToSend(context, document) ?: return false
        files.add(file)
        streams.add(stream)
        paths.add(path)
        return true
    }

    companion object {
        /** Opens [uris]; whatever cannot be sent is left out, and [say] is told why. */
        fun load(context: Context, uris: List<Uri>, say: (String) -> Unit): SharedSelection {
            val app = context.applicationContext
            val selection = SharedSelection()
            for (uri in uris) {
                // A shared directory is expanded here, exactly as "Directory to send" expands a
                // picked one, so the peer receives the directory and its contents instead of the
                // transfer dying on the directory itself. See sharedUriIsDirectory() in
                // Utilities.kt for why this cannot be left to openInputStream() to discover.
                if (sharedUriIsDirectory(app, uri)) {
                    val name = directoryName(app, uri)
                    val contents = expandSharedDirectory(app, uri)
                    if (contents == null) {
                        say(
                            if (!hasAllFilesAccess()) str(R.string.main_share_unreadable_access, name)
                            else str(R.string.main_share_unreadable_cloud, name)
                        )
                        continue
                    }
                    if (contents.isEmpty()) {
                        say(str(R.string.main_share_empty, name))
                        continue
                    }
                    selection.directoryNames.add(name)
                    for ((file, path) in contents) {
                        try {
                            if (!selection.add(app, file, path)) {
                                say(str(R.string.main_share_file_unopenable, file.name, name))
                            }
                        } catch (e: UnknownSizeException) {
                            say(e.message.orEmpty())
                        }
                    }
                    continue
                }
                val file = DocumentFile.fromSingleUri(app, uri)
                try {
                    if (file == null || !selection.add(app, file, "")) {
                        say(str(R.string.main_shared_file_unopenable))
                    }
                } catch (e: UnknownSizeException) {
                    say(e.message.orEmpty())
                }
            }
            return selection
        }

        // For the log lines only: the directory's own name in quotes, however it was shared,
        // falling back to a phrase that still reads as a sentence when no name can be got at.
        private fun directoryName(context: Context, uri: Uri): String {
            val name = if (uri.scheme == ContentResolver.SCHEME_FILE) {
                uri.lastPathSegment
            } else {
                try {
                    DocumentFile.fromSingleUri(context, uri)?.name
                } catch (e: Exception) {
                    null
                } ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
            }
            return name?.takeIf { it.isNotBlank() }?.let { str(R.string.main_quoted, it) }
                ?: str(R.string.main_the_shared_dir)
        }
    }
}
