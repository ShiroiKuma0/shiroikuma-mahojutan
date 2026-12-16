package dev.spiegl.flyingcarpet

import android.util.Log
import androidx.annotation.StringRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

// Fork: a transfer between two devices that already know each other.
//
// Written as extensions on TransferLane, the way Send.kt and Receive.kt are, so the whole
// existing pipeline is reused rather than reimplemented: the same preamble, the same Noise
// handshake, the same sendFile/receiveFile, the same conflict dialog, the same SAF cache.
// What changes is only what happens before it:
//
//   stock shared network        paired
//   -------------------------   -----------------------------------------------
//   generate a password         nothing; the pair key was agreed once, at pairing
//   show it / hand it over BLE  nothing
//   arm both devices            arm neither; the receiver has been listening all along
//   discover by role            connect straight to a known address
//   PBKDF2(password) → PSK      HMAC(pairKey) → PSK, no stretching needed
//
// Two additions to the wire, both spoken only between paired devices: the **hello**, in
// the clear between the preamble and the Noise handshake — who is calling and under which
// key, so the far end can pick its pair key before the handshake and say "not paired" or
// "different key" in words — and the **offer**, inside Noise before the file count. Every
// byte of the hello is recorded into the Noise prologue like the preamble is.
//
// The Rust twin is core/src/paired.rs and both exchanges below must match it exactly.
// Note that a paired transfer reports itself as ConnectionMode.SharedNetwork throughout:
// the two are symmetric in the same way, so confirmMode's existing shared-network branch is
// correct as it stands and no new connection mode has to be threaded through the app.

/**
 * Version 2 adds [PairedOffer.request], which is what lets a sender ask a paired device to
 * raise a hotspot rather than take files down this connection. Bumped rather than sneaked in:
 * an unknown version is rejected loudly, which is a far better failure than a field read out
 * of the wrong offset. Must match core/src/paired.rs.
 */
const val OFFER_VERSION = 2L

/** Take these files down this connection. */
const val REQUEST_TRANSFER = 0L
/**
 * "Raise your hotspot and listen on it — I will leave this network and join you."
 *
 * This is what makes the hotspot route need no tap on the far device (白い熊, 2026-09-11): a
 * device that is running its listener can simply be told. The reply is the ordinary
 * accept/refuse, so a device that will not host says so in the usual way.
 */
const val REQUEST_RAISE_HOTSPOT = 1L
/**
 * "What does your Wi-Fi link look like?" — answered by the desktop app with `key=value` lines
 * (core/src/linkstate.rs). Asked a few seconds into a transfer, because a narrow hop between
 * the access point and the PC is something only the PC's radio can see (白い熊, 2026-11-21).
 */
const val REQUEST_LINK_STATUS = 2L
/** "Reconnect your Wi-Fi." The reply comes first; the reconnect takes the connection down. */
const val REQUEST_REASSOCIATE = 3L
/** "Send me again what you were sending when the transfer was cut." */
const val REQUEST_RESEND = 4L
/**
 * "You are on the cable to me." Sent by the desktop every few seconds through the adb tunnel
 * it holds into this phone; taken only from a loopback connection, which is what a tunnel
 * delivers. See [Cable] and core/src/paired.rs.
 */
const val REQUEST_CABLE = 5L

/**
 * This phone's end of the desktop's reverse tunnel: 127.0.0.1 on this port reaches the
 * desktop's paired listener. Must match `CABLE_PHONE_PORT` in core/src/paired.rs.
 */
const val CABLE_PHONE_PORT = 3292

/** The requests that move no files: a question, an answer, and the connection is done. */
fun isControlRequest(request: Long): Boolean =
    request == REQUEST_LINK_STATUS || request == REQUEST_REASSOCIATE ||
        request == REQUEST_RESEND || request == REQUEST_CABLE

/** The hello's own version, separate from the offer's. Must match core/src/paired.rs. */
const val HELLO_VERSION = 1L
const val HELLO_PROCEED = 1L
/** "I hold no key for you and no unclaimed code with that id." Pair the two. */
const val HELLO_UNKNOWN = 2L
/** "I know you, but under a different key." One side re-paired; pair them again. */
const val HELLO_KEY_MISMATCH = 3L

/** The same bound Receive.kt puts on a filename length, and for the same reason. */
private const val MAX_OFFER_FIELD_BYTES = 8192L
private const val CONNECT_TIMEOUT_MS = 5000

