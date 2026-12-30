package dev.spiegl.flyingcarpet

import android.app.Activity
import android.app.Dialog
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Fork: "the other device already has this file" — skip, rename or overwrite. Out of MainActivity
 * because two screens ask it: the main one and the quick target's dialog ([QuickSendActivity]).
 */
object ConflictDialog {

    fun show(
        activity: Activity,
        who: String,
        name: String,
        identical: Boolean,
        moreFiles: Boolean,
        answer: (FileConflictAnswer) -> Unit,
    ): Dialog {
        val box = ForkDialog.box(activity)
        // Named when it is known: with several transfers running, "the other device" is no
        // longer one device.
        box.addView(
            ForkDialog.heading(activity, if (who.isEmpty()) activity.getString(R.string.main_other_has_file) else activity.getString(R.string.main_who_has_file, who))
        )
        box.addView(ForkDialog.spacer(activity, 10))
        box.addView(
            TextView(activity).apply {
                text = if (identical) activity.getString(R.string.main_already_identical, name)
                        else activity.getString(R.string.main_already_different, name)
                setTextColor(ForkDialog.accent(activity))
                textSize = 15f
            }
        )

        // The rename field, only used if Rename is chosen; pre-filled the way the desktop does.
        val input = EditText(activity).apply {
            setText(suggestRename(name))
            setTextColor(ForkDialog.accent(activity))
            setHintTextColor(ForkDialog.accent(activity))
            inputType = InputType.TYPE_CLASS_TEXT
            visibility = View.GONE
        }
        box.addView(ForkDialog.spacer(activity, 10))
        box.addView(input)

        // Offered only while files remain: on the last one it would be a control that does nothing.
        // Said only when it is ticked, because it only matters then -- a repeated rename has no box
        // to type in, so it becomes "keep both" with an automatic name.
        val hint = ForkDialog.note(activity, activity.getString(R.string.main_rename_note)).apply {
            visibility = View.GONE
            setPadding(ForkDialog.dp(activity, 34), 0, 0, 0)
        }
        val applyToAll = if (moreFiles) {
            ForkDialog.checkbox(activity, activity.getString(R.string.main_apply_all)).also {
                it.setOnCheckedChangeListener { _, checked ->
                    hint.visibility = if (checked) View.VISIBLE else View.GONE
                    // A rename that stands for every file names them itself, so there is nothing
                    // to type; the box goes away again if the tick is taken back.
                    if (checked) input.visibility = View.GONE
                }
                box.addView(ForkDialog.spacer(activity, 4))
                box.addView(it)
                box.addView(hint)
            }
        } else {
            null
        }

        val dialog = ForkDialog.wrap(activity, box, cancelable = false)
        var answered = false
        val finish = { choice: FileConflictChoice ->
            if (!answered) {
                answered = true
                dialog.dismiss()
                answer(FileConflictAnswer(choice, applyToAll?.isChecked == true))
            }
        }

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            clipChildren = false
            setPadding(0, ForkDialog.dp(activity, 16), 0, 0)
        }
        val gap = { view: Button ->
            view.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = ForkDialog.dp(activity, 10) }
            }
        }
        row.addView(gap(ForkDialog.pill(activity, activity.getString(R.string.main_skip)) { finish(FileConflictChoice.Skip) }))
        // First tap reveals the name field, second tap sends it -- one dialog, no second window.
        // Under "apply to all" there is no field: the name is derived per file, so one tap is all.
        val renameButton = ForkDialog.pill(activity, activity.getString(R.string.main_rename)) {}
        renameButton.setOnClickListener {
            if (applyToAll?.isChecked == true) {
                finish(FileConflictChoice.Rename(""))
            } else if (input.visibility == View.GONE) {
                input.visibility = View.VISIBLE
                input.requestFocus()
            } else {
                finish(FileConflictChoice.Rename(input.text.toString().trim()))
            }
        }
        row.addView(gap(renameButton))
        // Destructive: it replaces the file on the other device, so it wears the delete red.
        row.addView(
            ForkDialog.pill(activity, activity.getString(R.string.main_overwrite), destructive = true) { finish(FileConflictChoice.Overwrite) }
        )
        box.addView(row)

        dialog.show()
        return dialog
    }
}
