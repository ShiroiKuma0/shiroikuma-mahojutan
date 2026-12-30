package dev.spiegl.flyingcarpet

import android.app.Application
import android.content.Context
import android.content.IntentFilter
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Socket

// Fork: the app-level half of paired devices — what runs, when, and who decides.
//
// Paired.kt is the protocol; this is the orchestration. It owns three things:
//
//   * the presence responder, which holds the UDP port and answers probes,
//   * the listener, which holds the TCP port and serves whoever connects,
//   * the send path, which is one call and needs nothing from the far device.
//
// Both run while the app is open, which is already enough to remove the mode, the password
// and the arming step from a transfer; PresenceService runs the same controller with the
// app closed, behind the "Stay reachable" switch. Keys are pairwise (Pairing.kt), so every
// probe, handshake and hotspot here is keyed to the one peer it concerns.

/** How long a scan listens. Long enough for a /21 sweep's chunk delays plus the replies. */
private const val SCAN_WINDOW_MS = 1500L
/** This phone's own end of the cable's reverse tunnel (see [Cable]). */
private const val LOOPBACK = "127.0.0.1"

/** A control request's read deadline: an answer takes well under a second when there is one. */
private const val CONTROL_TIMEOUT_MS = 5000

// The link watch. The first look waits until file data is certainly flowing, since the rate
// the PC reports is that of the last frames it saw; the confirming look follows shortly, and
// after a clean bill it looks again now and then for as long as the transfer runs.
private const val LINK_FIRST_CHECK_MS = 5000L
private const val LINK_CONFIRM_MS = 3000L
private const val LINK_RECHECK_MS = 20000L