/** What the sender says about itself and the transfer, before a byte of file data moves. */
data class PairedOffer(
    /** [REQUEST_TRANSFER] or [REQUEST_RAISE_HOTSPOT]. */
    val request: Long,
    val deviceId: String,
    val name: String,
    val fileCount: Long,
    val totalBytes: Long,
    val firstName: String,
)

/**
 * Why an offer was refused. The sender is told which, so it can say something useful rather
 * than just "refused" — its user is the only one looking at a screen.
 */
enum class Refusal(val code: Long, @StringRes private val messageRes: Int) {
    BUSY(2, R.string.pair_refusal_busy),
    NOT_ALLOWED(3, R.string.pair_refusal_not_allowed),
    TOO_LARGE(4, R.string.pair_refusal_too_large),
    NO_DESTINATION(5, R.string.pair_refusal_no_destination);

    /** The sentence, in the app's language. */
    val message: String get() = str(messageRes)

    companion object {
        fun fromCode(code: Long): Refusal? = entries.find { it.code == code }
    }
}

/**
 * What a receiver decides about one offer. Accept carries the destination, because it is
 * decided per sending device: the peer is not known until its offer has been read, which
 * happens inside the transfer, so the folder cannot be chosen before it starts.
 */
sealed class Verdict {
    data class Accept(val directory: android.net.Uri) : Verdict()
    data class Refuse(val reason: Refusal) : Verdict()
}

/**
 * Thrown to unwind out of startTransfer() once a [REQUEST_RAISE_HOTSPOT] exchange is done.
 *
 * Not an error: the connection has served its whole purpose by the time the verdict is read,
 * and what follows — raising or joining an access point — is nothing the file loop below it
 * knows about. An exception rather than a return value because the exchange sits several
 * frames inside a function whose shape is upstream's, and threading a "stop here" flag back
 * out through all of them would mean editing every one.
 */
class HotspotRequested(val offer: PairedOffer?) : Exception("Hotspot requested")

/**
 * Thrown to unwind out of the transfer pipeline once a control request has its answer, for the
 * same reason and in the same way as [HotspotRequested]. [answer] is the far end's reply text.
 */
class ControlAnswered(val answer: String) : Exception("Control request answered")

/** Whom a hello proved, on the listening side, and under which key. */
data class Caller(val deviceId: String, val os: PeerOs, val key: PairKey)

/**
 * Marks the running transfer as a paired one and carries what only it needs. Its presence is
 * what the three hooks in MainViewModel.startTransfer() switch on; null means an ordinary
 * hotspot or shared-network transfer and nothing behaves differently.
 */
class PairedSession(
    /**
     * The pair key, when this side already knows whom it is talking to: always on the
     * calling side, and on a hotspot host armed for one peer. Null on the listener, where
     * the hello decides and fills it in.
     */
    var key: ByteArray?,
    val sending: Boolean,
    /**
     * True when this paired transfer rides a hotspot rather than a network both devices are
     * already on. The socket is then opened by the ordinary hotspot machinery — nothing about
     * how the access point is raised changes — so only the *credentials* come from the group
     * key. See §5 of the plan for why this still needs a tap on the far device.
     */
    val overHotspot: Boolean = false,
    /**
     * What this side is asking for. [REQUEST_RAISE_HOTSPOT] turns the connection into a
     * request rather than a transfer — the files follow over the hotspot the peer then raises.
     */
    val request: Long = REQUEST_TRANSFER,
    /** Filled in on the receiving side once the offer has been read, for the log line. */
    var offer: PairedOffer? = null,
    val localId: String,
    val localName: String,
    /** The other device's name, for the sentences a refused hello produces. */
    val peerName: String = "",
    /** On the listener: the keys the hello may pick from, read afresh per connection. */
    val ring: (() -> KeyRing)? = null,
    /** On the listener: whom the hello proved, once it has. */
    var caller: Caller? = null,
    /** On the listener: told when a handshake claims a code this device showed. */
    val onClaimed: (Caller, String) -> Unit = { _, _ -> },
    val decide: (PairedOffer) -> Verdict = { Verdict.Refuse(Refusal.NO_DESTINATION) },
    /** On the listener: a [REQUEST_CABLE] arrived; true when it is taken. */
    val onCable: (PairedOffer) -> Boolean = { false },
)

