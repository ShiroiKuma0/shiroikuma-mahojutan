package dev.spiegl.flyingcarpet

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.lifecycle.MutableLiveData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Fork: one share sent straight to a paired device from another app's quick target (白い熊,
 * 2026-12-30), without this app coming to the front. [QuickSendActivity] is its dialog.
 *
 * Held by the process and not by the dialog, because the transfer outlives it: "Continue in the
 * background" closes the dialog, and the notification brings it back over the same send. The
 * transfer itself is an ordinary lane, so the main screen lists it too. Main thread only.
 */
class QuickSend private constructor(private val app: Application, val peer: PairedPeer) {

    enum class Phase { PREPARING, SENDING, DONE, CANCELLED, FAILED }

    /** "The other device already has this file", waiting for the dialog to put it. */
    class Question(
        val who: String,
        val name: String,
        val identical: Boolean,
        val moreFiles: Boolean,
        val answer: (FileConflictAnswer) -> Unit,
    )

    val id: Long = nextId.incrementAndGet()
    val startedAt: Long = System.currentTimeMillis()

    // One of each per send, as PresenceService has its own: the model is only the selection's way
    // into a lane, and the question a lane asks comes back through it.
    private val model = MainViewModel(app)
    val controller = PairedController(app, model)

    val phase = MutableLiveData(Phase.PREPARING)
    val question = MutableLiveData<Question?>(null)

    var lane: PairedLane? = null
        private set
    var names: List<String> = emptyList()
        private set
    var totalBytes = 0L
        private set

    /** Why it failed; only read in [Phase.FAILED]. */
    var failure = ""
        private set

    /** Why a file of the share was left out of the transfer; empty if none was. */
    private var leftOut = ""

    /** Whether a dialog is showing this send. */
    private var watched = false

    init {
        controller.receiveDirProvider = {
            Settings(app).text("receive.lastDir").takeIf { it.isNotEmpty() }?.let(Uri::parse)
        }
        model.askFileConflict = { who, name, identical, moreFiles, answer ->
            question.value = Question(who, name, identical, moreFiles, answer)
            // The notification says it too, for when the dialog has been put away.
            TransferLanes.pulse.value = System.currentTimeMillis()
        }
        controller.onLaneStart = { started ->
            // Also a second one: the narrow-channel dialog can restart the transfer.
            lane = started
            sends[id] = this
            phase.value = Phase.SENDING
        }
        controller.onLaneEnd = { ended -> main.post { if (ended === lane) laneOver(ended) } }
    }

    private fun start(uris: List<Uri>) {
        scope.launch {
            var trouble = ""
            val selection = withContext(Dispatchers.IO) {
                try {
                    SharedSelection.load(app, uris) { trouble = it; model.outputText(it) }.also { loaded ->
                        val size = loaded.files.sumOf { it.size }
                        val fileNames = loaded.files.map { it.name ?: str(R.string.main_unnamed) }
                        main.post { totalBytes = size; names = fileNames }
                    }
                } catch (e: Exception) {
                    trouble = e.message.orEmpty()
                    null
                }
            }
            when {
                phase.value == Phase.CANCELLED -> selection?.close()
                selection == null || selection.files.isEmpty() -> {
                    selection?.close()
                    fail(trouble.ifEmpty { str(R.string.main_no_shared_openable) })
                }
                // The lane takes the streams over from here, and closes them.
                else -> {
                    leftOut = trouble
                    model.files = selection.files
                    model.fileStreams = selection.streams
                    model.filePaths = selection.paths
                    controller.sendTo(peer, awaitCable = true) { }
                    // No lane: a hotspot or password-mode transfer began in the meantime.
                    if (lane == null) fail(str(R.string.main_dest_busy))
                }
            }
        }
    }

    fun cancel() {
        when (phase.value) {
            Phase.PREPARING -> settle(Phase.CANCELLED)
            Phase.SENDING -> lane?.cancel()
            else -> {}
        }
    }

    fun answer(asked: Question, answer: FileConflictAnswer) {
        if (question.value !== asked) return
        question.value = null
        TransferLanes.pulse.value = System.currentTimeMillis()
        asked.answer(answer)
    }

    fun watch() {
        watched = true
    }

    /** The dialog is gone, or out of sight. */
    fun unwatch() {
        watched = false
        if (isOver) sends.remove(id)
    }

    private val isOver get() = phase.value.let { it != Phase.PREPARING && it != Phase.SENDING }

    private fun laneOver(ended: PairedLane) {
        question.value = null
        when {
            // The rest arrived, but a green tick would say that everything did.
            ended.completed && leftOut.isNotEmpty() -> fail(leftOut)
            ended.completed -> settle(Phase.DONE)
            ended.cancelled -> settle(Phase.CANCELLED)
            else -> fail(ended.failure.orEmpty())
        }
    }

    private fun fail(why: String) {
        failure = why
        settle(Phase.FAILED)
        // Put away, a send that fails has nobody to tell; its notification has just gone.
        if (!watched) notifyFailure()
    }

    private fun settle(end: Phase) {
        phase.value = end
        if (!watched) sends.remove(id)
    }

    private fun notifyFailure() {
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, str(R.string.main_quick_channel), NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        manager.notify(
            NOTIFICATION_ID_BASE + (id % 100).toInt(),
            NotificationCompat.Builder(app, CHANNEL_ID)
                .setContentTitle(str(R.string.main_quick_failed, peer.displayName))
                .setContentText(failure)
                .setStyle(NotificationCompat.BigTextStyle().bigText(failure))
                .setSmallIcon(R.mipmap.ic_launcher)
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        app, 4, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                    )
                )
                .build(),
        )
    }

    companion object {
        private const val CHANNEL_ID = "quick_send_failed"
        private const val NOTIFICATION_ID_BASE = 9740

        private val nextId = AtomicLong(0)
        private val main = Handler(Looper.getMainLooper())
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        // Oldest first.
        private val sends = LinkedHashMap<Long, QuickSend>()

        fun start(app: Application, peer: PairedPeer, uris: List<Uri>): QuickSend =
            QuickSend(app, peer).also {
                sends[it.id] = it
                it.start(uris)
            }

        fun find(id: Long): QuickSend? = sends[id]

        /**
         * The send whose dialog the transfer notification opens: one with a question first, else
         * the one whose lane the notification describes. Null for any other transfer.
         */
        fun forNotification(lanes: List<PairedLane>): QuickSend? {
            sends.values.firstOrNull { it.question.value != null }?.let { return it }
            val shown = lanes.firstOrNull { it.state == PairedLane.State.RUNNING } ?: lanes.firstOrNull()
            return shown?.let { lane -> sends.values.firstOrNull { it.lane === lane } }
        }
    }
}