class PairedController(
    private val context: Context,
    private val viewModel: MainViewModel,
) {
    val pairing = Pairing(context)


    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val app: Application get() = context.applicationContext as Application
    private var responder: PresenceResponder? = null
    private var responderJob: Job? = null
    private var listener: PairedListener? = null
    private var listenerJob: Job? = null
    private var wakeAdvertiser: WakeAdvertiser? = null
    private var beaconing = false

    /** Where a transfer that arrives unasked should land. Null means "refuse and say why". */
    var receiveDirProvider: () -> Uri? = { null }

    /** Told about every transfer that lands, so the screen can say what arrived. */
    var onArrival: (PairedOffer) -> Unit = {}

    /** Fork: told when a send of this controller gets its lane, and when that lane is over. */
    var onLaneStart: (PairedLane) -> Unit = {}
    var onLaneEnd: (PairedLane) -> Unit = {}

    val isPaired: Boolean get() = pairing.isPaired

    private fun identity(): LocalIdentity = LocalIdentity(
        deviceId = pairing.deviceIdBytes,
        name = pairing.name,
        os = PeerOs.ANDROID,
        // Honest rather than aspirational: this device only accepts a transfer nobody
        // touches while it is actually listening, which for now means while the app is open.
        unattended = pairing.shouldServe && listenerJob?.isActive == true,
    )

    /** The presence keys, one per peer and one per unclaimed code, as the store now stands. */
    private fun presenceRing(): KeyRing = pairing.keyRing().forPresence()

    /** The presence keys a probe goes out under: the peers' only. */
    private fun probeKeys(): List<PairKey> = presenceRing().keys.filter { !it.isPending }

    /**
     * A device has just proved it holds one of our keys — by answering presence, or by
     * completing a handshake. Records it as the peer that key belongs to, and if the key
     * was a code this device showed, the code is spent.
     */
    private fun claim(pairKey: ByteArray, peer: PairedPeer) {
        pairing.claim(pairKey, peer)
    }

    /**
     * Brings presence and the listener up, or takes them down to match the store. Idempotent,
     * so it can simply be called after anything that might have changed the group.
     */
    init {
        // A paired device that hears a knock while idle answers it. Nothing else in the app
        // has a reason to, so this is set once and left.
        viewModel.onIdlePeerContact = { peerOs, peerId ->
            armForIncomingHotspot(peerId, PeerOs.fromLabel(peerOs))
        }
    }

    fun start() {
        stop()
        if (!pairing.shouldServe) return
        val endpoint = presenceEndpoint(context)
        if (endpoint == null) {
            // Named rather than vague: mobile data is not a local network, and a phone with
            // Wi-Fi off looks identical to one with a broken feature otherwise.
            viewModel.outputText(
                str(R.string.pair_ctl_no_network_listen)
            )
            return
        }
        val paired = PairedListener()
        listener = paired
        listenerJob = scope.launch {
            try {
                // One coroutine per connection, and in the controller's scope rather than
                // under this one: several devices may send at once, and a transfer under
                // way must outlive the listener that accepted it — stop() cancels the
                // listener every time the app leaves the screen.
                paired.listen { socket -> scope.launch { serveOne(socket) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Port already taken is the realistic case — a second copy of the app. Say
                // so rather than be silently unreachable, which is the exact failure this
                // feature exists to remove.
                viewModel.outputText(
                    str(R.string.pair_ctl_cannot_listen, e.message.orEmpty(), PRESENCE_PORT)
                )
            }
        }

        // The second half of "a server is running": a paired device has to be reachable when
        // the LAN cannot carry a signal between two clients — hostile corporate Wi-Fi, or no
        // network at all (白い熊, 2026-09-11). Advertising is the cheap direction; the sender
        // does the scanning, and only when a pill is tapped.
        startBleBeacon()

        val presence = PresenceResponder(context, ::presenceRing, identity())
        responder = presence
        responderJob = scope.launch {
            try {
                presence.run(endpoint) { peer -> rememberSeen(peer) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Paired", "Presence is not running: ${e.message}")
            }
        }
    }

    /**
     * Advertises the fork's GATT service while idle, so a paired sender can find this device
     * with no network at all. The GATT server itself is already up from app start
     * (MainActivity.initializeBluetooth); this only opens the advertising window that used to
     * be opened per transfer.
     */
    private fun startBleBeacon() {
        if (!viewModel.bluetooth.active || viewModel.transferIsRunning) return
        try {
            viewModel.bluetooth.bluetoothReceiver.waitingForConnection = true
            viewModel.bluetooth.advertise()
            beaconing = true
        } catch (e: Exception) {
            Log.i("Paired", "Could not advertise as a paired device: ${e.message}")
        }
    }

    private fun stopBleBeacon() {
        if (!beaconing) return
        beaconing = false
        try {
            viewModel.bluetooth.stopAdvertising()
        } catch (e: Exception) {
            Log.i("Paired", "Could not stop advertising: ${e.message}")
        }
    }

    fun stop() {
        stopBleBeacon()
        wakeAdvertiser?.stop()
        wakeAdvertiser = null
        responder?.cancel()
        listener?.cancel()
        scope.launch {
            responderJob?.cancelAndJoin()
            listenerJob?.cancelAndJoin()
        }
        responder = null
        listener = null
        responderJob = null
        listenerJob = null
    }

    /**
     * A paired device has just told us where it is — or a device has just claimed a code
     * this one showed. Adds it if it is new.
     *
     * That last part is what makes pairing symmetric: the device that *showed* the code only
     * ever answers probes, and this is the moment it learns who scanned it. Completing a
     * presence exchange means holding the key, which is the only credential this feature
     * has, so hearing a device is exactly as good a reason to list it as finding one.
     */
    private fun rememberSeen(peer: DiscoveredPeer) {
        val key = pairing.keyRing().pairKeyBehind(peer.presenceKey) ?: return
        claim(
            key,
            PairedPeer(
                deviceId = peer.deviceId,
                name = peer.name,
                os = peer.os.label,
                lastIp = peer.ip,
                lastSeen = System.currentTimeMillis() / 1000,
                autoAccept = true,
                receiveDir = receiveDirProvider()?.toString(),
            )
        )
    }

    /**
     * Asks who is there. The only thing here that ever shouts, and only while a device list
     * is on screen. A silent first pass is followed by a subnet sweep, which is what rescues
     * 白い熊's own /21 where multicast is dropped between clients.
     */
    suspend fun scan(): List<DiscoveredPeer> = scanFor(null)

    /**
     * Asks for one device, or for all of them. A targeted look goes out under that device's
     * key alone, so it need not wake every other peer.
     */
    private suspend fun scanFor(deviceId: String?): List<DiscoveredPeer> {
        val keys = probeKeys().filter { key ->
            deviceId == null || key.deviceId?.let { base32Encode(it) } == deviceId
        }
        if (keys.isEmpty()) {
            viewModel.outputText(
                if (deviceId == null) str(R.string.pair_ctl_nothing_to_look_for)
                else str(R.string.pair_no_key)
            )
            return emptyList()
        }
        val endpoint = presenceEndpoint(context)
        if (endpoint == null) {
            viewModel.outputText(
                str(R.string.pair_ctl_no_network_look)
            )
            return emptyList()
        }
        // Says which network is being searched. Without this a scan that finds nothing is
        // indistinguishable from a broken feature — which is exactly how the interface bug
        // presented (白い熊, 2026-09-11): every probe went out on the carrier's interface and
        // the log said nothing at all.
        viewModel.outputText(
            str(
                R.string.pair_ctl_looking_on, endpoint.nic.name,
                "${endpoint.ip.hostAddress}/${endpoint.prefixLength}",
            )
        )
        var found = presenceProbe(keys, identity(), endpoint, SCAN_WINDOW_MS, sweep = false)
        if (found.size < keys.size) {
            found = presenceProbe(keys, identity(), endpoint, SCAN_WINDOW_MS, sweep = true)
        }
        viewModel.outputText(
            if (found.isEmpty()) {
                str(R.string.pair_ctl_none_answered)
            } else {
                str(
                    R.string.pair_ctl_found, found.size,
                    found.joinToString(", ") { it.name.ifEmpty { str(R.string.pair_ctl_unnamed) } },
                )
            }
        )
        for (peer in found) {
            val key = pairing.keyRing().pairKeyBehind(peer.presenceKey) ?: continue
            claim(
                key,
                PairedPeer(
                    deviceId = peer.deviceId,
                    name = peer.name,
                    os = peer.os.label,
                    lastIp = peer.ip,
                    lastSeen = System.currentTimeMillis() / 1000,
                    // A peer that has just completed a presence exchange holds the key,
                    // which is the only credential this feature has. Starting it trusted is
                    // the feature; having to switch each device on by hand is not.
                    // Revocable per peer afterwards.
                    autoAccept = true,
                    // Seeded from the main screen's "Receive in …" folder, so a device works
                    // the moment it is paired instead of refusing its first transfer for
                    // want of a setting nobody knew to make. upsertPeer keeps whatever is
                    // already stored, so this only ever applies to a new device.
                    receiveDir = receiveDirProvider()?.toString(),
                )
            )
        }
        return found
    }

    // ── the hotspot route ─────────────────────────────────────────────────────────────────

    /**
     * A paired transfer over a hotspot, for when there is no network to share. Both ends
     * derive the same Wi-Fi credential from the group key, so nothing is exchanged — but
     * unlike the network route this still needs a tap on the far device, because until the
     * access point exists there is no channel through which to ask for one.
     *
     * [sending] decides which half this device plays; the peer's OS decides which one raises
     * the access point, through the same `isHosting()` the ordinary hotspot flow uses.
     */
    /**
     * Asks a paired device to raise its hotspot, over whichever channel reaches it.
     *
     * The LAN first because it is instant and costs no radio, then Bluetooth — and Bluetooth
     * is the one that matters (白い熊, 2026-09-11): the hotspot route exists precisely for the
     * networks where the LAN cannot carry a signal between two clients, or where there is no
     * LAN at all. A control channel that only works on a friendly network would be missing
     * exactly the case it was built for.
     *
     * Returns true if the peer was reached and agreed. False is not fatal — the caller joins
     * anyway, because the peer may be raising one for its own reasons.
     */
    private suspend fun askPeerToHost(peer: PairedPeer, key: ByteArray): Boolean {
        val address = peer.lastIp ?: locate(peer.deviceId)
        if (address != null) {
            viewModel.outputText(str(R.string.pair_ctl_asking_hotspot, peer.displayName))
            if (requestOverLan(peer, address, key)) return true
            viewModel.outputText(str(R.string.pair_ctl_trying_bluetooth))
        } else {
            viewModel.outputText(
                str(R.string.pair_ctl_unreachable_trying_bluetooth, peer.displayName)
            )
        }
        return wakeOverBluetooth()
    }

    /**
     * One authenticated control connection: handshake, ask, hear the answer, hang up.
     *
     * A lane of its own that is never entered in the registry: it moves no files and is gone
     * in a moment, and it must never share state with the hotspot transfer that follows it —
     * which, being a lane, it now cannot.
     */
    private suspend fun requestOverLan(
        peer: PairedPeer,
        address: String,
        key: ByteArray,
    ): Boolean {
        val lane = PairedLane(
            app,
            sending = true,
            peerId = peer.deviceId,
            peerName = peer.displayName,
            log = viewModel::outputText,
        )
        // Read for the offer only — how many files and how large — so the far device can
        // refuse a transfer it would refuse anyway before raising a hotspot for it. The
        // streams stay where they are: the transfer itself runs on the single slot.
        lane.files = viewModel.files
        return try {
            if (!lane.connectToPairedPeer(address)) return false
            lane.mode = Mode.Sending
            lane.psk = derivePairedPsk(key)
            lane.pairedSession = PairedSession(
                key = key,
                sending = true,
                localId = pairing.deviceId,
                localName = pairing.name,
                peerName = peer.displayName,
                request = REQUEST_RAISE_HOTSPOT,
            )
            lane.run()
            // run() only returns normally if it ran a whole transfer, which a request must
            // never do.
            false
        } catch (e: HotspotRequested) {
            pairing.noteSeen(peer.deviceId, address)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i("Paired", "LAN hotspot request failed: ${e.message}")
            false
        } finally {
            lane.close()
        }
    }

    // ── control requests (the narrow-channel dialog, LinkDoctor.kt) ───────────────────────

    /**
     * One question to a paired device, and its answer: the connection a send opens, with a
     * request in the offer instead of files. Null when the device did not answer — off,
     * mid-reconnect, or running a build that does not know the question.
     *
     * Silent, and bounded: this is asked every few seconds while a transfer runs, so it writes
     * nothing to the log and never waits long on a device that has gone quiet.
     */
    private suspend fun control(peer: PairedPeer, request: Long): String? {
        val key = pairing.keyFor(peer.deviceId) ?: return null
        // Read afresh: a reconnect can hand the PC a new address, and noteSeen() records it.
        val address = (pairing.findPeer(peer.deviceId) ?: peer).lastIp ?: return null
        val lane = PairedLane(
            app,
            sending = true,
            peerId = peer.deviceId,
            peerName = peer.displayName,
            log = { },
        )
        return try {
            if (!lane.connectToPairedPeer(address)) return null
            lane.client.soTimeout = CONTROL_TIMEOUT_MS
            lane.mode = Mode.Sending
            lane.psk = derivePairedPsk(key)
            lane.pairedSession = PairedSession(
                key = key,
                sending = true,
                localId = pairing.deviceId,
                localName = pairing.name,
                peerName = peer.displayName,
                request = request,
            )
            lane.run()
            null
        } catch (e: ControlAnswered) {
            e.answer
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i("Paired", "Control request $request to ${peer.displayName} failed: ${e.message}")
            null
        } finally {
            lane.close()
        }
    }

    /** How the paired device's Wi-Fi link looks right now; null when it did not say. */
    suspend fun linkStatus(peer: PairedPeer): LinkState? =
        control(peer, REQUEST_LINK_STATUS)?.let { LinkState.parse(it) }

    /** Tells the paired device to reconnect its Wi-Fi. */
    suspend fun reassociate(peer: PairedPeer): ControlReply =
        ControlReply.parse(control(peer, REQUEST_REASSOCIATE))

    /** Tells the paired device to send again what it was sending when the transfer was cut. */
    suspend fun askResend(peer: PairedPeer): ControlReply =
        ControlReply.parse(control(peer, REQUEST_RESEND))

    /** Looks for the device again, for when a reconnect has moved its address. */
    suspend fun relocate(peer: PairedPeer): Boolean {
        val fresh = locate(peer.deviceId) ?: return false
        pairing.noteSeen(peer.deviceId, fresh)
        return true
    }

    /**
     * A lane has finished: if it was the fastest these two devices have managed in that
     * direction, remember it. It is what the speed check holds a slow transfer up against.
     * Counted from the first file to the last, files the other device already had left out.
     */
    private fun noteSpeed(lane: PairedLane) {
        // The speed book is what Wi-Fi is held up against; the cable would only flatter it.
        if (lane.overCable) return
        val id = lane.peerId ?: return
        val totals = lane.totals ?: return
        SpeedBook.record(
            app, id, lane.sending, totals.bytesDone,
            (System.currentTimeMillis() - totals.start) / 1000.0,
        )
    }

    /**
     * Watches one running lane's link, and raises the narrow-channel dialog if the PC's hop
     * of it is narrow. Returns when it has raised one, or when the lane is over.
     *
     * Two readings a few seconds apart, both narrow, before anything is said: the driver
     * reports the last frame it saw, and a dialog this loud must not be raised by one ACK.
     */
    private suspend fun watchLink(lane: PairedLane) {
        // No access point is in the way of a cable.
        if (lane.overCable) return
        // An incoming lane does not know its caller until the offer has been read.
        var waited = 0
        while (lane.peerId == null || lane.state != PairedLane.State.RUNNING) {
            if (lane.state == PairedLane.State.DONE || lane.cancelled || waited > 120) return
            kotlinx.coroutines.delay(500)
            waited++
        }
        val peer = lane.peerId?.let { pairing.findPeer(it) } ?: return
        // Only the Linux build answers; a phone would take the question for a transfer.
        if (PeerOs.fromLabel(peer.os) != PeerOs.LINUX) return
        kotlinx.coroutines.delay(LINK_FIRST_CHECK_MS)
        while (lane.state == PairedLane.State.RUNNING && !lane.cancelled) {
            if (LinkDoctor.snoozed(peer.deviceId)) return
            val first = linkStatus(peer)?.takeIf { it.isNarrowFor(lane.sending) }
            if (first != null) {
                kotlinx.coroutines.delay(LINK_CONFIRM_MS)
                val second = linkStatus(peer)?.takeIf { it.isNarrowFor(lane.sending) }
                if (second != null && lane.state == PairedLane.State.RUNNING && !lane.cancelled) {
                    lane.outputText(str(R.string.pair_ctl_narrow_line, second.sentence(peer.displayName, lane.sending)))
                    LinkDoctor.raise(peer, lane, second)
                    return
                }
            }
            kotlinx.coroutines.delay(LINK_RECHECK_MS)
        }
    }

    /**
     * Makes this device visible to the peer's standing scan, which is all the wake needs to
     * be: the peer's own GATT server does the rest through gotPeer().
     */
    private fun wakeOverBluetooth(): Boolean {
        if (!viewModel.bluetooth.active) {
            viewModel.outputText(
                str(R.string.pair_ctl_bluetooth_off)
            )
            return false
        }
        viewModel.bluetooth.bluetoothReceiver.waitingForConnection = true
        viewModel.bluetooth.advertise()
        viewModel.bluetooth.scan()
        return true
    }

    fun overHotspot(peer: PairedPeer, sending: Boolean, receiveDir: Uri?, onFinished: () -> Unit) {
        val key = pairing.keyFor(peer.deviceId)
        if (key == null) {
            viewModel.outputText(str(R.string.pair_ctl_no_key_for, peer.displayName))
            onFinished()
            return
        }
        // A hotspot takes the radio the lanes are running on. Refused here as well as on the
        // screen, because the doorbell and the "Stay reachable" service arrive without one.
        if (lanesBlockHotspot()) {
            viewModel.cleanUpUi()
            onFinished()
            return
        }
        val peerOs = PeerOs.fromLabel(peer.os)
        val resolved = when (peerOs) {
            PeerOs.ANDROID -> Peer.Android
            PeerOs.IOS -> Peer.iOS
            PeerOs.LINUX -> Peer.Linux
            PeerOs.MACOS -> Peer.macOS
            PeerOs.WINDOWS -> Peer.Windows
            null -> {
                viewModel.outputText(str(R.string.pair_ctl_unknown_os, peer.displayName))
                onFinished()
                return
            }
        }
        // Presence is what holds the Wi-Fi in a state the hotspot machinery is about to take
        // over, and its MulticastLock has nothing to listen to once this device leaves the
        // network. Drop it before the access point goes up rather than fighting it.
        stop()
        // Ring the doorbell, if this device has been told to. Best-effort in the strictest
        // sense: it is not waited on, nothing depends on it, and a failure is silent because
        // the tap on the far device is the fallback and is what happens anyway.
        ringWakeBell(key, sending)
        viewModel.peer = resolved
        viewModel.mode = if (sending) Mode.Sending else Mode.Receiving
        viewModel.connectionMode = ConnectionMode.Hotspot
        // The hotspot route knows its peer up front, so the folder can be chosen here.
        val destination = if (sending) null else {
            peer.receiveDir?.let(Uri::parse) ?: receiveDir
        }
        if (destination != null) viewModel.receiveDir = destination
        // Sampled before arming, for the same reason as serveOne: the receiving half of a
        // paired hotspot transfer asks decide() from inside the transfer this arms.
        val alreadyBusy = viewModel.transferIsRunning
        viewModel.pairedSession = PairedSession(
            key = key,
            sending = sending,
            overHotspot = true,
            localId = pairing.deviceId,
            localName = pairing.name,
            peerName = peer.displayName,
            decide = { offer -> decide(offer, alreadyBusy) },
        )
        viewModel.transferIsRunning = true
        viewModel.outputText(
            str(R.string.pair_ctl_setting_up_hotspot, peer.displayName)
        )
        if (sending) {
            // Signal first, then join. joinHotspot() polls for the access point for twenty
            // seconds, which comfortably covers the few it takes the peer to raise one — so
            // there is nothing to sequence and no callback to wait on.
            scope.launch {
                askPeerToHost(peer, key)
                withContext(Dispatchers.Main) {
                    rearmForHotspot(peer, key, sending = true)
                    viewModel.connectToPeer()
                    onFinished()
                }
            }
            return
        }
        viewModel.connectToPeer()
        onFinished()
    }

    /**
     * Puts the ViewModel back into the paired-hotspot shape after the control connection has
     * used it for something else. Cheap, and it keeps the two uses from sharing state by
     * accident — the control connection's session must never be the one the transfer runs on.
     */
    private fun rearmForHotspot(peer: PairedPeer, key: ByteArray, sending: Boolean) {
        viewModel.mode = if (sending) Mode.Sending else Mode.Receiving
        viewModel.connectionMode = ConnectionMode.Hotspot
        viewModel.pairedSession = PairedSession(
            key = key,
            sending = sending,
            overHotspot = true,
            localId = pairing.deviceId,
            localName = pairing.name,
            peerName = peer.displayName,
            decide = { offer -> decide(offer, false) },
        )
        viewModel.transferIsRunning = true
    }

    /**
     * The far end of a hotspot request: raise one, with nothing tapped here.
     *
     * Reached two ways — a control connection over the LAN, or a paired device making contact
     * over Bluetooth while this one was only advertising. Both arrive at the same place,
     * because which side hosts is decided by `isHosting()` from the peer's OS, not by how the
     * request got here.
     */
    fun hostForPairedPeer(senderId: String?, senderOs: PeerOs?) {
        if (armForIncomingHotspot(senderId, senderOs)) viewModel.connectToPeer()
    }

    /**
     * Arms this device as the far end of a hotspot request, without driving it. The Bluetooth
     * path needs exactly this and no more: `gotPeer()` calls `connectToPeer()` itself a moment
     * later, and doing it here as well would raise two access points.
     */
    fun armForIncomingHotspot(senderId: String?, senderOs: PeerOs?): Boolean {
        if (lanesBlockHotspot()) return false
        // The credentials are derived per pair, so a caller that did not say who it is
        // cannot be hosted for — there is no key to derive them from.
        val peer = senderId?.let { pairing.findPeer(it) }
        val key = peer?.let { pairing.keyFor(it.deviceId) }
        if (peer == null || key == null) {
            viewModel.outputText(
                str(R.string.pair_ctl_hotspot_unpaired)
            )
            return false
        }
        val os = senderOs ?: PeerOs.fromLabel(peer.os) ?: PeerOs.ANDROID
        val destination = peer.receiveDir?.let(Uri::parse) ?: receiveDirProvider()
        if (destination == null) {
            viewModel.outputText(
                str(R.string.pair_ctl_hotspot_no_directory)
            )
            return false
        }
        // Presence and a hotspot cannot both have the radio.
        stop()
        viewModel.peer = when (os) {
            PeerOs.ANDROID -> Peer.Android
            PeerOs.IOS -> Peer.iOS
            PeerOs.LINUX -> Peer.Linux
            PeerOs.MACOS -> Peer.macOS
            PeerOs.WINDOWS -> Peer.Windows
        }
        viewModel.receiveDir = destination
        rearmForHotspot(peer, key, sending = false)
        viewModel.outputText(str(R.string.pair_ctl_sending_over_hotspot, peer.displayName))
        return true
    }

    /**
     * Advertises for a short while that this device is about to raise or join a hotspot, so a
     * paired device that is listening can take the other half without being touched.
     *
     * Deliberately fire-and-forget. Bluetooth is the part of this app with the longest list of
     * ways to fail on these phones, so nothing here is allowed to hold up, or fail, a transfer
     * that would otherwise work with one extra tap.
     */
    private fun ringWakeBell(key: ByteArray, sending: Boolean) {
        if (!pairing.bleWake) return
        val advertiser = WakeAdvertiser(context)
        val started = try {
            advertiser.start(derivePresenceKey(key), pairing.deviceIdBytes, sending)
        } catch (e: Exception) {
            Log.w("Paired", "Could not ring: ${e.message}")
            false
        }
        if (!started) return
        wakeAdvertiser = advertiser
        scope.launch {
            // Long enough for the other device's low-power scan to see it, short enough that
            // a forgotten advertisement is not left running for the rest of the day.
            kotlinx.coroutines.delay(WAKE_ADVERTISE_MS)
            advertiser.stop()
            if (wakeAdvertiser === advertiser) wakeAdvertiser = null
        }
    }

    /**
     * Whether lanes are in the way of a hotspot, saying so if they are. The other half of the
     * exclusion is in sendTo() and decide(): no lane starts while the single slot is busy.
     */
    private fun lanesBlockHotspot(): Boolean {
        if (!TransferLanes.anyActive) return false
        viewModel.outputText(
            str(R.string.pair_ctl_lanes_block_hotspot)
        )
        return true
    }

    /** Finds one device now, for when its remembered address did not answer. */
    private suspend fun locate(deviceId: String): String? =
        scanFor(deviceId).find { it.deviceId == deviceId }?.ip

    // ── receiving ─────────────────────────────────────────────────────────────────────────

    /**
     * Whether to take one offer, and where to put it.
     *
     * [lane] is the lane the offer arrived on, or null for the receiving half of a paired
     * hotspot transfer, which runs on the single slot. That half passes [alreadyBusy],
     * sampled *before* it armed the transfer, and that is not a nicety — reading
     * `transferIsRunning` in here refused every paired receive that ever happened (白い熊,
     * 2026-09-11, "The other device is busy with another transfer"): the caller sets the flag
     * and then runs the transfer, and the offer exchange sits inside that transfer, so the
     * guard was always looking at the very transfer it was being asked about.
     *
     * A lane has no such problem. It does not touch the single slot's flag, so "is this
     * device busy" is asked of the registry, here, at the moment the answer goes on the wire.
     */
    private fun decide(offer: PairedOffer, alreadyBusy: Boolean, lane: PairedLane? = null): Verdict {
        if (alreadyBusy) return Verdict.Refuse(Refusal.BUSY)
        val peer = pairing.findPeer(offer.deviceId)
        // Holding the key is necessary but not sufficient: 白い熊 gets the last word on which
        // of their own devices may write here without being asked.
        if (peer == null || !peer.autoAccept) return Verdict.Refuse(Refusal.NOT_ALLOWED)
        if (offer.request == REQUEST_RAISE_HOTSPOT) {
            // Asked to leave this network for a hotspot: not while anything is running on
            // it, and not while the single slot is already spoken for.
            if (TransferLanes.anyActive || TransferLanes.primaryRunning) {
                return Verdict.Refuse(Refusal.BUSY)
            }
        }
        val ceiling = pairing.autoAcceptMaxBytes
        if (ceiling > 0 && offer.totalBytes > ceiling) return Verdict.Refuse(Refusal.TOO_LARGE)
        // This device's own directory first, then whatever the main screen is pointing at. The
        // fallback matters: a peer paired before per-device directories existed has none stored.
        val destination = peer.receiveDir?.let(Uri::parse) ?: receiveDirProvider()
            ?: return Verdict.Refuse(Refusal.NO_DESTINATION)
        if (lane != null && offer.request == REQUEST_TRANSFER) {
            // Last, so that a lane is only ever entered for a transfer that is going to
            // happen. The registry says no when the lanes are full, or when a hotspot or
            // password-mode transfer holds the single slot.
            lane.peerId = offer.deviceId
            lane.peerName = peer.displayName
            if (!TransferLanes.admitIncoming(lane)) return Verdict.Refuse(Refusal.BUSY)
        }
        return Verdict.Accept(destination)
    }

    private suspend fun serveOne(socket: Socket) {
        // The destination is deliberately NOT chosen here: it depends on which device is
        // calling, and that is not known until its offer has been read — inside the transfer,
        // after the handshake has proved it holds the key. decide() picks it then, and enters
        // the lane in the registry at the same moment. The key itself is chosen by the hello,
        // from the ring as it stands when the call arrives.
        val lane = PairedLane(
            app,
            sending = false,
            peerId = null,
            peerName = "",
            log = viewModel::outputText,
        )
        lane.client = socket
        lane.mode = Mode.Receiving
        // Through the cable's tunnel the caller arrives from this phone's own loopback.
        lane.overCable = socket.inetAddress?.isLoopbackAddress == true
        lane.holdLog()
        val session = PairedSession(
            key = null,
            sending = false,
            localId = pairing.deviceId,
            localName = pairing.name,
            ring = { pairing.keyRing() },
            onClaimed = { caller, name ->
                claim(
                    caller.key.key,
                    PairedPeer(
                        deviceId = caller.deviceId,
                        name = name,
                        os = caller.os.label,
                        // Never the tunnel's end: a caller on the cable arrives from this
                        // phone's own loopback, which is no address to send to later.
                        lastIp = reachableAddress(socket.inetAddress?.hostAddress),
                        lastSeen = System.currentTimeMillis() / 1000,
                        autoAccept = true,
                        receiveDir = receiveDirProvider()?.toString(),
                    )
                )
            },
            decide = { offer -> decide(offer, alreadyBusy = false, lane = lane) },
            onCable = { offer ->
                // Only from the tunnel, and only from a device paired with this one — the
                // handshake has already proved it holds that device's key.
                if (lane.overCable && pairing.findPeer(offer.deviceId) != null) {
                    Cable.heard(offer.deviceId)
                    true
                } else {
                    false
                }
            },
        )
        lane.pairedSession = session
        lane.job = kotlin.coroutines.coroutineContext[Job]
        // The same watch a send gets; it waits by itself until the offer has named the caller.
        val watcher = scope.launch { watchLink(lane) }
        try {
            lane.run()
            noteSpeed(lane)
            session.offer?.let { onArrival(it) }
        } catch (e: HotspotRequested) {
            // Not a failure: the control connection did its job. Let go of it, then raise the
            // access point the peer is waiting for.
            lane.close()
            val offer = e.offer
            // The OS is not in the offer — it is looked up from the paired store by id, which
            // is where it was recorded when the device was found.
            hostForPairedPeer(offer?.deviceId, null)
        } catch (e: ControlAnswered) {
            // A cable request, answered. Nothing to say.
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Paired", "Transfer from ${socket.inetAddress} ended: ${e.message}")
            // On screen only once the transfer was taken. A connection that never got that
            // far — a stale key, a refusal — is the other device's news, and it has said so
            // there.
            if (lane.state == PairedLane.State.RUNNING && !lane.cancelled) {
                lane.outputText(str(R.string.pair_transfer_error, e.message.orEmpty()))
            }
        } finally {
            // Whatever is still held: said for a stranger on the network, as before; dropped
            // for the tunnel, where the desktop tries each paired key in turn to find out
            // which phone hangs on its cable, and the wrong ones fail here by design.
            lane.releaseLog(!lane.overCable)
            watcher.cancel()
            lane.close()
            TransferLanes.finish(lane)
        }
    }

    // ── sending ───────────────────────────────────────────────────────────────────────────

    /**
     * Sends to a paired device. The caller has already put the selection into the ViewModel,
     * exactly as the file picker does; this takes it out again and into a lane of its own, so
     * the screen is free for the next selection while this one is still on its way.
     *
     * The lane starts at once unless that device already has a transfer with this one, or
     * four are already running — then it waits its turn, on screen, with its own Cancel.
     *
     * The remembered address is tried first and a scan is the fallback, not the other way
     * round: a unicast packet reaches a phone whose Wi-Fi driver is filtering broadcast,
     * which is the state a phone sitting on a desk is in nearly all of the time. When the
     * address is stale — DHCP moved the peer — the failure is indistinguishable from the
     * device being off, so a failed connect looks again rather than giving up.
     */
    fun sendTo(peer: PairedPeer, awaitCable: Boolean = false, onFinished: () -> Unit) {
        // The selection moves into the lane, and the ViewModel gets fresh, empty lists: the
        // next pick must not reach into a transfer that is already running.
        val files = viewModel.files
        val streams = viewModel.fileStreams
        val paths = viewModel.filePaths
        viewModel.files = mutableListOf()
        viewModel.fileStreams = mutableListOf()
        viewModel.filePaths = mutableListOf()
        startSend(peer, files, streams, paths, awaitCable, onFinished)
    }

    /**
     * Sends [files] to [peer] again, after a transfer of them was cut — the narrow-channel
     * dialog's "Restart the transfer". The streams of the cut transfer are closed and half
     * read, so each file is opened afresh; the selection on the main screen is not touched.
     */
    fun sendAgain(peer: PairedPeer, files: List<FileToSend>, paths: List<String>) {
        val reopened = mutableListOf<FileToSend>()
        val streams = mutableListOf<java.io.InputStream>()
        try {
            for (file in files) {
                val (again, stream) = openToSend(app, file.document)
                    ?: throw Exception(str(R.string.pair_ctl_cannot_reopen, file.name ?: str(R.string.pair_arrival_a_file)))
                reopened.add(again)
                streams.add(stream)
            }
        } catch (e: Exception) {
            streams.forEach { runCatching { it.close() } }
            viewModel.outputText(str(R.string.pair_ctl_restart_failed, e.message.orEmpty()))
            return
        }
        startSend(peer, reopened, streams, paths.toMutableList()) { }
    }

    /**
     * A quick target sends the instant the app opens, before the desktop's next three-second
     * request could say that this phone is on its cable, and would take the Wi-Fi beside a
     * plugged-in cable. So while a computer is on the USB port, give that request time to come.
     */
    private suspend fun awaitCable(peer: PairedPeer) {
        if (Cable.isOn(peer.deviceId) || PeerOs.fromLabel(peer.os) != PeerOs.LINUX) return
        // Sticky, so a null receiver only reads the present state. False on a plain charger.
        val usb = app.registerReceiver(null, IntentFilter("android.hardware.usb.action.USB_STATE"))
        if (usb?.getBooleanExtra("connected", false) != true) return
        withTimeoutOrNull(4_500L) {
            while (!Cable.isOn(peer.deviceId)) delay(100L)
        }
    }

    private fun startSend(
        peer: PairedPeer,
        files: MutableList<FileToSend>,
        streams: MutableList<java.io.InputStream>,
        paths: MutableList<String>,
        awaitCable: Boolean = false,
        onFinished: () -> Unit,
    ) {
        val key = pairing.keyFor(peer.deviceId)
        if (key == null) {
            viewModel.outputText(str(R.string.pair_ctl_no_key_for, peer.displayName))
            streams.forEach { runCatching { it.close() } }
            onFinished()
            return
        }
        if (TransferLanes.primaryRunning) {
            viewModel.outputText(
                str(R.string.pair_ctl_primary_running, peer.displayName)
            )
            streams.forEach { runCatching { it.close() } }
            onFinished()
            return
        }
        val lane = PairedLane(
            app,
            sending = true,
            peerId = peer.deviceId,
            peerName = peer.displayName,
            log = viewModel::outputText,
            ask = { who, name, identical, moreFiles ->
                viewModel.askAboutExistingFile(who, name, identical, moreFiles)
            },
        )
        lane.files = files
        lane.fileStreams = streams
        lane.filePaths = paths
        lane.mode = Mode.Sending
        lane.psk = derivePairedPsk(key)
        lane.pairedSession = PairedSession(
            key = key,
            sending = true,
            localId = pairing.deviceId,
            localName = pairing.name,
            peerName = peer.displayName,
        )
        val count = lane.files.size
        val name = if (count == 1) lane.files[0].name else null
        onLaneStart(lane)
        if (TransferLanes.enqueue(lane)) {
            lane.outputText(
                if (name != null) str(R.string.pair_ctl_queued_named, name)
                else plural(R.plurals.pair_ctl_queued_files, count, count)
            )
        } else {
            lane.outputText(
                if (name != null) str(R.string.pair_ctl_sending_named, name)
                else plural(R.plurals.pair_ctl_sending_files, count, count)
            )
        }
        lane.job = scope.launch {
            try {
                TransferLanes.awaitTurn(lane)
                // The cable first, while the desktop says this phone hangs on it: no access
                // point in the way. Falls through to Wi-Fi when the tunnel does not answer.
                var connected = false
                if (awaitCable) awaitCable(peer)
                if (Cable.isOn(peer.deviceId)) {
                    lane.outputText(str(R.string.pair_cable_using))
                    connected = lane.connectToPairedPeer(LOOPBACK, CABLE_PHONE_PORT)
                    lane.overCable = connected
                }
                if (!connected) connected = peer.lastIp?.let { lane.connectToPairedPeer(it) } == true
                if (!connected) {
                    lane.outputText(str(R.string.pair_ctl_looking_for, peer.displayName))
                    val fresh = locate(peer.deviceId)
                    if (fresh != null && fresh != peer.lastIp) {
                        connected = lane.connectToPairedPeer(fresh)
                        if (connected) pairing.noteSeen(peer.deviceId, fresh)
                    }
                }
                if (!connected) {
                    throw Exception(
                        str(R.string.pair_ctl_could_not_reach, peer.displayName)
                    )
                }
                // Beside the transfer, never in its way: it asks the PC how its Wi-Fi link
                // looks, and says so loudly if that is what is holding the transfer back.
                val watcher = scope.launch { watchLink(lane) }
                try {
                    lane.run()
                    lane.completed = true
                    noteSpeed(lane)
                } finally {
                    watcher.cancel()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A cancelled lane fails on its closed socket; it has already said why.
                if (!lane.cancelled) {
                    lane.failure = e.message.orEmpty()
                    lane.outputText(str(R.string.pair_transfer_error, e.message.orEmpty()))
                }
            } finally {
                lane.close()
                TransferLanes.finish(lane)
                onLaneEnd(lane)
                onFinished()
            }
        }
    }
}