// ── the hello ─────────────────────────────────────────────────────────────────────────────

/**
 * Runs the hello, from whichever end this device is on. Called from startTransfer() after the
 * preamble and before the Noise handshake, on the *recording* streams, so it lands in the
 * prologue. On the listening side it is what chooses the PSK.
 */
suspend fun TransferLane.exchangePairedHello(session: PairedSession, role: NoiseRole) {
    withContext(Dispatchers.IO) {
        if (role == NoiseRole.INITIATOR) {
            val key = session.key ?: throw Exception(str(R.string.pair_no_key))
            outputStream.write(longToBigEndianBytes(HELLO_VERSION))
            writeBytes(outputStream, base32Decode(session.localId) ?: ByteArray(16))
            writeBytes(outputStream, keyId(key))
            outputStream.write(longToBigEndianBytes(PeerOs.ANDROID.value.toLong()))
            outputStream.flush()
            val who = session.peerName.ifEmpty { str(R.string.pair_the_other_device) }
            when (val answer = ByteBuffer.wrap(readNBytesOrThrow(inputStream, 8)).long) {
                HELLO_PROCEED -> {}
                HELLO_UNKNOWN -> throw Exception(str(R.string.pair_hello_unknown, who))
                HELLO_KEY_MISMATCH -> throw Exception(str(R.string.pair_hello_key_mismatch, who))
                else -> throw Exception(str(R.string.pair_hello_odd_answer, who, answer))
            }
        } else {
            val version = ByteBuffer.wrap(readNBytesOrThrow(inputStream, 8)).long
            if (version != HELLO_VERSION) {
                throw Exception(str(R.string.pair_hello_version, version))
            }
            val id = readBytes(inputStream)
            if (id.size != 16) throw Exception(str(R.string.pair_bad_identity))
            val wanted = readBytes(inputStream)
            if (wanted.size != 4) throw Exception(str(R.string.pair_bad_key_id))
            val os = PeerOs.fromByte(ByteBuffer.wrap(readNBytesOrThrow(inputStream, 8)).long.toInt())
                ?: PeerOs.ANDROID
            // A hotspot host armed for one peer holds that one key and accepts whoever
            // proves it; a listener asks the store, so a code shown a moment ago counts.
            val ring = session.ring?.invoke()
                ?: KeyRing(listOfNotNull(session.key?.let { PairKey.pending(it) }))
            val candidates = ring.candidates(id, wanted)
            // A peer's own key first, then an unclaimed code: a device we know does not get
            // to spend a code it did not need.
            val chosen = candidates.firstOrNull { !it.isPending } ?: candidates.firstOrNull()
            if (chosen == null) {
                val known = ring.forDevice(id) != null
                outputStream.write(
                    longToBigEndianBytes(if (known) HELLO_KEY_MISMATCH else HELLO_UNKNOWN)
                )
                outputStream.flush()
                throw Exception(
                    if (known) {
                        str(R.string.pair_caller_key_mismatch)
                    } else {
                        str(R.string.pair_caller_unknown)
                    }
                )
            }
            outputStream.write(longToBigEndianBytes(HELLO_PROCEED))
            outputStream.flush()
            session.key = chosen.key
            session.caller = Caller(base32Encode(id), os, chosen)
            psk = derivePairedPsk(chosen.key)
        }
    }
}

// ── the offer exchange ────────────────────────────────────────────────────────────────────

private fun writeBytes(out: OutputStream, data: ByteArray) {
    out.write(longToBigEndianBytes(data.size.toLong()))
    out.write(data)
}

private fun readBytes(input: InputStream): ByteArray {
    val length = ByteBuffer.wrap(readNBytesOrThrow(input, 8)).long
    if (length < 0 || length > MAX_OFFER_FIELD_BYTES) {
        throw Exception(str(R.string.pair_offer_field_length, length))
    }
    return readNBytesOrThrow(input, length.toInt())
}

private fun readNBytesOrThrow(input: InputStream, n: Int): ByteArray {
    val buffer = ByteArray(n)
    var read = 0
    while (read < n) {
        val got = input.read(buffer, read, n - read)
        if (got < 0) throw Exception(str(R.string.pair_closed))
        read += got
    }
    return buffer
}

