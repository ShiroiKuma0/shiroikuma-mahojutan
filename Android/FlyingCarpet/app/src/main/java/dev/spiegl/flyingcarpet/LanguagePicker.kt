package dev.spiegl.flyingcarpet

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The App language dialog (black-yellow theme, “App language”, the dialog chosen on 2026-11-27):
 * the title with the globe; 日本語 and English as two full-width outlined pills that never scroll;
 * under them one framed box that scrolls by itself, holding “System default” and every other
 * listed language; one Cancel pill. Choosing applies at once and closes the dialog.
 *
 * Each pill and row: the selection mark, the flag, the language's name in its own language with
 * its country beneath in dim gold, and the tag in dim-gold monospace at the right.
 */
object LanguagePicker {

    fun show(context: Context, onPicked: (String) -> Unit) {
        val current = AppLanguage.tag(context)
        val listed = AppLanguage.listedTags(context)
        val pinned = listOf(AppLanguage.PINNED_JAPANESE, AppLanguage.PINNED_ENGLISH)
        val rest = listed.filter { it !in pinned }.sortedBy { AppLanguage.Entry(it).name }

        val content = ForkDialog.box(context)
        content.addView(
            ForkDialog.heading(context, context.getString(R.string.ui_s_language)).apply {
                Icons.lead(this, Icons.Icon.GLOBE, IconRole.MESSAGE)
            },
        )
        content.addView(ForkDialog.spacer(context, 10))
        val dialog = ForkDialog.wrap(context, content, cancelable = true)
        val pick = { tag: String -> dialog.dismiss(); onPicked(tag) }

        // The pinned pair: always visible, the current one the thick pill.
        for (tag in pinned) {
            val chosen = tag == current
            content.addView(
                row(context, AppLanguage.Entry(tag), chosen, systemRow = false) { pick(tag) }.apply {
                    background = Theme.pillBackground(context, frame(context), Color.TRANSPARENT, main = chosen)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { bottomMargin = ForkDialog.dp(context, 6) }
                },
            )
        }

        // The box: System default first, then the rest by their own names.
        val inner = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val boxRows = listOf("") + rest
        boxRows.forEachIndexed { i, tag ->
            val chosen = tag == current
            val previousChosen = i > 0 && boxRows[i - 1] == current
            if (i > 0 && !chosen && !previousChosen) inner.addView(hairline(context))
            val entry = if (tag.isEmpty()) null else AppLanguage.Entry(tag)
            inner.addView(
                row(context, entry, chosen, systemRow = tag.isEmpty()) { pick(tag) }.apply {
                    background = if (chosen) {
                        Theme.pillBackground(context, frame(context), Color.TRANSPARENT, main = true)
                    } else {
                        Theme.rowRipple(Roles.color(context, "dialog.choice.text"))
                    }
                },
            )
        }
        val box = ScrollView(context).apply {
            isFillViewport = false
            addView(inner)
            setPadding(ForkDialog.dp(context, 4), ForkDialog.dp(context, 4), ForkDialog.dp(context, 4), ForkDialog.dp(context, 4))
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(ForkDialog.strokePx(context), Roles.color(context, "dialog.frame"))
                cornerRadius = ForkDialog.dp(context, 12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                // The box scrolls by itself once it holds more than about five rows.
                if (boxRows.size > 5) ForkDialog.dp(context, 280) else ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = ForkDialog.dp(context, 4) }
        }
        content.addView(box)

        content.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                clipChildren = false
                setPadding(0, ForkDialog.dp(context, 14), 0, 0)
                addView(ForkDialog.pill(context, context.getString(R.string.ui_s_cancel)) { dialog.dismiss() })
            },
        )
        dialog.show()
    }

    private fun frame(context: Context) = Roles.color(context, "dialog.choice.frame")

    /** One language: mark, flag, name over country, tag. [entry] null is “System default”. */
    private fun row(
        context: Context,
        entry: AppLanguage.Entry?,
        chosen: Boolean,
        systemRow: Boolean,
        onClick: () -> Unit,
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val d = { v: Int -> ForkDialog.dp(context, v) }
        setPadding(d(12), d(8), d(14), d(8))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        val ink = Roles.color(context, "dialog.choice.text")
        val dim = Roles.color(context, "dialog.note")

        addView(View(context).apply {
            background = mark(context, chosen)
            layoutParams = LinearLayout.LayoutParams(d(18), d(18)).apply { marginEnd = d(10) }
        })
        if (systemRow) {
            addView(TextView(context).apply {
                Icons.lead(this, Icons.Icon.GLOBE, IconRole.MESSAGE, sizeDp = 22f)
                layoutParams = LinearLayout.LayoutParams(d(28), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = d(6) }
            })
        } else {
            addView(ImageView(context).apply {
                setImageResource(entry?.flag ?: R.drawable.sk_flag_globe)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(d(28), d(21)).apply { marginEnd = d(10) }
            })
        }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply {
                text = if (systemRow) context.getString(R.string.ui_s_language_system) else entry?.name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(ink)
                if (chosen) typeface = Typeface.DEFAULT_BOLD
            })
            val country = entry?.countryName.orEmpty()
            if (!systemRow && country.isNotEmpty()) {
                addView(TextView(context).apply {
                    text = country
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(dim)
                })
            }
        })
        if (!systemRow && entry != null) {
            addView(TextView(context).apply {
                text = entry.shownTag
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(dim)
                typeface = Typeface.MONOSPACE
                gravity = Gravity.END
                textDirection = View.TEXT_DIRECTION_LTR
                layoutParams = LinearLayout.LayoutParams(d(56), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
        }
    }

    /** The selection mark: a ring — the accent with a dot when chosen, the switch-off yellow when not. */
    private fun mark(context: Context, chosen: Boolean): LayerDrawable {
        val color = if (chosen) Theme.switchOn(context) else Theme.switchOff(context)
        val ring = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(ForkDialog.dp(context, 2), color)
        }
        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (chosen) color else Color.TRANSPARENT)
        }
        val inset = ForkDialog.dp(context, 5)
        return LayerDrawable(arrayOf(ring, dot)).apply { setLayerInset(1, inset, inset, inset, inset) }
    }

    /** The 1 px darker-accent hairline between rows of the box, inset to the box. */
    private fun hairline(context: Context): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
            marginStart = ForkDialog.dp(context, 10); marginEnd = ForkDialog.dp(context, 10)
        }
        setBackgroundColor(Roles.color(context, "dialog.divider"))
    }
}
