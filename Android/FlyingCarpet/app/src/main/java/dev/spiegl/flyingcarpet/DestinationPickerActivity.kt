package dev.spiegl.flyingcarpet

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity

/**
 * Fork: "which device should this quick target send to?", asked by another app — see
 * [ShareDestination] for the contract. Only a dialog on a transparent window, so it reads as a
 * part of the editor that opened it. Exported and without a permission on purpose: it tells the
 * caller nothing until 白い熊 taps a device.
 */
class DestinationPickerActivity : AppCompatActivity() {

    private var dialog: Dialog? = null
    private var overHotspot = false

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguage.reassert(this)
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        val pairing = Pairing(applicationContext)
        val present = ShareDestination.parse(intent.getStringExtra(ShareDestination.EXTRA_DESTINATION))
        overHotspot = savedInstanceState?.getBoolean(KEY_HOTSPOT) ?: (present?.overHotspot ?: false)

        val box = ForkDialog.box(this)
        val sheet = ForkDialog.wrap(this, box)
        fun rebuild() {
            box.removeAllViews()
            box.addView(DevicesSheet.heading(this, getString(R.string.main_dest_title), 19f))
            box.addView(DevicesSheet.underline(this, box))
            val peers = pairing.peers().filter { it.keyBytes != null }
            if (peers.isEmpty()) {
                box.addView(ForkDialog.note(this, getString(R.string.main_dest_none)))
            } else {
                box.addView(ForkDialog.note(this, getString(R.string.main_dest_note)))
                box.addView(ForkDialog.spacer(this, 12))
                box.addView(SendSheet.routeToggle(this, overHotspot) { overHotspot = it; rebuild() })
                box.addView(ForkDialog.spacer(this, 6))
                box.addView(
                    ForkDialog.note(
                        this,
                        getString(if (overHotspot) R.string.main_dest_hotspot else R.string.main_dest_network),
                    )
                )
                box.addView(ForkDialog.spacer(this, 12))
                box.addView(DevicesSheet.divider(this))
                box.addView(ForkDialog.spacer(this, 10))
                for (peer in peers) {
                    // The present choice wears the main pill's thick frame and bold name.
                    val chosen = present == ShareDestination(peer.deviceId, overHotspot)
                    box.addView(
                        ForkDialog.pill(this, peer.displayName, main = chosen) {
                            pick(peer)
                        }.apply {
                            if (overHotspot) ForkDialog.icon(this, Icons.Icon.BOLT, IconRole.CONNECT)
                            else ForkDialog.icon(this, R.drawable.ic_wifi)
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                            ).apply { bottomMargin = ForkDialog.dp(context, 8) }
                        }
                    )
                }
            }
            box.addView(ForkDialog.spacer(this, 12))
            box.addView(LinearLayout(this).apply {
                gravity = Gravity.END
                addView(ForkDialog.pill(context, getString(R.string.main_cancel)) { finish() })
            })
        }
        rebuild()
        sheet.setOnCancelListener { finish() }
        sheet.show()
        dialog = sheet
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_HOTSPOT, overHotspot)
    }

    private fun pick(peer: PairedPeer) {
        setResult(
            RESULT_OK,
            Intent()
                .putExtra(
                    ShareDestination.EXTRA_DESTINATION,
                    ShareDestination(peer.deviceId, overHotspot).encode(),
                )
                .putExtra(ShareDestination.EXTRA_LABEL, peer.displayName),
        )
        finish()
    }

    override fun onDestroy() {
        // Dismissed, not cancelled: a recreated activity must not finish itself.
        dialog?.dismiss()
        dialog = null
        super.onDestroy()
    }

    private companion object {
        const val KEY_HOTSPOT = "overHotspot"
    }
}