fun TransferLane.writePairedOffer(offer: PairedOffer) {
    outputStream.write(longToBigEndianBytes(OFFER_VERSION))
    outputStream.write(longToBigEndianBytes(offer.request))
    writeBytes(outputStream, base32Decode(offer.deviceId) ?: ByteArray(16))
    writeBytes(outputStream, clampName(offer.name).toByteArray(Charsets.UTF_8))
    outputStream.write(longToBigEndianBytes(offer.fileCount))
    outputStream.write(longToBigEndianBytes(offer.totalBytes))
    writeBytes(outputStream, offer.firstName.toByteArray(Charsets.UTF_8))
    outputStream.flush()
}

fun TransferLane.readPairedOffer(): PairedOffer {
    val version = ByteBuffer.wrap(readNBytesOrThrow(inputStream, 8)).long
    if (version != OFFER_VERSION) {
        throw Exception(
            str(R.string.pair_offer_version, version)
        )
    }
    val request = ByteBuffer.wrap(readNBytesOrThrow(inputStream, 8)).long
    val idBytes = readBytes(inputStream)
    if (idBytes.size != 16) throw Exception(str(R.string.pair_bad_identity))
    val name = String(readBytes(inputStream), Charsets.UTF_8)
    val fileCount = ByteBuffer.wrap(readNBytesOrThrow(inputStream, 8)).long
    val totalBytes = ByteBuffer.wrap(readNBytesOrThrow(inputStream, 8)).long
    val firstName = String(readBytes(inputStream), Charsets.UTF_8)
    return PairedOffer(request, base32Encode(idBytes), name, fileCount, totalBytes, firstName)
}

/**
 * Runs the offer exchange, from whichever end this device is on. Called from
 * startTransfer() immediately after the Noise handshake, so everything here is already
 * encrypted and the peer has already proved it holds the group key.
 */
suspend fun TransferLane.exchangePairedOffer(session: PairedSession) {
    withContext(Dispatchers.IO) {
        if (session.sending) {
            val total = files.sumOf { it.length() }
            writePairedOffer(
                PairedOffer(
                    request = session.request,
                    deviceId = session.localId,
                    name = session.localName,
                    fileCount = files.size.toLong(),
                    totalBytes = total,
                    firstName = files.firstOrNull()?.name.orEmpty(),
                )
            )
            val verdict = ByteBuffer.wrap(readNBytesOrThrow(inputStream, 8)).long
            if (verdict != 1L) {
                throw Exception(
                    Refusal.fromCode(verdict)?.message
                        ?: str(R.string.pair_refused)
                )
            }
            if (isControlRequest(session.request)) {
                throw ControlAnswered(String(readBytes(inputStream), Charsets.UTF_8))
            }
            if (session.request == REQUEST_RAISE_HOTSPOT) {
                // Done: it has agreed to raise one. Everything after this happens on the
                // hotspot, not on this connection.
                outputText(str(R.string.pair_raising_hotspot))
                throw HotspotRequested(null)
            }
            outputText(str(R.string.pair_accepted_sending))
        } else {
            val offer = readPairedOffer()
            session.offer = offer
            // The handshake has proved the caller holds the key it named in the hello. If
            // that key was a code this device showed, the caller is the device it was shown
            // to: record it now, with the name the offer carries.
            session.caller?.let { caller ->
                if (offer.deviceId != caller.deviceId) {
                    throw Exception(str(R.string.pair_offer_other_device))
                }
                session.onClaimed(caller, offer.name)
            }
            // What the lane held back until now is said only for a connection that moves
            // something: a control request every three seconds must not fill the log.
            (this@exchangePairedOffer as? PairedLane)?.releaseLog(!isControlRequest(offer.request))
            if (offer.request == REQUEST_CABLE) {
                if (session.onCable(offer)) {
                    outputStream.write(longToBigEndianBytes(1L))
                    writeBytes(outputStream, "ok".toByteArray(Charsets.UTF_8))
                } else {
                    outputStream.write(longToBigEndianBytes(Refusal.NOT_ALLOWED.code))
                }
                outputStream.flush()
                throw ControlAnswered("ok")
            }
            if (offer.request != REQUEST_TRANSFER && offer.request != REQUEST_RAISE_HOTSPOT) {
                // A control request, or one from a newer build: a phone answers none of them,
                // and must not take one for a transfer of no files.
                outputStream.write(longToBigEndianBytes(Refusal.NOT_ALLOWED.code))
                outputStream.flush()
                throw Exception(str(R.string.pair_unknown_request))
            }
            if (offer.request == REQUEST_RAISE_HOTSPOT) {
                // Asked, not told: the same accept/refuse the file case uses, so a device
                // that will not host says so in a sentence the caller can act on.
                when (val verdict = session.decide(offer)) {
                    is Verdict.Accept -> outputStream.write(longToBigEndianBytes(1L))
                    is Verdict.Refuse -> {
                        outputStream.write(longToBigEndianBytes(verdict.reason.code))
                        outputStream.flush()
                        throw Exception(
                            str(R.string.pair_refused_hotspot_from, offer.name, verdict.reason.message)
                        )
                    }
                }
                outputStream.flush()
                outputText("=========================")
                outputText(
                    str(
                        R.string.pair_wants_hotspot,
                        offer.name.ifEmpty { str(R.string.pair_a_paired_device) }
                    )
                )
                throw HotspotRequested(offer)
            }
            when (val verdict = session.decide(offer)) {
                is Verdict.Accept -> {
                    // Set here rather than before the transfer, because which folder this is
                    // depends on which device is calling — and that is only known now.
                    // startTransfer() builds the SAF cache on the next line but one, so this
                    // lands in time.
                    receiveDir = verdict.directory
                    outputStream.write(longToBigEndianBytes(1L))
                }
                is Verdict.Refuse -> {
                    outputStream.write(longToBigEndianBytes(verdict.reason.code))
                    outputStream.flush()
                    throw Exception(str(R.string.pair_refused_transfer_from, offer.name, verdict.reason.message))
                }
            }
            outputStream.flush()
            val who = offer.name.ifEmpty { str(R.string.pair_a_paired_device) }
            outputText("=========================")
            outputText(
                plural(R.plurals.pair_is_sending_files, offer.fileCount.toInt(), who, offer.fileCount)
            )
        }
    }
}

