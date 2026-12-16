package dev.spiegl.flyingcarpet

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.MutableLiveData
import java.util.concurrent.ConcurrentHashMap

/**
 * Fork: the paired device on the USB cable (白い熊, 2026-12-16).
 *
 * The desktop app, seeing this phone on its USB cable, opens two adb tunnels — one into this
 * phone's paired listener, one from 127.0.0.1:[CABLE_PHONE_PORT] here back to its own — and
 * every three seconds sends a [REQUEST_CABLE] through the first (Flying Carpet/src-tauri/src/
 * fork_cable.rs). Each one that arrives says: that device is on the cable now, and the
 * second tunnel is up. While they keep coming, sends to that device go through the tunnel
 * and its pill shows the plug; when they stop, everything goes back to Wi-Fi.
 *
 * An object rather than a field of [PairedController], because there are two controllers —
 * the screen's and the standing receiver's — and the request lands on whichever of them holds
 * the listener, while the screen's sends and draws.
 */
object Cable {
    /** How long one request keeps the cable up. The desktop sends one every three seconds. */
    private const val TTL_MS = 10_000L

    private val seen = ConcurrentHashMap<String, Long>()
    private val main = Handler(Looper.getMainLooper())

    /** The paired devices on the cable now. Observed by the screen to redraw the pills. */
    val peers = MutableLiveData<Set<String>>(emptySet())

    /** What the log has already been told, so a screen built again does not repeat it. */
    var announced: Set<String> = emptySet()

    /** Whether sends to this paired device should go through the cable now. */
    fun isOn(deviceId: String): Boolean =
        (seen[deviceId] ?: 0L) > System.currentTimeMillis() - TTL_MS

    /** A [REQUEST_CABLE] from this device has just arrived through the tunnel. */
    fun heard(deviceId: String) {
        seen[deviceId] = System.currentTimeMillis()
        main.post { publish() }
    }

    private fun publish() {
        val now = System.currentTimeMillis()
        seen.entries.removeIf { it.value <= now - TTL_MS }
        val current = seen.keys.toSet()
        if (current != peers.value) peers.value = current
        main.removeCallbacksAndMessages(null)
        // Keeps looking while anything is on, so a pulled cable is noticed without a request.
        if (current.isNotEmpty()) main.postDelayed({ publish() }, 2_000L)
    }
}
