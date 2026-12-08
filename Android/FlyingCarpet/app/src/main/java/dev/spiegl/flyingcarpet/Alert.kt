package dev.spiegl.flyingcarpet

import android.app.Dialog
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.DialogFragment

// Fork: both dialogs here were stock AlertDialogs — a grey panel with a bare-text button. They
// are the fork's own dialog now (ForkDialog): the bordered box, text in the theme's colours, and
// a pill to close them.

class Alert(private val message: String) : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireActivity()
        val box = ForkDialog.box(context)
        box.addView(ForkDialog.label(context, message))
        val dialog = ForkDialog.wrap(context, box)
        box.addView(
            LinearLayout(context).apply {
                gravity = Gravity.END
                clipChildren = false
                setPadding(0, ForkDialog.dp(context, 16), 0, 0)
                addView(ForkDialog.pill(context, context.getString(R.string.ui_d_ok), main = true) { dialog.dismiss() })
            },
        )
        return dialog
    }
}

class About : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireActivity()
        val s = Settings(context)
        // The "About page" section of the UI page has roles of its own for this dialog — its
        // ground, and the colour, font and size of its title and body. Its frame and its button
        // are the dialogs'.
        val box = ForkDialog.box(context, ground = s.colorOrNull("aboutBg") ?: Roles.GROUND)
        box.addView(
            ForkDialog.heading(context, context.getString(R.string.ui_d_about_title)).apply { styleAbout(s, this, "aboutTitle") },
        )
        box.addView(
            ForkDialog.label(context, context.getString(R.string.ui_d_about_message)).apply {
                setPadding(0, ForkDialog.dp(context, 10), 0, 0)
                styleAbout(s, this, "aboutBody")
            },
        )
        val dialog = ForkDialog.wrap(context, box)
        box.addView(
            LinearLayout(context).apply {
                gravity = Gravity.END
                clipChildren = false
                setPadding(0, ForkDialog.dp(context, 16), 0, 0)
                addView(ForkDialog.pill(context, context.getString(R.string.ui_d_close), main = true) { dialog.dismiss() })
            },
        )
        return dialog
    }

    // Applies "<key>.color/family/style/size" to a dialog TextView, defaulting to the accent.
    private fun styleAbout(s: Settings, tv: TextView, key: String) {
        tv.setTextColor(s.colorOrNull("$key.color") ?: Roles.ACCENT)
        val family = s.family("$key.family")
        val style = s.style("$key.style")
        if (family.isNotEmpty() || style >= 0) {
            val eff = if (style >= 0) style else (tv.typeface?.style ?: Typeface.NORMAL)
            tv.typeface = FontUtil.typeface(family, eff) ?: Typeface.create(tv.typeface, eff)
        }
        s.size("$key.size").let { if (it > 0f) tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, it) }
    }
}

// The About text is the string resource ui_d_about_message (values/strings_ui.xml, Japanese in values-ja).

