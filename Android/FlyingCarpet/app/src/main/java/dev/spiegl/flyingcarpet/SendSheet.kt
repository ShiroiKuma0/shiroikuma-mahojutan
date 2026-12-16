package dev.spiegl.flyingcarpet

import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

// Fork: what a share into this app asks.
//
// The problem this fixes, precisely: a share used to arm the selection and then ask 白い熊 to
// press a button labelled "Files to send" — a label that, at that moment, is untrue. Pressing
// it sends the files already shared; it does not pick new ones. The pause itself is not the
// bug and must not be removed: MainActivity.promptForSharedSelection records 白い熊's decision
// of 2026-08-10 that a share must NOT start transferring on its own, because there was no
// moment in which to choose between Hotspot and Shared Network, and the two are not
// interchangeable — hotspot mode takes both devices off their network for the duration.
//
// So the pause stays and becomes a real question, and the question is "which device?".
//
// **The route is a toggle, not two buttons** (白い熊, 2026-09-11). Two pills at the foot read
// as two more things to press, which is the opposite of one tap: the sheet looked as though a
// device had to be chosen AND then a mode. As a toggle it is a statement about what the next
// tap will do — answered before the question is asked — and it is remembered, because
// somebody who flips it has a reason that will still be true the next time they share.

object SendSheet {

    fun show(
        activity: Activity,
        controller: PairedController,
        fileNames: List<String>,
        totalBytes: Long,
        onSendTo: (PairedPeer, Boolean) -> Unit,
        onClassic: (ConnectionMode) -> Unit,
        onPair: () -> Unit,
    ): Dialog {
        val context = activity
        val box = ForkDialog.box(context)
        val dialog = ForkDialog.wrap(context, box)

        fun rebuild() {
            val overHotspot = controller.pairing.shareOverHotspot
            box.removeAllViews()
            box.addView(DevicesSheet.heading(context, sharedTitle(fileNames.size), 19f))
            box.addView(DevicesSheet.underline(context, box))
            box.addView(
                ForkDialog.label(
                    context, summarise(fileNames, totalBytes), 13f,
                    color = Roles.color(context, "sheet.secondary"),
                ).apply { Icons.lead(this, Icons.Icon.FILE, IconRole.SHARE, sizeDp = 16f) }
            )
            box.addView(ForkDialog.spacer(context, 12))
            box.addView(
                routeToggle(context, overHotspot) {
                    controller.pairing.shareOverHotspot = it
                    rebuild()
                }
            )
            box.addView(ForkDialog.spacer(context, 12))
            box.addView(DevicesSheet.divider(context))
            box.addView(ForkDialog.spacer(context, 10))

            val peers = if (controller.isPaired) controller.pairing.peers() else emptyList()
            if (peers.isEmpty()) {
                box.addView(
                    ForkDialog.label(
                        context,
                        if (controller.isPaired) {
                            context.getString(R.string.main_sheet_none_found)
                        } else {
                            context.getString(R.string.main_sheet_pair_once)
                        },
                        13f,
                        color = Roles.color(context, "sheet.hint"),
                    )
                )
            } else {
                for (peer in peers) {
                    box.addView(
                        peerPill(context, peer, overHotspot) {
                            dialog.dismiss()
                            onSendTo(peer, overHotspot)
                        }
                    )
                }
            }

            box.addView(ForkDialog.spacer(context, 12))
            box.addView(DevicesSheet.divider(context))
            box.addView(ForkDialog.spacer(context, 12))

            val bar = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            bar.addView(ForkDialog.pill(context, context.getString(R.string.main_cancel)) { dialog.dismiss() })
            bar.addView(
                View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }
            )
            if (!controller.isPaired) {
                bar.addView(
                    ForkDialog.pill(context, context.getString(R.string.main_pair)) { dialog.dismiss(); onPair() }.apply {
                        ForkDialog.icon(this, Icons.Icon.ADD, IconRole.CONNECT)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { marginEnd = ForkDialog.dp(context, 8) }
                    }
                )
            }
            // The way out for a device that is not one of 白い熊's own — a stock peer, or
            // somebody else's phone. It takes the toggle's route, so the connection type is
            // still chosen here rather than left over from the last transfer, which is what
            // the 2026-08-10 requirement was actually about.
            bar.addView(
                ForkDialog.pill(context, context.getString(R.string.main_not_paired)) {
                    dialog.dismiss()
                    onClassic(
                        if (overHotspot) ConnectionMode.Hotspot else ConnectionMode.SharedNetwork
                    )
                }
            )
            box.addView(bar)
        }

