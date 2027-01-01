package dev.spiegl.flyingcarpet

import android.app.Activity
import android.app.Dialog
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings

/**
 * Opens Android's page with the switch for the access to all files: this app's own page, or the
 * list of all apps where the phone has no such page. Android offers no shorter way.
 */
fun openAllFilesAccess(activity: Activity) {
    val pages = listOf(
        Intent(
            AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${activity.packageName}"),
        ),
        Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
    )
    for (page in pages) {
        try {
            activity.startActivity(page)
            return
        } catch (e: Exception) {
            // The next page, or the message below.
        }
    }
    ForkDialog.alert(activity, activity.getString(R.string.ui_e_all_files), activity.getString(R.string.ui_e_all_files_unopened))
}

/**
 * The access to all files, asked for at every start by hand while it is missing (白い熊,
 * 2026-12-31, for all apps; the rules are in the global black-yellow-theme skill, “All files
 * access is requested at the start”). Once per start, whatever the answer; without the access
 * the app goes on with Android's picker.
 */
class StartAccessRequest(private val activity: Activity) {

    /** Kept in the ViewModel: a rotation is not a new start, and must bring an open dialog back. */
    enum class Stage { UNASKED, SHOWING, DONE }

    private var dialog: Dialog? = null

    /** To be called whenever the screen comes forward and nothing else is asking. Returns the new stage. */
    fun check(stage: Stage, onAnswer: () -> Unit): Stage {
        if (stage == Stage.DONE) return stage
        if (hasAllFilesAccess()) {
            close()
            return Stage.DONE
        }
        if (dialog != null) return Stage.SHOWING
        val keyguard = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (keyguard?.isKeyguardLocked == true) return stage
        dialog = ForkDialog.info(
            activity,
            activity.getString(R.string.sk_files_access),
            activity.getString(R.string.sk_files_access_ask),
            listOf(
                activity.getString(R.string.sk_files_access_later) to { _: Dialog -> onAnswer(); close() },
                activity.getString(R.string.sk_files_access_grant) to { _: Dialog ->
                    onAnswer()
                    close()
                    openAllFilesAccess(activity)
                },
            ),
            cancelable = true,
        ).apply {
            setCanceledOnTouchOutside(false)
            // Back means “Not now”.
            setOnCancelListener { onAnswer(); dialog = null }
        }
        return Stage.SHOWING
    }

    /** Also when the screen goes away, or its window would leak. */
    fun close() {
        dialog?.dismiss()
        dialog = null
    }
}
