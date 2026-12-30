package dev.spiegl.flyingcarpet

import android.net.Uri

/**
 * Fork: a paired device chosen ahead of a share (白い熊, 2026-12-30).
 *
 * A file manager's quick target can name not only this app but one of its paired devices, so
 * that one tap sends the files with no device sheet in between. The contract, agreed with
 * 書類管理 and open to any sister app:
 *
 *  - the caller opens [ACTION_PICK] for a result ([DestinationPickerActivity]) and gets
 *    [EXTRA_DESTINATION], opaque to it, and [EXTRA_LABEL], the device's name;
 *  - it puts [EXTRA_DESTINATION] back, verbatim, on an [ACTION_SEND_TO] with the files as
 *    EXTRA_STREAM (one Uri or a list) and as ClipData, and [QuickSendActivity] sends at once
 *    under a dialog of its own, over the caller;
 *  - or, as before that action existed, on its ACTION_SEND / ACTION_SEND_MULTIPLE, and
 *    MainActivity sends at once, full screen.
 *
 * The 2026-08-10 rule — a share never starts by itself, because Hotspot and Shared Network are
 * not interchangeable — holds: the route is part of the destination, chosen when it was picked.
 */
data class ShareDestination(val deviceId: String, val overHotspot: Boolean) {

    fun encode(): String = "$VERSION:${if (overHotspot) HOTSPOT else NETWORK}:$deviceId"

    companion object {
        const val ACTION_PICK = "shiroikuma.action.PICK_SHARE_DESTINATION"
        const val ACTION_SEND_TO = "shiroikuma.action.SEND_TO_DESTINATION"
        const val EXTRA_DESTINATION = "shiroikuma.extra.SHARE_DESTINATION"
        const val EXTRA_LABEL = "shiroikuma.extra.SHARE_DESTINATION_LABEL"

        private const val VERSION = "v1"
        private const val NETWORK = "network"
        private const val HOTSPOT = "hotspot"

        /** Null for anything this app did not hand out. */
        fun parse(text: String?): ShareDestination? {
            val parts = text?.split(":", limit = 3) ?: return null
            if (parts.size != 3 || parts[0] != VERSION || parts[2].isEmpty()) return null
            return when (parts[1]) {
                NETWORK -> ShareDestination(parts[2], overHotspot = false)
                HOTSPOT -> ShareDestination(parts[2], overHotspot = true)
                else -> null
            }
        }

        /**
         * Whether a share may be sent without a question. MainActivity is exported, so any app can
         * send such an intent; a `file://` address or one of this app's own providers would be
         * read with this app's rights rather than the sender's, and gets the sheet instead.
         */
        fun maySendUnasked(uri: Uri, ownPackage: String): Boolean =
            maySendUnasked(uri.scheme, uri.authority, ownPackage)

        fun maySendUnasked(scheme: String?, authority: String?, ownPackage: String): Boolean {
            if (scheme != "content") return false
            // "10@authority" is the same provider, addressed for a given Android user.
            val host = authority?.substringAfterLast('@')?.takeIf { it.isNotEmpty() } ?: return false
            return host != ownPackage && !host.startsWith("$ownPackage.")
        }
    }
}