// ── sending ───────────────────────────────────────────────────────────────────────────────

/**
 * Opens the connection for a paired send. Deliberately separate from startTCP(): the address
 * is already known, so there is nothing to discover and nothing to retry against a peer that
 * has not been armed — if it does not answer, it is not listening, and saying so at once is
 * more useful than fifteen attempts over thirty seconds.
 */
suspend fun TransferLane.connectToPairedPeer(address: String, port: Int = PRESENCE_PORT): Boolean =
    withContext(Dispatchers.IO) {
        try {
            outputText(str(R.string.pair_connecting_to, address))
            val socket = Socket()
            socket.connect(InetSocketAddress(InetAddress.getByName(address), port),
                CONNECT_TIMEOUT_MS)
            client = socket
            true
        } catch (e: Exception) {
            outputText(str(R.string.pair_could_not_reach, address, e.message.orEmpty()))
            false
        }
    }

// ── receiving ─────────────────────────────────────────────────────────────────────────────

/**
 * The standing receiver's listening socket. Held separately from `server`, which belongs to
 * the shared-network receive path and is closed by cleanUpTransfer() — this one has to
 * outlive individual transfers, because its whole purpose is to still be there for the next
 * one without anybody arming it.
 */
class PairedListener {
    private var socket: ServerSocket? = null

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
        try {
            socket?.close()
        } catch (e: Exception) {
            Log.w("Paired", "Could not close the paired listener: ${e.message}")
        }
        socket = null
    }

    /**
     * Accepts until cancelled, handing each connection to [onConnection]. A session that
     * fails is logged and the loop carries on: one peer with a stale group key must never
     * take away the ability to receive from every other.
     */
    suspend fun listen(onConnection: suspend (Socket) -> Unit) = withContext(Dispatchers.IO) {
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(PRESENCE_PORT))
        // A poll rather than a block, so cancellation is noticed without waiting for a peer.
        server.soTimeout = 250
        socket = server
        try {
            while (!cancelled && coroutineContext.isActive) {
                val accepted = try {
                    server.accept()
                } catch (e: SocketTimeoutException) {
                    continue
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (cancelled) break else continue
                }
                try {
                    onConnection(accepted)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Paired", "Transfer from ${accepted.inetAddress} ended: ${e.message}")
                    try {
                        accepted.close()
                    } catch (ignored: Exception) {
                    }
                }
            }
        } finally {
            try {
                server.close()
            } catch (ignored: Exception) {
            }
            socket = null
        }
    }
}
