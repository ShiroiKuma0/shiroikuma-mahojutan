package dev.spiegl.flyingcarpet

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream

/**
 * Fork: a file picked or shared for sending, with its size settled once, when it was opened.
 *
 * Never DocumentFile.length(): that answers 0 when the providing app leaves the size out, which
 * it is allowed to do, and a whole file then went out as an empty one that "completed"
 * (白い熊, 2026-12-30).
 */
class FileToSend(val document: DocumentFile, val size: Long) {
    val uri: Uri get() = document.uri
    val name: String? get() = document.name
}

/** The file opened, but nothing says how long it is, and the header has to. */
class UnknownSizeException(name: String?) :
    Exception(str(R.string.main_size_unknown, name ?: str(R.string.main_unnamed)))

/**
 * Opens [document] for sending. Null if it would not open; throws [UnknownSizeException] if it
 * did but its size cannot be found.
 */
fun openToSend(context: Context, document: DocumentFile): Pair<FileToSend, InputStream>? {
    // What openInputStream() does inside, kept apart so that the size and the bytes come from the
    // same descriptor.
    val (stream, openedLength) = try {
        val descriptor = context.contentResolver.openAssetFileDescriptor(document.uri, "r")
            ?: return null
        val length = descriptor.length // -1 for a pipe
        descriptor.createInputStream() to length
    } catch (e: Exception) {
        return null
    }
    try {
        val size = sizeToSend(reportedSize(context, document.uri), openedLength) { stream.read() == -1 }
            ?: throw UnknownSizeException(document.name)
        return FileToSend(document, size) to stream
    } catch (e: Exception) {
        runCatching { stream.close() }
        throw e
    }
}

/**
 * The size to announce, or null when it is unknown. [reported] is the provider's answer, null if
 * it gave none; [opened] is the open descriptor's, negative if it has none. A reported 0 is only
 * believed when nothing contradicts it. [endsAtOnce] reads from the stream, so it is asked last,
 * and only where the stream is of no use afterwards unless it was empty.
 */
internal fun sizeToSend(reported: Long?, opened: Long, endsAtOnce: () -> Boolean): Long? = when {
    reported != null && reported > 0 -> reported
    opened >= 0 -> opened
    endsAtOnce() -> 0
    else -> null
}

private fun reportedSize(context: Context, uri: Uri): Long? = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
        val column = it.getColumnIndex(OpenableColumns.SIZE)
        if (column >= 0 && it.moveToFirst() && !it.isNull(column)) it.getLong(column) else null
    }
} catch (e: Exception) {
    null
}