        rebuild()
        // Fork: the cable can come or go while the sheet is open; redraw so the plug follows.
        (activity as? LifecycleOwner)?.let { owner ->
            val cableWatch = androidx.lifecycle.Observer<Set<String>> { rebuild() }
            Cable.peers.observe(owner, cableWatch)
            dialog.setOnDismissListener { Cable.peers.removeObserver(cableWatch) }
        }
        dialog.show()
        // Drawn from what is already known, then refreshed by a real scan — so the sheet is
        // useful the instant the share lands rather than a second and a half later.
        (activity as? LifecycleOwner)?.lifecycleScope?.launch {
            controller.scan()
            rebuild()
        }
        return dialog
    }

    /**
     * Two halves of one control, not two buttons: whichever is filled is what the next tap on
     * a device will do. Built by hand rather than from a MaterialButtonToggleGroup so it wears
     * the same pill as everything else on this sheet.
     */
    private fun routeToggle(
        context: android.content.Context,
        overHotspot: Boolean,
        onChange: (Boolean) -> Unit,
    ): View {
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(
            ForkDialog.label(context, context.getString(R.string.main_send_over), 13f, color = Roles.color(context, "sheet.secondary")).apply {
                setPadding(0, 0, ForkDialog.dp(context, 10), 0)
            }
        )
        row.addView(segment(context, context.getString(R.string.main_this_network), !overHotspot) { onChange(false) })
        row.addView(segment(context, context.getString(R.string.main_hotspot), overHotspot) { onChange(true) })
        return row
    }

    private fun segment(
        context: android.content.Context,
        text: String,
        selected: Boolean,
        onClick: () -> Unit,
    ): Button {
        return Button(context).apply {
            this.text = text
            isAllCaps = false
            typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            // Never filled (the theme's pill): the route that will be taken has the main pill's
            // 3 dp frame and bold label, the other the regular 1.25 dp one.
            setTextColor(Roles.color(context, "sheet.segment.text"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            background = Theme.pillBackground(
                context,
                Roles.color(context, "sheet.segment.frame"),
                ForkDialog.surface(context),
                main = selected,
            )
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(
                ForkDialog.dp(context, 14), ForkDialog.dp(context, 6),
                ForkDialog.dp(context, 14), ForkDialog.dp(context, 6),
            )
            stateListAnimator = null
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { rightMargin = ForkDialog.dp(context, 6) }
            setOnClickListener { onClick() }
        }
    }

    /**
     * One device, as one thing to press. The route is already decided by the toggle above, so
     * this says what will happen rather than asking a second question.
     */
    private fun peerPill(
        context: android.content.Context,
        peer: PairedPeer,
        overHotspot: Boolean,
        onClick: () -> Unit,
    ): View {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = ForkDialog.dp(context, 8) }
        }
        val reachable = System.currentTimeMillis() / 1000 - peer.lastSeen < 60 &&
            peer.lastIp != null
        val name = peer.displayName
        // Fork: a device on the PC's USB cable is sent to through the cable on the network
        // route (PairedController.send), so its pill says so the way the main page's top pill
        // does — the plug, the route beside the name and the thick frame (白い熊, 2026-12-16).
        // Over a hotspot the cable is not used, so that route keeps its bolt.
        val cable = !overHotspot && Cable.isOn(peer.deviceId)
        column.addView(
            // As wide as its name and no wider — the same pill as on the main page. Stretched
            // across the sheet it stopped reading as a device and started reading as a bar
            // (白い熊, 2026-09-11).
            // The route's mark before the name, in the connect green: every device in the list
            // has one, so the names share one edge whichever route is chosen.
            ForkDialog.pill(
                context,
                if (cable) context.getString(R.string.main_pill_over_cable, name) else name,
                main = cable,
                onClick = onClick,
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                setTextColor(Roles.color(context, "sheet.pill.text"))
                background = Theme.pillBackground(
                    context,
                    Roles.color(context, "sheet.pill.frame"),
                    Roles.color(context, "sheet.pill.bg"),
                )
                if (overHotspot) {
                    ForkDialog.icon(this, Icons.Icon.BOLT, IconRole.CONNECT)
                } else if (cable) {
                    ForkDialog.icon(this, Icons.Icon.CABLE, IconRole.CONNECT)
                    contentDescription = context.getString(R.string.main_files_over_cable, name)
                } else {
                    ForkDialog.icon(this, R.drawable.ic_wifi, dim = !reachable)
                }
            }
        )
        val hint = Roles.color(context, "sheet.hint")
        // Only for the network route. Over a hotspot there is a tap to make on the far device
        // regardless, so "not seen recently" would be noise rather than information.
        if (!overHotspot && !reachable && !cable) {
            column.addView(
                ForkDialog.label(
                    context,
                    context.getString(R.string.main_not_seen),
                    11f,
                    color = hint,
                )
            )
        }
        if (overHotspot) {
            column.addView(ForkDialog.label(context, context.getString(R.string.main_tap_there_too, name), 11f, color = hint))
        }
        return column
    }

    private fun sharedTitle(count: Int): String = plural(R.plurals.main_shared_title, count, count)

    /**
     * The first few names and then a count, rather than a wall of filenames: what is wanted
     * here is recognition — "yes, those are the ones I shared" — not an inventory.
     */
    private fun summarise(names: List<String>, totalBytes: Long): String {
        val shown = names.take(3).joinToString(", ")
        val rest = names.size - 3
        val head = if (rest > 0) str(R.string.main_and_more, shown, rest) else shown
        return if (totalBytes > 0) "$head · ${makeSizeReadable(totalBytes)}" else head
    }
}
