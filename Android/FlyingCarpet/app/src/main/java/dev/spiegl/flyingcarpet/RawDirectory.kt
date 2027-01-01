package dev.spiegl.flyingcarpet

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

// Fork: a directory chosen in the app's own file dialog is a real path, a `file:` address, where
// Android's picker gives a tree. The receive code works on DocumentFile and takes both; what the
// two do differently is here. A tree chosen before the dialog existed keeps working.

val Uri.isPath: Boolean get() = scheme == ContentResolver.SCHEME_FILE

/** The directory behind a `file:` or a tree address. */
fun directoryAt(context: Context, uri: Uri): DocumentFile? =
    if (uri.isPath) uri.path?.let { DocumentFile.fromFile(File(it)) } else DocumentFile.fromTreeUri(context, uri)

/** The picked file behind a `file:` or a document address. */
fun fileAt(context: Context, uri: Uri): DocumentFile? =
    if (uri.isPath) uri.path?.let { DocumentFile.fromFile(File(it)) } else DocumentFile.fromSingleUri(context, uri)

/**
 * A name the shared storage takes. Android's document provider replaces the characters a FAT
 * card refuses by itself; on a path that is ours to do, and by the same rule.
 */
fun storableName(name: String): String = buildString(name.length) {
    for (c in name) append(if (c.code < 0x20 || c.code == 0x7F || c in "\"*/:<>?\\|") '_' else c)
}

/** The first of "name", "(1) name", "(2) name" … for which [claim] holds. */
fun firstFree(name: String, claim: (String) -> Boolean): String {
    var candidate = name
    var i = 1
    while (!claim(candidate)) candidate = "(${i++}) $name"
    return candidate
}
