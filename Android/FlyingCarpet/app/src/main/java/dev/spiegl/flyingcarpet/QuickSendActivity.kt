package dev.spiegl.flyingcarpet

import android.Manifest
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Fork: a quick target of another app sends to the paired device it names, under this dialog and
 * over that app — not with this app full screen (白い熊, 2026-12-30). It closes itself when the
 * transfer is done; "Continue in the background" closes it earlier, and the transfer's
 * notification brings it back. The look is that of 白い熊 自由作業盤's transfer dialog.
 *
 * Whatever needs more than a dialog goes on to MainActivity as the share it would have been
 * before: a device no longer paired, files that may not be sent unasked, a missing permission,
 * and the hotspot route, which takes the single slot and drives that screen.
 */
class QuickSendActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var send: QuickSend? = null
    private var dialog: Dialog? = null
    private var conflict: Dialog? = null
    private var views: Views? = null
    private var listening = false

    private val motion = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { views?.phase(it.animatedValue as Float) }
    }

    private val tick = object : Runnable {
        override fun run() {
            drawFigures()
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguage.reassert(this)
        super.onCreate(savedInstanceState)

        // Asked for once only: a recreated activity shows the send it had and never sends again.
        val current = when {
            savedInstanceState != null -> QuickSend.find(savedInstanceState.getLong(KEY_ID))
            intent.action == ACTION_SHOW -> QuickSend.find(intent.getLongExtra(KEY_ID, 0L))
            else -> begin()
        }
        if (current == null) {
            finish()
            return
        }
        send = current
        LinkDoctor.attach(this, current.controller)
        show(current)
        current.phase.observe(this) { settleSoon() }
        // The narrow-channel dialog cancels a transfer to start it again: this one waits for it.
        LinkDoctor.stage.observe(this) { settleSoon() }
        current.question.observe(this) { asked ->
            conflict?.dismiss()
            conflict = asked?.let { q ->
                ConflictDialog.show(this, q.who, q.name, q.identical, q.moreFiles) { current.answer(q, it) }
            }
        }
    }

    /** Starts the send the intent asks for, or hands it to MainActivity and returns null. */
    private fun begin(): QuickSend? {
        val uris = sharedUris()
        val destination = ShareDestination.parse(intent.getStringExtra(ShareDestination.EXTRA_DESTINATION))
        val pairing = Pairing(applicationContext)
        val peer = destination?.let { pairing.findPeer(it.deviceId) }
            ?.takeIf { pairing.keyFor(it.deviceId) != null }
        // The literal 37: see needsLocalNetworkPermission() in MainActivity.
        val mayUseNetwork = Build.VERSION.SDK_INT < 37 ||
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        if (peer == null || destination.overHotspot || uris.isEmpty() || !mayUseNetwork ||
            TransferLanes.primaryRunning ||
            uris.any { !ShareDestination.maySendUnasked(it, packageName) }
        ) {
            handOver(uris)
            return null
        }
        return QuickSend.start(application, peer, uris)
    }

    private fun sharedUris(): List<Uri> {
        val extras = intent.extras ?: return emptyList()
        @Suppress("DEPRECATION")
        return when (val stream = extras.get(Intent.EXTRA_STREAM)) {
            is Uri -> listOf(stream)
            is List<*> -> stream.filterIsInstance<Uri>()
            else -> emptyList()
        }
    }

    private fun handOver(uris: List<Uri>) {
        startActivity(
            Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
                setClass(this@QuickSendActivity, MainActivity::class.java)
                type = intent.type ?: "*/*"
                if (uris.size > 1) putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                else uris.firstOrNull()?.let { putExtra(Intent.EXTRA_STREAM, it) }
                intent.getStringExtra(ShareDestination.EXTRA_DESTINATION)
                    ?.let { putExtra(ShareDestination.EXTRA_DESTINATION, it) }
                // Only what the caller could open itself is passed on with a grant.
                val content = uris.filter { ShareDestination.maySendUnasked(it, packageName) }
                if (content.isNotEmpty()) {
                    clipData = ClipData.newRawUri(null, content[0]).apply {
                        content.drop(1).forEach { addItem(ClipData.Item(it)) }
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(KEY_ID, send?.id ?: 0L)
    }

    override fun onStart() {
        super.onStart()
        send?.watch()
    }

    // Out of sight counts as put away: a failure is then told by a notification.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) send?.unwatch()
    }

    override fun onResume() {
        super.onResume()
        val current = send ?: return
        // Somebody has to be listening for the PC to say that this phone is on its cable
        // (Cable.kt) — the standing service where it is on, else this dialog, as the main
        // screen does while it is up.
        if (!PresenceService.running) {
            if (current.controller.pairing.stayReachable) {
                PresenceService.start(this)
            } else {
                current.controller.start()
                listening = true
            }
        }
        motion.start()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        if (listening) {
            listening = false
            send?.controller?.stop()
        }
        motion.cancel()
        handler.removeCallbacks(tick)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        motion.cancel()
        conflict?.dismiss()
        dialog?.dismiss()
        super.onDestroy()
    }

    // ── how it ends ───────────────────────────────────────────────────────────────────────

    // Posted: a restart clears the narrow-channel dialog first and only then starts its lane.
    private fun settleSoon() {
        handler.removeCallbacks(settle)
        handler.post(settle)
    }

    private val close = Runnable { finish() }

    private val settle = Runnable {
        val current = send ?: return@Runnable
        val v = views ?: return@Runnable
        handler.removeCallbacks(close)
        when (current.phase.value) {
            QuickSend.Phase.DONE -> {
                v.done()
                // Long enough to see that it went through.
                handler.postDelayed(close, DONE_MS)
            }
            QuickSend.Phase.CANCELLED -> if (LinkDoctor.stage.value == null) finish()
            QuickSend.Phase.FAILED -> v.failed(current.failure)
            else -> v.running()
        }
        drawFigures()
    }

    // ── the dialog ────────────────────────────────────────────────────────────────────────

    private class Figure(val box: View, val value: TextView)

    private inner class Views(
        val title: TextView,
        val file: TextView,
        val ring: SendRingView,
        val amount: TextView,
        val graph: SendGraphView,
        val speed: TextView,
        val left: TextView,
        val elapsed: TextView,
        val routeText: TextView,
        val routeIcon: ImageView,
        val flows: List<SendFlowView>,
        val cancel: Button,
        val main: Button,
    ) {
        var cable: Boolean? = null

        fun phase(p: Float) {
            ring.phase = p
            flows.forEach { it.phase = p }
        }

        fun running() {
            ring.doneColor = null
            title.text = getString(R.string.main_quick_title, send?.peer?.displayName.orEmpty())
            title.setTextColor(Roles.color(this@QuickSendActivity, "dialog.title"))
            cancel.isVisible = true
            cancel.isEnabled = true
            cancel.text = getString(R.string.main_cancel)
            main.text = getString(R.string.main_quick_background)
        }

        fun done() {
            val success = Roles.success(this@QuickSendActivity)
            ring.doneColor = success
            title.text = getString(R.string.main_quick_done, send?.peer?.displayName.orEmpty())
            title.setTextColor(success)
            over()
        }

        fun failed(why: String) {
            val warning = Roles.warning(this@QuickSendActivity)
            title.text = getString(R.string.main_quick_failed, send?.peer?.displayName.orEmpty())
            title.setTextColor(warning)
            file.text = why
            file.maxLines = 8
            ring.fraction = ring.fraction.coerceAtLeast(0f)
            over()
        }

        private fun over() {
            cancel.isVisible = false
            main.text = getString(R.string.pair_close)
            flows.forEach { it.moving = false }
        }
    }

    private fun drawFigures() {
        val current = send ?: return
        val v = views ?: return
        val phase = current.phase.value
        if (phase == QuickSend.Phase.FAILED) return
        val done = phase == QuickSend.Phase.DONE
        val lane = current.lane
        val totals = lane?.totals
        val total = current.totalBytes
        val moved = if (done) total else totals?.moved ?: 0L

        v.file.text = when {
            phase == QuickSend.Phase.PREPARING -> getString(R.string.main_quick_preparing)
            lane?.state == PairedLane.State.QUEUED -> lane.waiting.value.orEmpty()
            current.names.size == 1 -> current.names[0]
            totals != null -> {
                val index = totals.fileIndex.coerceIn(1, current.names.size.coerceAtLeast(1))
                getString(R.string.main_quick_file_of, index, current.names.size, current.names.getOrElse(index - 1) { "" })
            }
            else -> current.names.joinToString(", ")
        }
        v.amount.text = if (phase == QuickSend.Phase.PREPARING) "—"
        else if (totals == null && !done) makeSizeReadable(total)
        else "${makeSizeReadable(moved)} / ${makeSizeReadable(total)}"
        // Going round until the first file is under way.
        v.ring.fraction = when {
            done -> 1f
            totals == null -> -1f
            total > 0 -> (moved.toDouble() / total).toFloat()
            else -> 0f
        }

        val moving = totals != null && !done && current.question.value == null
        val rate = totals?.recentRate?.takeIf { moving }
        if (done) {
            v.left.text = "—"
        } else {
            v.speed.text = rate?.let { makeSizeReadable(it.toLong()) + "/s" } ?: "—"
            v.left.text = rate?.takeIf { it > 0 }?.let { formatEta((total - moved) / it) } ?: "—"
            v.elapsed.text = formatEta((System.currentTimeMillis() - current.startedAt) / 1000.0)
            if (rate != null) v.graph.push(rate.toFloat())
        }
        v.flows.forEach { it.moving = moving }

        val cable = if (totals == null) null else lane.overCable
        if (cable != v.cable) {
            v.cable = cable
            v.routeText.text = getString(
                if (cable == true) R.string.main_quick_over_cable else R.string.main_quick_over_wifi
            )
            v.routeIcon.setImageDrawable(
                Icons.drawable(
                    this, if (cable == true) Icons.Icon.CABLE else Icons.Icon.WIFI,
                    Roles.color(this, "quick.icon"),
                )
            )
        } else if (cable == null) {
            v.routeText.text = getString(R.string.main_notif_connecting)
        }
    }

    private fun show(current: QuickSend) {
        val dp = { value: Int -> ForkDialog.dp(this, value) }
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val ringColor = Roles.color(this, "quick.ring")
        val iconColor = Roles.color(this, "quick.icon")
        val frameColor = Roles.color(this, "quick.frame")
        val valueColor = Roles.color(this, "quick.value")
        val captionColor = Roles.color(this, "quick.caption")
        val boldMono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val narrow = resources.configuration.screenWidthDp < 600
        val icon = { which: Icons.Icon ->
            ImageView(this).apply { setImageDrawable(Icons.drawable(context, which, iconColor)) }
        }
        val frame = { radius: Int ->
            GradientDrawable().apply {
                cornerRadius = dp(radius).toFloat()
                setStroke(dp(1).coerceAtLeast(1), frameColor)
            }
        }

        val title = ForkDialog.heading(this, "", 19f)
        val file = ForkDialog.label(this, "", 15f, color = valueColor).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            // This app's own icon, in its own colours: whose dialog this is.
            addView(
                ImageView(context).apply { setImageResource(R.mipmap.ic_launcher) },
                LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) },
            )
            addView(title, LinearLayout.LayoutParams(0, wrap, 1f))
        }

        val ring = SendRingView(this, ringColor)
        val amount = ForkDialog.label(this, "", if (narrow) 16f else 19f, color = valueColor).apply {
            typeface = boldMono
            maxLines = 2
        }
        val graph = SendGraphView(this, ringColor)
        fun figure(which: Icons.Icon, caption: Int): Figure {
            val value = ForkDialog.label(this, "—", 14f, color = valueColor).apply {
                typeface = boldMono
                maxLines = 1
            }
            val box = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(7), dp(6), dp(7))
                background = frame(12)
                addView(icon(which), LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(8) })
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(ForkDialog.label(context, getString(caption), 11f, color = captionColor))
                    addView(value)
                }, LinearLayout.LayoutParams(0, wrap, 1f))
            }
            return Figure(box, value)
        }
        val speed = figure(Icons.Icon.GAUGE, R.string.main_quick_speed)
        val left = figure(Icons.Icon.HOURGLASS, R.string.main_quick_left)
        val elapsed = figure(Icons.Icon.STOPWATCH, R.string.main_quick_elapsed)
        val started = figure(Icons.Icon.HISTORY, R.string.main_quick_started)
        started.value.text = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(current.startedAt))
        val tiles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            for ((row, pair) in listOf(speed to left, elapsed to started).withIndex()) {
                addView(LinearLayout(context).apply {
                    addView(pair.first.box, LinearLayout.LayoutParams(0, wrap, 1f).apply { marginEnd = dp(8) })
                    addView(pair.second.box, LinearLayout.LayoutParams(0, wrap, 1f))
                }, LinearLayout.LayoutParams(match, wrap).apply { if (row > 0) topMargin = dp(8) })
            }
        }
        val hero = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ring, LinearLayout.LayoutParams(dp(104), dp(104)).apply { marginEnd = dp(14) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(amount)
                addView(graph, LinearLayout.LayoutParams(match, dp(38)).apply { topMargin = dp(6) })
            }, LinearLayout.LayoutParams(0, wrap, 1f))
            // Beside the ring where there is room, under it on the folded screen.
            if (!narrow) addView(tiles, LinearLayout.LayoutParams(0, wrap, 1.45f).apply { marginStart = dp(16) })
        }

        val routeText = ForkDialog.label(this, getString(R.string.main_notif_connecting), 14f, color = valueColor)
        val routeIcon = icon(Icons.Icon.WIFI)
        val flows = listOf(SendFlowView(this, iconColor), SendFlowView(this, iconColor))
        val farEnd = when (PeerOs.fromLabel(current.peer.os)) {
            PeerOs.ANDROID, PeerOs.IOS -> Icons.Icon.DEVICE
            else -> Icons.Icon.COMPUTER
        }
        val route = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(7), dp(14), dp(7))
            background = frame(100)
            val flow = { LinearLayout.LayoutParams(0, dp(12), 1f).apply { setMargins(dp(6), 0, dp(6), 0) } }
            addView(icon(Icons.Icon.DEVICE), LinearLayout.LayoutParams(dp(26), dp(26)))
            addView(flows[0], flow())
            addView(routeIcon, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(6) })
            addView(routeText)
            addView(flows[1], flow())
            addView(icon(farEnd), LinearLayout.LayoutParams(dp(26), dp(26)))
        }

        // Cancel at the left in the delete red, since it throws the transfer away; going on at the
        // right as the main action (白い熊, 2026-12-30).
        lateinit var cancel: Button
        cancel = ForkDialog.pill(this, getString(R.string.main_cancel), destructive = true) {
            cancel.isEnabled = false
            cancel.text = getString(R.string.main_quick_cancelling)
            current.cancel()
        }
        val main = ForkDialog.pill(this, getString(R.string.main_quick_background), main = true) { finish() }
        val buttons = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(cancel, LinearLayout.LayoutParams(wrap, wrap).apply { marginEnd = dp(12) })
            // Gives way, and wraps its label, before Cancel is pushed off a narrow screen.
            addView(main, LinearLayout.LayoutParams(wrap, wrap).apply { if (narrow) { width = 0; weight = 1f } })
        }

        val box = ForkDialog.box(this)
        val gap = { top: Int -> LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(top) } }
        box.addView(head)
        box.addView(file, gap(8))
        box.addView(hero, gap(10))
        if (narrow) box.addView(tiles, gap(10))
        box.addView(route, gap(10))
        box.addView(buttons, gap(14))

        views = Views(
            title, file, ring, amount, graph, speed.value, left.value, elapsed.value,
            routeText, routeIcon, flows, cancel, main,
        )
        // Back puts it away like the main pill; a stray tap beside it does nothing.
        dialog = ForkDialog.wrap(this, box).apply {
            setCanceledOnTouchOutside(false)
            setOnCancelListener { finish() }
            show()
        }
    }

    companion object {
        private const val ACTION_SHOW = "dev.spiegl.flyingcarpet.action.SHOW_QUICK_SEND"
        private const val KEY_ID = "quick_send_id"
        private const val TICK_MS = 500L
        private const val DONE_MS = 1500L

        /** Brings the dialog of [send] back, from the notification. */
        fun showIntent(context: Context, send: QuickSend): Intent =
            Intent(context, QuickSendActivity::class.java)
                .setAction(ACTION_SHOW)
                .putExtra(KEY_ID, send.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
