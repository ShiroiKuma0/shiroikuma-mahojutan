package dev.spiegl.flyingcarpet

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ContentResolver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.DragEvent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.zxing.BarcodeFormat
import com.google.zxing.ResultPoint
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import dev.spiegl.flyingcarpet.R.id
import kotlinx.coroutines.launch
import dev.spiegl.flyingcarpet.R.layout

// Where the Bluetooth switch state is kept between runs.
private const val USE_BLUETOOTH_KEY = "use.bluetooth"

class MainActivity : AppCompatActivity() {
    private lateinit var viewModel: MainViewModel
    private lateinit var outputBox: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var progressDetails: TextView
    private lateinit var lastFolderButton: Button
    private lateinit var progressTotalDetails: TextView
    private lateinit var totalProgressBar: ProgressBar
    private lateinit var bluetoothRequestPermissionLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var filePicker: ActivityResultLauncher<Array<String>>

    companion object {
        /** Fork: the UI page's "Devices" row returns here rather than duplicating the sheet. */
        const val ACTION_OPEN_DEVICES = "dev.spiegl.flyingcarpet.action.OPEN_DEVICES"
    }

    // Fork: paired devices. Owns presence, the standing listener and the one-tap send.
    lateinit var pairedController: PairedController

    // Fork: set for the moment between tapping a device in the Devices sheet and the file
    // picker coming back, so the picker knows to hand its selection to that device rather
    // than to the ordinary send flow. Cleared as soon as it is used.
    private var filePickerForPeer: PairedPeer? = null

    // Fork: the same, for the hotspot route — set between tapping "Send over hotspot" and the
    // picker returning.
    private var hotspotPeerForPicker: PairedPeer? = null

    // Fork: the folder half of a device pill — which device the folder picker is choosing a
    // folder to *send* for, by the network route and by the hotspot route. Claimed and
    // cleared by the picker's callback exactly as the two above are.
    private var folderPickerSendPeer: PairedPeer? = null
    private var folderPickerHotspotPeer: PairedPeer? = null

    // Fork: which device the folder picker is choosing a receive directory for.
    private var folderPickerForPeer: PairedPeer? = null

    // Fork: whether the column being dragged actually changed place, which is what tells a
    // reorder apart from a hold-and-release meaning "open the menu".
    private var draggedColumnMoved = false
    private lateinit var peerFolderPicker: ActivityResultLauncher<Uri?>
    private lateinit var pairingScanLauncher: ActivityResultLauncher<ScanOptions>
    private lateinit var folderPicker: ActivityResultLauncher<Uri?>
    private lateinit var localNetworkPermissionLauncher: ActivityResultLauncher<String>
    // true when the local network prompt was raised by the start button rather than at
    // launch, so only that case tells the user to press Start again
    private var localNetworkPromptedFromStart = false
    // one launch-time prompt per Activity, however many times onResume re-runs initializeBluetooth()
    private var askedForLocalNetworkAtLaunch = false
    // Files arrived from the share sheet and have not been sent yet. While this is set the send
    // button confirms that selection instead of opening the picker over the top of it.
    private var sharedSelectionPending = false

    // Fork: the device and route a quick target named for the pending shared selection.
    private var sharedDestination: ShareDestination? = null
    private lateinit var peerGroup: MaterialButtonToggleGroup
    private lateinit var peerInstruction: TextView
    private lateinit var connectionGroup: MaterialButtonToggleGroup
    private lateinit var bluetoothSwitch: SwitchCompat
    private lateinit var bluetoothIcon: ImageView
    // Fork: "Stay reachable" on the main page. Same setting as the UI page's row; the switch
    // shows the promise (pairing.stayReachable), and onResume() is what keeps the promise —
    // it restarts the service if this phone has killed it.
    private lateinit var reachableSwitch: SwitchCompat
    private var settingReachableSwitch = false
    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>
    private var bluetoothAvailable = false
    // true when Bluetooth initialization failed only because runtime permissions are
    // missing — recoverable by granting them, unlike missing hardware support. keeps the
    // switch usable so tapping it can re-request permissions (#101)
    private var bluetoothPermissionsMissing = false
    // The switch state each connection mode was last used with lives in the ViewModel
    // (bluetoothCheckedInHotspot / bluetoothCheckedInShared), so a rotation doesn't reset the
    // choice back to the mode's starting default. True while the app is setting the switch
    // itself: the listener fires for programmatic changes too, and those must not be recorded
    // as the user having chosen anything.
    private var settingBluetoothSwitch = false
    // The embedded QR preview inside the shared-network password dialog, while that dialog is up.
    // Held so the camera can be released when the activity goes to the background and picked up
    // again on return, and so the permission callback can start it after the fact.
    private var scannerView: DecoratedBarcodeView? = null
    private var scannerHint: TextView? = null
    private lateinit var cameraPermissionLauncher: ActivityResultLauncher<String>
    private val settings: Settings by lazy { Settings(this) }

    // The Bluetooth switch state, remembered across restarts (alongside receive.lastDir in the
    // fork's own settings store). Unset means "never touched": on when the radio is available,
    // which is upstream's default.
    private fun useBluetoothRemembered(): Boolean = settings.text(USE_BLUETOOTH_KEY) != "0"

    private fun getFilePicker(): ActivityResultLauncher<Array<String>> {
        return registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            // Fork: claimed up front, so an empty or unreadable selection cannot leave it set
            // for the next, unrelated, use of this picker.
            val peer = filePickerForPeer
            filePickerForPeer = null
            val hotspotPeer = hotspotPeerForPicker
            hotspotPeerForPicker = null
            viewModel.files = mutableListOf()
            viewModel.fileStreams = mutableListOf()
            viewModel.filePaths = mutableListOf()
            if (uris.isEmpty()) {
                viewModel.outputText(getString(R.string.main_no_files))
                viewModel.cleanUpTransfer()
                return@registerForActivityResult
            }
            for (uri in uris) {
                val file = DocumentFile.fromSingleUri(applicationContext, uri)
                if (file != null) {
                    viewModel.files.add(file)
                } else {
                    viewModel.outputText(getString(R.string.main_could_not_open_file))
                    viewModel.cleanUpTransfer()
                    return@registerForActivityResult
                }
                val stream = applicationContext.contentResolver.openInputStream(uri)
                if (stream != null) {
                    viewModel.fileStreams.add(stream)
                } else {
                    viewModel.outputText(getString(R.string.main_could_not_open_stream))
                    viewModel.cleanUpTransfer()
                    return@registerForActivityResult
                }
            }

            // Fork: a device was tapped in the Devices sheet, so these files go straight to
            // it — no mode, no password, and nothing to do on the far device.
            if (hotspotPeer != null) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
                toggleUI(false)
                pairedController.overHotspot(hotspotPeer, sending = true, receiveDir = null) { }
                return@registerForActivityResult
            }
            if (peer != null) {
                // A lane of its own: nothing on this screen is locked, so the next
                // selection can go to another device while this one is still moving.
                pairedController.sendTo(peer) { }
                return@registerForActivityResult
            }

            beginTransferWithSelection()
        }
    }

    // The device's master Location switch, which is a different thing from holding the location
    // permission: granting the app ACCESS_FINE_LOCATION does not turn this on, and it is this that
    // older Androids gate scan results on. Unreadable means "on" -- never block a transfer over a
    // question we could not ask.
    private fun locationServicesOn(): Boolean = try {
        (getSystemService(LOCATION_SERVICE) as android.location.LocationManager).isLocationEnabled
    } catch (e: Exception) {
        true
    }

    // Android used to tie BLE scan results to the master Location toggle: with it off, startScan()
    // succeeds, onScanFailed never fires, and not one result is ever delivered. The app looks like
    // it is searching and finding nothing, with every permission granted -- indistinguishable from
    // "the other device is not there". So check before scanning, and offer the setting.
    private fun locationEnabledForScanning(): Boolean {
        // From Android 12 our BLUETOOTH_SCAN is declared neverForLocation, which takes scan results
        // out from under the Location toggle entirely -- so there is nothing to test and nothing to
        // ask 白い熊 for, and refusing to scan here would block a transfer that would have worked.
        // Below 31 the flag does not exist and the toggle still decides whether a single result is
        // ever delivered.
        //
        // The disavowal is honoured by the framework, but it is honoured by *this* framework: if
        // some vendor build ignored it we would be back to scanning into silence, and the dialog
        // that used to explain that is now switched off here. So when Location happens to be off,
        // leave one line in the log saying so. It costs nothing when the scan works, and when it
        // does not it is the difference between a mystery and a one-line answer.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!locationServicesOn()) {
                viewModel.outputText(getString(R.string.main_location_off_ok))
            }
            return true
        }
        if (locationServicesOn()) {
            return true
        }
        viewModel.outputText(getString(R.string.main_location_off_log))
        // ForkDialog, not AlertDialog: the fork's own black/yellow chrome, like every other dialog
        // in the app. A stock Material dialog here would be the one white box in the whole UI.
        ForkDialog.info(
            this,
            getString(R.string.main_location_off_title),
            getString(R.string.main_location_off_body),
            listOf(
                getString(R.string.main_cancel) to { d: android.app.Dialog -> d.dismiss() },
                getString(R.string.main_open_settings) to { d: android.app.Dialog ->
                    d.dismiss()
                    startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                },
            ),
            cancelable = true,
        )
        viewModel.cleanUpTransfer()
        return false
    }

    // What the file picker does once files are chosen: hand off to Bluetooth if it is on, otherwise
    // fall through to the manual (QR / password) path. Shared files take the same route.
    private fun beginTransferWithSelection() {
        // The real local-network gate. startPressed() checks too, but it is not the only way in:
        // the one-tap "Receive in <folder>" button and the share sheet both arm a transfer and
        // come straight here, so on Android 17 they ran the whole thing with local network access
        // denied -- Bluetooth negotiated fine, then discovery sent into a wall of EPERM and the
        // transfer simply never connected (白い熊, 2026-08-10). Unlike startPressed()'s early
        // return, callers have already armed the transfer by this point, so unwind it.
        if (blockedOnLocalNetworkPermission()) {
            viewModel.cleanUpTransfer()
            return
        }
        if (viewModel.mode == Mode.Receiving && viewModel.bluetooth.active
            && !locationEnabledForScanning()) {
            return
        }
        // Say out loud which device is now being waited on. Past this point nothing visible happens
        // on this phone until the OTHER device is armed too, and with no line to that effect the
        // wait reads as a hang -- so name the action to take over there, and say plainly that we
        // are waiting for it. Mirrored in the desktop app's main.js, after its own selection block.
        if (viewModel.mode == Mode.Sending) {
            viewModel.outputText("\n" + getString(R.string.main_files_selected))
        } else {
            viewModel.outputText("\n" + getString(R.string.main_dest_selected))
        }
        viewModel.outputText(getString(R.string.main_will_wait))

        if (viewModel.bluetooth.active) {
            if (viewModel.bluetooth.bluetoothGattServer.getService(SERVICE_UUID) == null) {
                viewModel.bluetooth.bluetoothGattServer.addService(viewModel.bluetooth.service)
            }
            // Both roles, always. Whoever makes contact first decides who connects, and this
            // phone is the side that can insist on the LE transport (connectGatt is passed
            // TRANSPORT_LE), so it should be free to take the connecting role in either
            // direction -- a Linux peer cannot, and the classic-bearer trap that cost 白い熊 a
            // whole evening on 2026-08-08 is exactly what happens when it has to.
            viewModel.bluetooth.bluetoothReceiver.waitingForConnection = true
            if (viewModel.mode == Mode.Sending) {
                viewModel.bluetooth.advertise()
            }
            viewModel.bluetooth.scan()
        } else {
            viewModel.connectToPeer()
        }
    }

    // ── Share target ──────────────────────────────────────────────────────────
    // Files shared from a file manager (or anywhere else) arrive here. We preselect them for
    // sending and start looking for the receiving device, so sharing is one action rather than
    // opening the app and picking the same files again. Folders count as files here: one shared
    // straight from the file manager is expanded into its contents, so it never has to be picked
    // again through "Directory to send" (白い熊, 2026-09-06).
    private fun handleShareIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        val uris: List<Uri> = when (action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                list ?: emptyList()
            }
            else -> return false
        }
        // Consume it either way, so a rotation or a return to the app does not re-fire the share.
        intent.action = null
        // The selection below replaces the one a hotspot or password-mode transfer is reading.
        if (viewModel.transferIsRunning || TransferLanes.primaryRunning) {
            viewModel.outputText(getString(R.string.main_dest_busy))
            return false
        }
        // Fork: a quick target may have named the device already (ShareDestination.kt).
        sharedDestination = null
        val named = intent.getStringExtra(ShareDestination.EXTRA_DESTINATION)
        if (!named.isNullOrEmpty()) {
            val destination = ShareDestination.parse(named)
            when {
                destination?.let { pairedController.pairing.keyFor(it.deviceId) } == null ->
                    viewModel.outputText(getString(R.string.main_dest_gone))
                uris.any { !ShareDestination.maySendUnasked(it, packageName) } ->
                    viewModel.outputText(getString(R.string.main_dest_ask))
                else -> sharedDestination = destination
            }
        }
        if (uris.isEmpty()) {
            viewModel.outputText(getString(R.string.main_nothing_shared))
            return false
        }

        viewModel.files = mutableListOf()
        viewModel.fileStreams = mutableListOf()
        viewModel.filePaths = mutableListOf()
        // Names of the folders among the share, for the summary line at the end.
        val folderNames = mutableListOf<String>()
        for (uri in uris) {
            // A shared folder is expanded here, exactly as "Directory to send" expands a picked
            // one, so the peer receives the folder and its contents instead of the transfer dying
            // on the directory itself. See sharedUriIsDirectory() in Utilities.kt for why this
            // cannot be left to openInputStream() to discover.
            if (sharedUriIsDirectory(applicationContext, uri)) {
                val name = sharedFolderName(uri)
                val contents = expandSharedDirectory(applicationContext, uri)
                if (contents == null) {
                    viewModel.outputText(
                        if (!hasAllFilesAccess()) getString(R.string.main_share_unreadable_access, name) else getString(R.string.main_share_unreadable_cloud, name)
                    )
                    continue
                }
                if (contents.isEmpty()) {
                    viewModel.outputText(getString(R.string.main_share_empty, name))
                    continue
                }
                folderNames.add(name)
                for ((file, path) in contents) {
                    if (!addSharedFile(file, file.uri, path)) {
                        viewModel.outputText(getString(R.string.main_share_file_unopenable, file.name, name))
                    }
                }
                continue
            }
            val file = DocumentFile.fromSingleUri(applicationContext, uri)
            if (file == null || !addSharedFile(file, uri, "")) {
                viewModel.outputText(getString(R.string.main_shared_file_unopenable))
                continue
            }
        }
        if (viewModel.files.isEmpty()) {
            viewModel.outputText(getString(R.string.main_no_shared_openable))
            return false
        }

        findViewById<MaterialButtonToggleGroup>(id.modeGroup).check(id.sendButton)
        viewModel.mode = Mode.Sending
        sharedSelectionPending = true
        val count = viewModel.files.size
        val from = when (folderNames.size) {
            0 -> getString(R.string.main_another_app)
            1 -> folderNames[0]
            else -> getString(R.string.main_n_directories, folderNames.size)
        }
        viewModel.outputText(
            resources.getQuantityString(R.plurals.main_sharing_from, count, count, from)
        )
        return true
    }

    // Appends one file to the pending selection, keeping files, fileStreams and filePaths index
    // aligned -- MainViewModel pairs them by position, so a file added without its path entry
    // would silently take the next file's folder. Returns false if the stream would not open.
    private fun addSharedFile(file: DocumentFile, uri: Uri, path: String): Boolean {
        val stream = try {
            contentResolver.openInputStream(uri)
        } catch (e: Exception) {
            null
        } ?: return false
        viewModel.files.add(file)
        viewModel.fileStreams.add(stream)
        viewModel.filePaths.add(path)
        return true
    }

    // For the log lines only: the folder's own name in quotes, however it was shared, falling back
    // to a phrase that still reads as a sentence when no name can be got at.
    private fun sharedFolderName(uri: Uri): String {
        val name = if (uri.scheme == ContentResolver.SCHEME_FILE) {
            uri.lastPathSegment
        } else {
            try {
                DocumentFile.fromSingleUri(applicationContext, uri)?.name
            } catch (e: Exception) {
                null
            } ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
        }
        return name?.takeIf { it.isNotBlank() }?.let { getString(R.string.main_quoted, it) } ?: getString(R.string.main_the_shared_dir)
    }

    // The share sheet hands us files; it does not hand us a decision. This used to call
    // beginTransferWithSelection() on the spot, so a share began transferring immediately with
    // whatever connection type happened to be selected last — there was no moment in which to
    // switch between Hotspot and Shared Network, and the two are not interchangeable: hotspot mode
    // takes both devices off their network for the duration (白い熊, 2026-08-10). So this only arms
    // the selection now and says what to do with it; startPressed() sends it. Still posted rather
    // than run inline, because permissions are requested during onCreate and Bluetooth is
    // initialized from their result, so the permission check below would otherwise race both.
    private fun promptForSharedSelection() {
        window.decorView.post {
            // The send button now says what it will actually do (see refreshStartLabel), so the
            // fallback line below is no longer a riddle even when the sheet cannot open.
            refreshStartLabel()
            if (!checkForBluetoothPermissions()) {
                // Permissions are still being asked for, and a sheet put up now would be
                // fighting the permission dialog. The files stay selected either way.
                viewModel.outputText(getString(R.string.main_grant_then_send))
                return@post
            }
            // Taken once: whatever happens next, this share is never sent a second time.
            val destination = sharedDestination
            sharedDestination = null
            val peer = destination?.let { pairedController.pairing.findPeer(it.deviceId) }
            // A hotspot cannot start while lanes run; the sheet then offers the network instead.
            if (sharedSelectionPending && peer != null &&
                !(destination.overHotspot && lanesBlockSingleSlot())
            ) {
                sendShared(peer, destination.overHotspot, awaitCable = true)
                return@post
            }
            showSendSheet()
        }
    }

    /**
     * Sends the shared selection to a paired device. The files are already in hand, so neither
     * route needs a picker. Only the hotspot route takes the screen; a send over this network is
     * a lane and leaves it free.
     */
    private fun sendShared(peer: PairedPeer, overHotspot: Boolean, awaitCable: Boolean = false) {
        sharedSelectionPending = false
        if (overHotspot) {
            if (!lanesBlockSingleSlot()) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
                toggleUI(false)
                pairedController.overHotspot(peer, sending = true, receiveDir = null) { }
            }
        } else {
            pairedController.sendTo(peer, awaitCable) { }
            refreshStartLabel()
        }
    }

    /**
     * Fork: what a share into this app asks. The two classic modes are on the sheet as pills,
     * so 白い熊's 2026-08-10 requirement — that a share must offer the choice between Hotspot
     * and Shared Network rather than silently using whichever was set last — is not merely
     * kept but made visible: it is now two of the things on the list rather than a
     * precondition to be set before pressing a button.
     */
    private fun showSendSheet() {
        if (!sharedSelectionPending || viewModel.files.isEmpty()) return
        SendSheet.show(
            activity = this,
            controller = pairedController,
            fileNames = viewModel.files.map { it.name ?: getString(R.string.main_unnamed) },
            totalBytes = viewModel.files.sumOf { it.length() },
            onSendTo = { peer, overHotspot -> sendShared(peer, overHotspot) },
            onClassic = { mode ->
                // Exactly what pressing the send button used to do, with the mode chosen here
                // rather than left over from last time.
                findViewById<MaterialButtonToggleGroup>(id.connectionGroup)?.check(
                    if (mode == ConnectionMode.Hotspot) id.hotspotButton else id.sharedNetworkButton
                )
                viewModel.connectionMode = mode
                startPressed(sendFolder = false)
            },
            onPair = { openDevicesSheet() },
        )
    }

    /**
     * Fork: the send button stops lying after a share. It normally means "pick files"; with a
     * shared selection already armed it means "send these", and reading "Files to send" at
     * that moment made the tap feel like it would throw the share away and open a picker.
     * Renameable like every other label in this fork.
     */
    private fun refreshStartLabel() {
        val startButton = findViewById<Button>(id.startButton) ?: return
        val receiving = findViewById<MaterialButtonToggleGroup>(id.modeGroup)?.checkedButtonId ==
            id.receiveButton
        startButton.text = when {
            receiving -> settings.textOr("start.folderText", getString(R.string.selectFolder))
            sharedSelectionPending -> settings.textOr(
                "start.sharedText",
                getString(R.string.sendShared, viewModel.files.size),
            )
            else -> settings.textOr("start.filesText", getString(R.string.selectFiles))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_OPEN_DEVICES) {
            intent.action = null
            window.decorView.post { openDevicesSheet() }
            return
        }
        if (handleShareIntent(intent)) {
            promptForSharedSelection()
        }
    }

    private fun getFolderPicker(): ActivityResultLauncher<Uri?> {
        return registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            // Fork: claimed up front, as the file picker claims its peers, so a cancelled
            // picker cannot leave a device armed for the next, unrelated, folder choice.
            val peer = folderPickerSendPeer
            folderPickerSendPeer = null
            val hotspotPeer = folderPickerHotspotPeer
            folderPickerHotspotPeer = null
            uri?.let {
                if (peer != null || hotspotPeer != null || viewModel.mode == Mode.Sending) {
                    if (!loadFolderToSend(it)) return@registerForActivityResult
                } else {
                    viewModel.receiveDir = it
                    rememberReceiveDir(it)
                }
                // Fork: the folder half of a device pill — the folder goes straight to that
                // device, by whichever route the pill was on. Same two branches, in the same
                // order, as the file picker's.
                if (hotspotPeer != null) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
                    toggleUI(false)
                    pairedController.overHotspot(hotspotPeer, sending = true, receiveDir = null) { }
                    return@registerForActivityResult
                }
                if (peer != null) {
                    pairedController.sendTo(peer) { }
                    return@registerForActivityResult
                }
                // If using bluetooth, start the process of exchanging OS and wifi information --
                // through the shared function, not a copy of its body. This block used to repeat
                // beginTransferWithSelection() minus its Location check, and picking the
                // destination folder is how a receive normally starts, so this was the one path
                // that reached scan() unguarded: with Location off, startScan() returned success,
                // onScanFailed never fired, not one result was ever delivered, and the app sat on
                // "Scanning for Bluetooth peripherals..." indefinitely with nothing to say -- while
                // the sender two feet away was advertising perfectly well.
                beginTransferWithSelection()
            } ?: run {
                viewModel.outputText(getString(R.string.main_no_directory))
                viewModel.cleanUpTransfer()
                return@registerForActivityResult
            }
        }
    }

    /**
     * Loads a picked folder as the selection to send: every file under it, each with its
     * path relative to the folder's parent. False when it could not be, with the reason
     * already in the log and the transfer already cleaned up. The classic send-folder button
     * and the folder half of a device pill share this; only what happens next differs.
     */
    private fun loadFolderToSend(uri: Uri): Boolean {
        viewModel.files = mutableListOf()
        viewModel.fileStreams = mutableListOf()
        viewModel.filePaths = mutableListOf()
        val dir = DocumentFile.fromTreeUri(applicationContext, uri) ?: run {
            viewModel.outputText(getString(R.string.main_dir_unopenable))
            viewModel.cleanUpTransfer()
            return false
        }
        // seed with the folder's own name so the receiving device recreates the
        // folder and puts the files inside it
        val filesAndPaths = getFilesInDir(dir, dir.name ?: "")
        for (fileAndPath in filesAndPaths) {
            val file = fileAndPath.first
            val path = fileAndPath.second
            viewModel.files.add(file)
            viewModel.filePaths.add(path)
            val stream = applicationContext.contentResolver.openInputStream(file.uri)
            if (stream != null) {
                viewModel.fileStreams.add(stream)
            } else {
                viewModel.outputText(getString(R.string.main_could_not_open_stream))
                viewModel.cleanUpTransfer()
                return false
            }
        }
        if (viewModel.files.isEmpty()) {
            viewModel.outputText(getString(R.string.main_dir_empty))
            viewModel.cleanUpTransfer()
            return false
        }
        viewModel.sendDir = uri
        return true
    }

    private fun getRequestPermissionLauncher(): ActivityResultLauncher<String> {
        return registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                // Permission is granted. Continue the action or workflow in your app.
                viewModel.outputText(getString(R.string.main_permission_granted))
                // Fork: resume whichever path asked. Restarting Wi-Fi Direct after the
                // *fallback* asked would only be refused again for whatever sent us to the
                // fallback to begin with, and the transfer would go round the same loop.
                if (viewModel.awaitingLocationForFallback) {
                    viewModel.awaitingLocationForFallback = false
                    viewModel.resumeFallbackHotspot()
                } else {
                    viewModel.startHotspot()
                }
            } else {
                val permission = if (Build.VERSION.SDK_INT < 33) {
                    getString(R.string.main_perm_fine_location)
                } else {
                    getString(R.string.main_perm_nearby)
                }
                viewModel.awaitingLocationForFallback = false
                viewModel.outputText(getString(R.string.main_hotspot_perm_needed, permission))
                viewModel.cleanUpTransfer()
            }
        }
    }

    // Literal 37 rather than a VERSION_CODES constant: the codename for a just-released API
    // level is the part most likely to be wrong, and SDK_INT comparisons don't need it. Below
    // 37 the permission does not exist and local network access is implicit via INTERNET.
    private fun needsLocalNetworkPermission(): Boolean =
        Build.VERSION.SDK_INT >= 37 && ActivityCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_LOCAL_NETWORK
        ) != PackageManager.PERMISSION_GRANTED

    // ACCESS_LOCAL_NETWORK rides along in the Bluetooth request rather than being asked for
    // separately: two permission dialogs cannot be in flight at once, and it is in the same
    // NEARBY_DEVICES group anyway, so this is one dialog rather than two. It still means the
    // user is asked at launch instead of being interrupted by the start button.
    private fun permissionsToRequest(): Array<String> =
        if (needsLocalNetworkPermission()) {
            permissions + Manifest.permission.ACCESS_LOCAL_NETWORK
        } else {
            permissions
        }

    // The Bluetooth request above only ever runs when a Bluetooth permission is missing, so on
    // an install that was granted Bluetooth before the targetSdk 37 bump the rider never went
    // out and ACCESS_LOCAL_NETWORK was never asked for at all -- not once, in the whole life of
    // the install (白い熊's Z Fold, 2026-08-10: granted=false with no USER_SET flag, and every
    // discovery packet rejected with EPERM). Ask for it on its own in exactly that case. Guarded
    // so it happens once per launch: initializeBluetooth() also runs from onResume().
    private fun requestLocalNetworkPermissionAtLaunch() {
        if (askedForLocalNetworkAtLaunch || !needsLocalNetworkPermission()) return
        askedForLocalNetworkAtLaunch = true
        localNetworkPromptedFromStart = false
        localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }

    // Raise the prompt if local network access is still missing, and report whether the caller
    // must abandon what it was about to do. Every transfer runs through this, whichever button
    // started it -- see the call in beginTransferWithSelection().
    private fun blockedOnLocalNetworkPermission(): Boolean {
        if (!needsLocalNetworkPermission()) return false
        localNetworkPromptedFromStart = true
        localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        return true
    }

    // Deliberately not the launcher above: that one calls startHotspot() on grant, which is
    // right for the nearby-devices permission it was written for and wrong here — this
    // permission is needed by joining and shared network mode too, neither of which hosts a
    // hotspot. Granting here just tells the user to press Start again.
    private fun getLocalNetworkPermissionLauncher(): ActivityResultLauncher<String> {
        return registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                // Granted at launch is the normal path and needs no announcement; only a
                // grant raised from the start button interrupted something worth resuming.
                if (localNetworkPromptedFromStart) {
                    viewModel.outputText(getString(R.string.main_localnet_granted))
                } else {
                    Log.i("Flying Carpet", "Local network permission granted at launch")
                }
            } else {
                // Worth spelling out: a denial does not produce an error, it produces a TCP
                // connect that times out a minute or two later (#137), so without this the
                // user has no way to connect the symptom to the cause.
                viewModel.outputText(getString(R.string.main_localnet_needed))
            }
        }
    }

    /**
     * Fork: a scanner for pairing codes only. Deliberately NOT the transfer's barcodeLauncher,
     * whose callback feeds whatever it reads into the running transfer as a password — a
     * pairing code scanned there would be treated as one, and the failure would be baffling.
     */
    private fun getPairingScanLauncher(): ActivityResultLauncher<ScanOptions> {
        return registerForActivityResult(ScanContract()) { result ->
            val contents = result.contents
            if (contents == null) {
                viewModel.outputText(getString(R.string.main_pairing_cancelled))
                return@registerForActivityResult
            }
            val parsed = parsePairUri(contents)
            if (parsed == null) {
                ForkDialog.alert(
                    this,
                    getString(R.string.main_not_pair_code),
                    if (isOldPairUri(contents)) {
                        getString(R.string.main_old_pair_code)
                    } else {
                        getString(R.string.main_scan_pair_hint)
                    },
                )
                return@registerForActivityResult
            }
            pairFromCode(parsed)
            openDevicesSheet()
        }
    }

    /**
     * Fork: takes a scanned or typed code — the other device becomes a peer here at once —
     * then introduces this device to it, which is what makes it a peer over there too. The
     * introduction is a scan under the new key, so it happens now rather than at some later
     * opening of the list.
     */
    fun pairFromCode(code: PairCode) {
        if (code.deviceIdText == pairedController.pairing.deviceId) {
            ForkDialog.alert(this, getString(R.string.main_own_code), getString(R.string.main_own_code_body))
            return
        }
        pairedController.pairing.addPeerFromCode(code)
        // The listener must know the new key before the other side answers.
        if (!PresenceService.running) pairedController.start()
        viewModel.outputText(getString(R.string.main_paired_with, code.name ?: getString(R.string.main_the_other_device)))
        lifecycleScope.launch {
            pairedController.scan()
            refreshDevicePills()
        }
    }

    /**
     * Fork: picks the folder that one paired device's transfers land in. Separate from the
     * app's own folder picker, whose result arms a receive transfer — this one only stores a
     * setting, and must not start anything.
     */
    private fun getPeerFolderPicker(): ActivityResultLauncher<Uri?> =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val peer = folderPickerForPeer
            folderPickerForPeer = null
            if (peer == null || uri == null) return@registerForActivityResult
            // Without a persistable grant the folder stops working at the next restart, and
            // the failure would look like the setting not having been saved.
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (e: Exception) {
                Log.i("Paired", "Could not persist the directory grant: $e")
            }
            pairedController.pairing.setReceiveDir(peer.deviceId, uri.toString())
            viewModel.outputText(getString(R.string.main_files_land_in, peer.displayName, uri.lastPathSegment))
            openDevicesSheet()
        }

    /** Fork: opens the camera for a pairing code. Called from the Devices sheet. */
    fun scanPairingCode() {
        val options = ScanOptions()
        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
        options.setPrompt(getString(R.string.main_scan_pair_prompt))
        options.setBeepEnabled(false)
        pairingScanLauncher.launch(options)
    }

    /**
     * Fork: the device list. A tap on a device arms the selection the same way the file
     * picker does, then hands it to the controller — there is nothing to choose and nothing
     * to do on the far device.
     */
    fun openDevicesSheet() {
        val sheet = DevicesSheet.show(
            this,
            pairedController,
            getString(R.string.main_devices),
            getString(R.string.main_devices_hint),
            onSend = { peer ->
                filePickerForPeer = peer
                filePicker.launch(arrayOf("*/*"))
            },
            onHotspot = { peer, sending -> pairedOverHotspot(peer, sending) },
            onPickDirectory = { peer ->
                folderPickerForPeer = peer
                peerFolderPicker.launch(lastReceiveDir())
            },
        )
        // A dialog closing does not run onResume, so pairing or renaming inside the sheet
        // would otherwise leave the strip showing the old list until the screen had been left
        // and come back to.
        sheet.setOnDismissListener { refreshDevicePills() }
    }

    /**
     * Fork: the paired devices as two rows of pills under the settings pill — the top pill of
     * each column sends over this network, the bottom one over a hotspot, and each is split
     * into a files half and a folder half.
     *
     * One HorizontalScrollView holding a column per device rather than two scroll views: the
     * two rows then line up by construction and scroll together, which two independent scroll
     * views cannot be made to do without fighting each other's fling.
     */
    private fun refreshDevicePills() {
        val scroll = findViewById<HorizontalScrollView>(id.devicePills) ?: return
        val rows = findViewById<LinearLayout>(id.devicePillRows) ?: return
        rows.removeAllViews()
        val peers = if (pairedController.isPaired) pairedController.pairing.peers() else emptyList()
        scroll.isVisible = peers.isNotEmpty()
        refreshCableStatus(peers)
        if (peers.isEmpty()) return

        for (peer in peers) {
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = ForkDialog.dp(this@MainActivity, 8) }
                // The column is what moves, so the column is what carries the identity.
                tag = peer.deviceId
            }
            val name = peer.displayName
            // On the PC's USB cable the top pill goes through the cable instead (Cable.kt),
            // and its mark says so: the plug in place of the Wi-Fi fan.
            val cable = Cable.isOn(peer.deviceId)
            column.addView(
                splitPill(
                    // On the cable the route is written beside the name and the pill wears the
                    // thick frame, so it cannot be mistaken for the Wi-Fi one (白い熊, 2026-12-16).
                    ForkDialog.pill(
                        this,
                        if (cable) getString(R.string.main_pill_over_cable, name) else name,
                        ForkDialog.Corners.START,
                        main = cable,
                    ) {
                        pickForPeer(peer, folder = false)
                    }.also {
                        // The Wi-Fi mark says which route this pill takes.
                        if (cable) {
                            ForkDialog.icon(it, Icons.Icon.CABLE, IconRole.CONNECT)
                            it.contentDescription = getString(R.string.main_files_over_cable, name)
                        } else {
                            ForkDialog.icon(it, R.drawable.ic_wifi)
                        }
                    },
                    folderHalf(
                        getString(if (cable) R.string.main_dir_over_cable else R.string.main_dir_over_network, name),
                        main = cable,
                    ) {
                        pickForPeer(peer, folder = true)
                    },
                    column, rows, peer,
                    thick = cable,
                )
            )
            column.addView(
                splitPill(
                    ForkDialog.pill(this, name, ForkDialog.Corners.START) {
                        pairedOverHotspot(peer, sending = true)
                    }.also {
                        // The hotspot route's mark, an icon coloured by its role like the
                        // Wi-Fi one above it (it was a text glyph in the label's yellow).
                        ForkDialog.icon(it, Icons.Icon.BOLT, IconRole.CONNECT)
                    },
                    folderHalf(getString(R.string.main_dir_over_hotspot, name)) {
                        pairedOverHotspot(peer, sending = true, folder = true)
                    },
                    column, rows, peer,
                ).also {
                    (it.layoutParams as LinearLayout.LayoutParams).topMargin =
                        ForkDialog.dp(this, 6)
                }
            )
            rows.addView(column)
            column.setOnDragListener(columnDragListener(rows))
        }
    }

    /**
     * The line under the strip that names the paired devices on the USB cable, while any is
     * (白い熊, 2026-12-16: the plug alone on the pill was too easy to miss).
     */
    private fun refreshCableStatus(peers: List<PairedPeer>) {
        val line = findViewById<TextView>(id.cableStatus) ?: return
        val names = peers.filter { Cable.isOn(it.deviceId) }.map { it.displayName }
        line.isVisible = names.isNotEmpty()
        if (names.isEmpty()) return
        line.text = getString(R.string.main_cable_status, names.joinToString(", "))
        line.setTextColor(Roles.icon(this, IconRole.CONNECT))
        Icons.lead(line, Icons.Icon.CABLE, IconRole.CONNECT)
    }

    /**
     * One row of a device column: a pill with two targets. The name half sends files, the
     * one tap it always was; the folder half sends one folder. It is the strip's version of
     * the main page's "Files to send | Directory to send" twins — a choice made by where the
     * tap lands rather than by a mode set beforehand or a question asked afterwards.
     *
     * Two buttons under one outline: the halves round only their outer ends, and the folder
     * half is pulled back over the name half's stroke by exactly that stroke, so the two
     * outlines meet as one hairline rather than doubling up.
     */
    private fun splitPill(
        files: Button,
        folder: Button,
        column: View,
        rows: LinearLayout,
        peer: PairedPeer,
        thick: Boolean = false,
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        files.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        folder.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.MATCH_PARENT,
        ).apply {
            marginStart = if (thick) -ForkDialog.dp(this@MainActivity, Theme.PILL_MAIN_DP.toInt())
            else -ForkDialog.strokePx(this@MainActivity)
        }
        row.addView(files)
        row.addView(folder)
        // Held anywhere on the row, the column moves or the menu opens — both halves alike.
        holdToMoveOrEdit(files, column, rows, peer)
        holdToMoveOrEdit(folder, column, rows, peer)
        return row
    }

    /** The folder half of a split pill: the glyph alone, with the words on a long press. */
    private fun folderHalf(what: String, main: Boolean = false, onClick: () -> Unit): Button =
        ForkDialog.pill(this, "", ForkDialog.Corners.END, main = main, onClick = onClick).apply {
            ForkDialog.icon(this, R.drawable.ic_directory, sizeDp = 18)
            compoundDrawablePadding = 0
            setPadding(
                ForkDialog.dp(this@MainActivity, 14),
                ForkDialog.dp(this@MainActivity, 8),
                ForkDialog.dp(this@MainActivity, 14),
                ForkDialog.dp(this@MainActivity, 8),
            )
            contentDescription = what
            tooltipText = what
        }

    /**
     * The network route's pickers: files, or one folder — then straight to the device, by
     * way of the picker's callback finding the peer armed here.
     */
    private fun pickForPeer(peer: PairedPeer, folder: Boolean) {
        if (folder) {
            folderPickerSendPeer = peer
            folderPicker.launch(Uri.EMPTY)
        } else {
            filePickerForPeer = peer
            filePicker.launch(arrayOf("*/*"))
        }
    }

    /**
     * Holding a pill starts a drag; letting go without having moved it opens the menu.
     *
     * Both gestures were asked for on the same press (白い熊, 2026-09-11), and this is the
     * arrangement that gives both without a mode: the drag is what a moving finger means, and
     * the menu is what a still one means. `ACTION_DRAG_ENDED` reports whether a drop was
     * handled, which is exactly the distinction — so nothing has to guess from coordinates.
     */
    private fun holdToMoveOrEdit(
        pill: View,
        column: View,
        rows: LinearLayout,
        peer: PairedPeer,
    ) {
        pill.setOnLongClickListener {
            val shadow = View.DragShadowBuilder(column)
            val started = if (Build.VERSION.SDK_INT >= 24) {
                column.startDragAndDrop(null, shadow, column, View.DRAG_FLAG_OPAQUE)
            } else {
                @Suppress("DEPRECATION")
                column.startDrag(null, shadow, column, 0)
            }
            if (!started) {
                // No drag means no ACTION_DRAG_ENDED, so the menu would never appear.
                openDeviceMenu(peer)
                return@setOnLongClickListener true
            }
            column.alpha = 0.4f
            draggedColumnMoved = false
            true
        }
    }

    /**
     * Reorders on the fly: as the shadow passes over a column, the dragged one takes its
     * place. Rearranging during the drag rather than on the drop is what makes the order
     * visible while choosing it, instead of a guess that resolves only once the finger lifts.
     */
    private fun columnDragListener(rows: LinearLayout) = View.OnDragListener { target, event ->
        val dragged = event.localState as? View ?: return@OnDragListener false
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> true
            DragEvent.ACTION_DRAG_ENTERED -> {
                if (target !== dragged) {
                    val from = rows.indexOfChild(dragged)
                    val to = rows.indexOfChild(target)
                    if (from >= 0 && to >= 0) {
                        rows.removeViewAt(from)
                        rows.addView(dragged, to)
                        draggedColumnMoved = true
                    }
                }
                true
            }
            DragEvent.ACTION_DROP -> true
            DragEvent.ACTION_DRAG_ENDED -> {
                dragged.alpha = 1f
                // Only the dragged view's own listener should act on the end, or every
                // column in the row would save the order and open the menu at once.
                if (target === dragged) {
                    if (draggedColumnMoved) {
                        val order = (0 until rows.childCount).mapNotNull {
                            rows.getChildAt(it).tag as? String
                        }
                        pairedController.pairing.reorder(order)
                    } else {
                        // Held and released without moving: that is the menu.
                        (dragged.tag as? String)
                            ?.let { pairedController.pairing.findPeer(it) }
                            ?.let { openDeviceMenu(it) }
                    }
                }
                true
            }
            else -> true
        }
    }

    /** Fork: everything that can be done to one paired device. */
    private fun openDeviceMenu(peer: PairedPeer) {
        DeviceMenu.show(
            activity = this,
            controller = pairedController,
            peer = peer,
            onPickDirectory = { target ->
                folderPickerForPeer = target
                peerFolderPicker.launch(lastReceiveDir())
            },
            onHotspot = { target, sending -> pairedOverHotspot(target, sending) },
            onChanged = { refreshDevicePills() },
        )
    }

    /**
     * Fork: the hotspot route to a paired device. Sending picks files — or, from the folder
     * half of the pill, one folder — first; receiving uses the directory the last receive
     * used, and asks for one only if there isn't one.
     */
    private fun pairedOverHotspot(peer: PairedPeer, sending: Boolean, folder: Boolean = false) {
        if (lanesBlockSingleSlot()) return
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        if (sending) {
            toggleUI(false)
            if (folder) {
                folderPickerHotspotPeer = peer
                folderPicker.launch(Uri.EMPTY)
            } else {
                hotspotPeerForPicker = peer
                filePicker.launch(arrayOf("*/*"))
            }
            return
        }
        val dir = lastReceiveDir()
        if (dir == null) {
            viewModel.outputText(getString(R.string.main_pick_receive_dir))
            return
        }
        toggleUI(false)
        pairedController.overHotspot(peer, sending = false, receiveDir = dir) { }
    }

    private fun getBarcodeLauncher(): ActivityResultLauncher<ScanOptions> {
        return registerForActivityResult(ScanContract()) { result ->
            if (result.contents == null) {
                viewModel.outputText(getString(R.string.main_scan_cancelled))
                viewModel.cleanUpTransfer()
            } else if (viewModel.connectionMode == ConnectionMode.SharedNetwork) {
                // shared network QR codes contain just the password, but accept
                // "ssid;password" too in case the receiver is in hotspot mode
                val parts = result.contents.split(';')
                val password = if (parts.count() > 1) parts[1] else parts[0]
                viewModel.gotSharedNetworkPassword(password)
            } else {
                val ssidAndPassword = result.contents.split(';')
                if (ssidAndPassword.count() > 1) {
                    viewModel.ssid = ssidAndPassword[0]
                    viewModel.password = ssidAndPassword[1]
                } else {
                    viewModel.password = ssidAndPassword[0]
                    val (ssid, _) = getSsidAndKey(viewModel.password)
                    viewModel.ssid = ssid
                }
                // join hotspot
                viewModel.joinHotspot()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The chosen app language back in force first: EMUI drops the per-app language after
        // a sideloaded update.
        AppLanguage.reassert(this)
        super.onCreate(savedInstanceState)
        // Android 15 forces edge-to-edge when targeting SDK 35+: the system bars go
        // transparent and the window draws behind them. enable it on every version for a
        // consistent look, and pad the root view by the bar insets so content (especially
        // the QR code, which is pinned to the top corner) stays out from under the bars.
        enableEdgeToEdge()
        setContentView(layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById<View>(id.root)) { root, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        // set up file and folder pickers
        filePicker = getFilePicker()
        folderPicker = getFolderPicker()

        // set up permissions request
        viewModel.wifiManager = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        viewModel.requestPermissionLauncher = getRequestPermissionLauncher()
        // Registered for the start-button fallback only. Deliberately *not* launched here:
        // Android runs one permission request at a time, and bluetoothOnCreate() already
        // raises one during onCreate. A second launch() in the same window is dropped and its
        // callback fires synchronously with an empty result map — see the guard on the
        // Bluetooth callback. ACCESS_LOCAL_NETWORK is asked for as part of that single
        // request instead, via permissionsToRequest().
        localNetworkPermissionLauncher = getLocalNetworkPermissionLauncher()

        cameraPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                startScannerPreview()
            } else {
                scannerHint?.text =
                    getString(R.string.main_camera_declined)
            }
        }
        viewModel.barcodeLauncher = getBarcodeLauncher()
        // Fork: paired devices.
        pairingScanLauncher = getPairingScanLauncher()
        pairedController = PairedController(applicationContext, viewModel)
        // An unattended transfer lands where the last one did — the same directory the
        // "Receive in ..." button uses, so there is nothing extra to configure.
        pairedController.receiveDirProvider = { lastReceiveDir() }
        // Fork: the narrow-channel dialog, raised by a transfer that finds the PC's Wi-Fi link
        // holding it back (LinkDoctor.kt).
        LinkDoctor.attach(this, pairedController)
        // Fork: a paired device came onto the USB cable or left it — say so once in the log,
        // and redraw the pills, whose top route follows the cable (Cable.kt).
        Cable.peers.observe(this) { now ->
            val before = Cable.announced
            Cable.announced = now
            val name = { id: String -> pairedController.pairing.findPeer(id)?.displayName ?: id }
            for (id in now - before) viewModel.outputText(getString(R.string.pair_cable_on, name(id)))
            for (id in before - now) viewModel.outputText(getString(R.string.pair_cable_off, name(id)))
            refreshDevicePills()
        }
        peerFolderPicker = getPeerFolderPicker()
        findViewById<Button>(id.devicesButton)?.setOnClickListener { openDevicesSheet() }
        // Fork: the "Stay reachable" switch. A foreground service whose notification cannot
        // be shown is a service Android will not let run, so on 13+ the permission comes
        // first; the switch is put back to off until it is granted.
        notificationPermissionLauncher =
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) {
                    requestReachable()
                } else {
                    refreshReachableSwitch()
                    ForkDialog.alert(
                        this,
                        getString(R.string.main_cannot_reachable),
                        getString(R.string.main_cannot_reachable_body),
                    )
                }
            }
        reachableSwitch = findViewById(id.reachableSwitch)
        reachableSwitch.setOnCheckedChangeListener { _, checked ->
            if (settingReachableSwitch) return@setOnCheckedChangeListener
            if (checked) requestReachable() else stopReachable()
        }
        refreshReachableSwitch()
        // The UI page's "Devices" row comes back here rather than growing a second, lesser
        // copy of the sheet on that screen.
        if (intent?.action == ACTION_OPEN_DEVICES) {
            intent.action = null
            window.decorView.post { openDevicesSheet() }
        }
        viewModel.displayQrCode = ::displayQrCode
        viewModel.cleanUpUi = ::cleanUpUi
        viewModel.enableBluetoothUi = ::enableBluetoothUi
        viewModel.promptForPassword = ::promptForPassword
        viewModel.askFileConflict = ::askFileConflict
        viewModel.displaySharedNetworkPassword = ::displaySharedNetworkPassword

        peerGroup = findViewById(id.peerGroup)
        peerInstruction = findViewById(id.peerInstruction)
        connectionGroup = findViewById(id.connectionGroup)
        outputBox = findViewById(id.outputBox)
        // Seed from the ViewModel, which survives rotation, rather than from the saved-state
        // Bundle, which can't hold a long transfer's log (see MainViewModel.outputSnapshot).
        val (transcript, seededThrough) = viewModel.outputSnapshot()
        outputBox.text = transcript
        var lastRenderedLine = seededThrough
        viewModel.output.observe(this) { line ->
            // LiveData redelivers its latest value on (re)subscription; skip it if the seed
            // already covers it, so rotation doesn't duplicate the last line.
            if (line.seq <= lastRenderedLine) return@observe
            lastRenderedLine = line.seq
            outputBox.append(line.text + '\n')
            scrollOutputToBottom()
        }
        scrollOutputToBottom()
        findViewById<View>(id.clearOutputButton).setOnClickListener {
            TransferFeed.clear()
            outputBox.text = ""
            outputBox.scrollTo(0, 0)
        }
        progressBar = findViewById(id.progressBar)
        viewModel.progressBar.observe(this) { value ->
            progressBar.progress = value
        }
        progressDetails = findViewById(id.progressDetails)
        viewModel.progressDetails.observe(this) { details ->
            progressDetails.text = details
            // The bar rides with its own detail line, exactly as totalProgressBar rides with
            // progressTotalDetails below. cleanUpTransfer() already blanks both details strings,
            // so a finished or cancelled transfer puts the bar away with them.
            val show = details.isNotEmpty()
            progressDetails.isVisible = show
            progressBar.isVisible = show
        }
        progressTotalDetails = findViewById(id.progressTotalDetails)
        totalProgressBar = findViewById(id.totalProgressBar)
        viewModel.progressTotalDetails.observe(this) { details ->
            // one file needs no second row -- the two bars would say the same thing
            val show = details.isNotEmpty() && !isSingleFileTotal(details)
            progressTotalDetails.text = details
            progressTotalDetails.isVisible = show
            totalProgressBar.isVisible = show
        }
        viewModel.totalProgressBar.observe(this) { value ->
            totalProgressBar.progress = value
        }
        // Fork: the paired transfers running over this network, one block each.
        LaneViews.bind(
            this,
            findViewById(id.laneScroll),
            findViewById(id.laneList),
        ) { viewModel.transferIsRunning }
        viewModel.transferFinished.observe(this) { finished ->
            // this was firing because when we started observing, we were running viewModel.cleanUpTransfer()
            // no matter what. and then _transferFinished was true. now initializing as false.
            if (finished) {
                viewModel.cleanUpTransfer()
            }
        }

        // Print the greeting as a real line, the way the desktop does, rather than relying on
        // the output box's android:hint. A hint only renders while the view is empty, and
        // since 91e8005 startup emits "Bluetooth initialized" almost immediately, so on any
        // device with Bluetooth on the greeting was overwritten before it could be read.
        // Emitted before bluetoothOnCreate() below so it stays the first line, and only when
        // the transcript is empty so a rotation (which replays the ViewModel's log) doesn't
        // repeat it.
        if (seededThrough == 0L) {
            viewModel.outputText(getString(R.string.welcome))
        }

        // set up bluetooth
        bluetoothOnCreate()

        // connection mode (hotspot vs. shared network). registered after bluetoothOnCreate()
        // so applyConnectionModeUi() gets the last word on peer group visibility.
        connectionGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            viewModel.connectionMode = if (checkedId == id.sharedNetworkButton) {
                ConnectionMode.SharedNetwork
            } else {
                ConnectionMode.Hotspot
            }
            applyConnectionModeUi()
        }
        // the view model survives rotation, so restore its connection mode into the UI
        connectionGroup.check(
            if (viewModel.connectionMode == ConnectionMode.SharedNetwork) {
                id.sharedNetworkButton
            } else {
                id.hotspotButton
            }
        )
        applyConnectionModeUi()

        // start button
        // The two send buttons -- "Files to send" and "Directory to send" -- and, in receive mode,
        // the single button that picks where to receive. They all run the same start, differing
        // only in what gets picked afterwards; this used to be a "Send Folder" tick box that had
        // to be found and ticked before pressing Start (白い熊, 2026-08-08).
        val startButton = findViewById<Button>(id.startButton)
        val sendDirButton = findViewById<Button>(id.sendDirButton)
        startButton.setOnClickListener { startPressed(sendFolder = false) }
        sendDirButton.setOnClickListener { startPressed(sendFolder = true) }

        // cancel button
        val cancelButton = findViewById<Button>(id.cancelButton)
        cancelButton.setOnClickListener {
            // Said here rather than in cleanUpTransfer(), which every finished transfer runs
            // through, successful ones included. Without it the log simply stopped mid-sentence
            // and nothing distinguished a cancelled transfer from one that had died.
            viewModel.outputText(getString(R.string.main_transfer_cancelled))
            viewModel.cleanUpTransfer()
        }

        // Reuse the directory picked last time: identical to picking it again, minus the dialog.
        lastFolderButton = findViewById(id.lastFolderButton)
        lastFolderButton.setOnClickListener {
            val uri = lastReceiveDir() ?: return@setOnClickListener
            if (lanesBlockSingleSlot()) return@setOnClickListener
            viewModel.receiveDir = uri
            viewModel.mode = Mode.Receiving
            // Arm the transfer, exactly as the start button does. Without this the whole receive
            // ran with transferIsRunning false, and the hotspot's onStarted callback -- which
            // treats that flag as "the user cancelled" -- gave the AP straight back 110 ms after
            // the framework handed it over, silently. Every one-tap receive stalled there.
            viewModel.transferIsRunning = true
            // Locked for the same reason as the start button: a recreation mid-transfer loses the
            // Activity state the callbacks are about to come back to.
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
            toggleUI(false)
            beginTransferWithSelection()
        }

        // send/receive. A checked listener rather than a click listener on each button:
        // onRestoreInstanceState reselects the mode with modeGroup.check(), which fires this
        // but not a click, so after a rotation the label stayed at the layout's "Select Files"
        // while Receive was checked.
        val modeGroup = findViewById<MaterialButtonToggleGroup>(id.modeGroup)
        modeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            if (checkedId == id.sendButton) {
                refreshStartLabel()
                sendDirButton.isVisible = true
                refreshLastFolderButton()
            } else {
                sendDirButton.isVisible = false
                refreshLastFolderButton()
                // Switching to Receive abandons a shared selection: those files were handed to us
                // to send, and the button is about to mean "pick where to receive" instead.
                sharedSelectionPending = false
                refreshStartLabel()
            }
            // which side shows the QR code and which scans it depends on this choice
            updateBluetoothHint()
        }

        // about button
        val aboutButton = findViewById<TextView>(id.aboutButton)
        aboutButton.setOnClickListener {
            val aboutFragment = About()
            aboutFragment.show(supportFragmentManager, "alert")
        }

        // 白い熊 魔法絨毯 UI customization page
        val uiButton = findViewById<TextView>(id.uiButton)
        uiButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        // Launched from the share sheet? Preselect what was shared and start looking for the peer.
        // Skipped on a recreate (rotation), where the files are already in the ViewModel, and when
        // the app is reopened from Recents, which delivers the share it was started with again.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents && handleShareIntent(intent)) {
            promptForSharedSelection()
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-apply the UI customizations every time we return to the screen (incl. from the settings page).
        Appearance.apply(this)
        // Fork: Appearance.applyStartButton() knows only about send/receive, so it would put
        // "Files to send" back over a shared selection every time this screen came forward.
        refreshStartLabel()
        refreshDevicePills()
        // and re-evaluate the remembered-directory button: it was previously only refreshed on a
        // mode tap, so on a fresh launch it never appeared at all
        if (this::lastFolderButton.isInitialized) {
            refreshLastFolderButton()
        }
        // permissions may have been granted in system Settings while the app was in the
        // background: recover the Bluetooth switch without requiring a restart (#101)
        if (!bluetoothAvailable && bluetoothPermissionsMissing && checkForBluetoothPermissions()) {
            initializeBluetooth()
        }
        // pick the preview back up if the password dialog was open when we left
        scannerView?.let { if (it.visibility == View.VISIBLE) it.resume() }
        // Fork: be findable and reachable while this screen is up — unless the "Stay
        // reachable" service already is. Both binding would not fail: the listener sets
        // SO_REUSEADDR, so the second bind succeeds and the two silently split the incoming
        // connections between them, which looks like "it works most of the time".
        //
        // With the switch on, the service is the one that listens, here as everywhere; if it
        // is not running the phone has killed it, and coming back to the app is the moment to
        // start it again. It is not started behind the user's back: the notification's Stop
        // and the switch both clear the setting, so a service that is off stays off.
        if (this::pairedController.isInitialized) {
            refreshReachableSwitch()
            if (pairedController.pairing.stayReachable) {
                if (!PresenceService.running) PresenceService.start(this)
            } else if (!PresenceService.running) {
                pairedController.start()
            }
        }
    }

    // ── Fork: "Stay reachable" on the main page ────────────────────────────────────────────

    /** The switch and the line under it, from the stored setting. */
    private fun refreshReachableSwitch() {
        if (!this::reachableSwitch.isInitialized) return
        val on = pairedController.pairing.stayReachable
        settingReachableSwitch = true
        reachableSwitch.isChecked = on
        settingReachableSwitch = false
        // Portrait only, like bluetoothHint: landscape has no room under the switch.
        val hint = findViewById<TextView>(id.reachableHint) ?: return
        hint.text = getString(if (on) R.string.reachableHintOn else R.string.reachableHintOff)
        // Red while it is on, like the UI page's row: this is the one switch with a standing
        // cost, and the colour says so every time the screen is looked at.
        hint.setTextColor(
            if (on) Defaults.RED else (settings.colorOrNull("bluetoothHint.color") ?: Theme.DIM_GOLD)
        )
    }

    /**
     * Turning the switch on. The notification permission first, then a group to be reachable
     * for — a promise to nobody is not worth a notification — and then the service takes over
     * the listening from this Activity, which must let go first or the two split the port.
     */
    private fun requestReachable() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        if (!pairedController.isPaired) {
            refreshReachableSwitch()
            ForkDialog.info(
                this,
                getString(R.string.main_nothing_reachable),
                getString(R.string.main_nothing_reachable_body),
                listOf(
                    getString(R.string.main_cancel) to { d: android.app.Dialog -> d.dismiss() },
                    getString(R.string.main_pair_ellipsis) to { d: android.app.Dialog -> d.dismiss(); openDevicesSheet() },
                ),
                cancelable = true,
            )
            return
        }
        pairedController.pairing.stayReachable = true
        pairedController.stop()
        PresenceService.start(this)
        refreshReachableSwitch()
    }

    /**
     * Turning it off. The service lets go of the port on its own thread a moment after
     * stopService() returns, so this Activity's own listener is started a beat later — and
     * only if the screen is still up and nothing turned the switch back on meanwhile.
     */
    private fun stopReachable() {
        pairedController.pairing.stayReachable = false
        PresenceService.stop(this)
        refreshReachableSwitch()
        window.decorView.postDelayed({
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                !pairedController.pairing.stayReachable && !PresenceService.running
            ) {
                pairedController.start()
            }
        }, 400)
    }

    override fun onPause() {
        super.onPause()
        // never hold the camera open behind another app: the dialog survives, the preview restarts
        // in onResume()
        scannerView?.pause()
        // Fork: drop presence and the listener with the screen. The MulticastLock the
        // responder holds is the expensive part — it switches off the Wi-Fi chip's multicast
        // filtering — and leaving it held behind another app is exactly the standing cost
        // this design exists to avoid. A transfer already under way is not affected: it owns
        // its own socket, not the listener's.
        if (this::pairedController.isInitialized && !viewModel.transferIsRunning &&
            !TransferLanes.anyActive && !PresenceService.running
        ) {
            pairedController.stop()
        }
    }

    // The directory picked last time, remembered across restarts so receiving is one tap. The tree
    // Uri only survives a restart if we take a persistable grant for it, which the picker does not
    // do on its own.
    private fun rememberReceiveDir(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        } catch (e: Exception) {
            Log.i("Receive", "Could not persist directory permission: $e")
        }
        settings.setText("receive.lastDir", uri.toString())
        refreshLastFolderButton()
    }

    private fun lastReceiveDir(): Uri? {
        val stored = settings.text("receive.lastDir")
        return if (stored.isEmpty()) null else Uri.parse(stored)
    }

    private fun refreshLastFolderButton() {
        val uri = lastReceiveDir()
        val receiving = findViewById<MaterialButtonToggleGroup>(id.modeGroup)?.checkedButtonId == id.receiveButton
        val show = uri != null && receiving && findViewById<Button>(id.startButton).isVisible
        lastFolderButton.isVisible = show
        if (uri != null) {
            val name = DocumentFile.fromTreeUri(applicationContext, uri)?.name
                ?: uri.lastPathSegment ?: uri.toString()
            lastFolderButton.text = getString(R.string.receiveIn, name)
        }
    }


    // What both send buttons (and the receive button, which is the same view) do: arm the transfer,
    // lock the UI, read the mode and peer, then open the picker the pressed button implies.
    private fun startPressed(sendFolder: Boolean) {

        // Fork: hotspot and password-mode transfers have the Wi-Fi to themselves.
        if (lanesBlockSingleSlot()) {
            return
        }

        // Fallback for a denial at launch. Checked here rather than in startHotspot()
        // because that only covers the hosting path — joining a hotspot and shared network
        // mode need this just as much, and shared network mode never calls startHotspot()
        // at all. Runs before any transfer state is touched, so bailing out is a plain
        // return rather than a half-started transfer to unwind.
        if (blockedOnLocalNetworkPermission()) {
            return
        }

        // determine send/receive, peer, show file pickers, show or read qr code, or display wifi info
        // then start or join tcp server and start sending or receiving files

        // register that the transfer is running. this is needed so that if the hotspot is kicked off, then the cancel button is hit,
        // the hotspot onStarted callback can bail out.
        viewModel.transferIsRunning = true
        // clear any hotspot flag left over from a previous transfer so this one can start one
        viewModel.hotspotRunning = false

        // disable UI elements while transfer is running
        toggleUI(false)

        // prevent screen rotation while transfer is running
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED

        // get mode
        val modeGroup = findViewById<MaterialButtonToggleGroup>(id.modeGroup)
        val selectedMode = modeGroup.checkedButtonId
        this.viewModel.mode = when (selectedMode) {
            id.sendButton -> Mode.Sending
            id.receiveButton -> Mode.Receiving
            else -> {
                viewModel.outputText(getString(R.string.main_must_select_mode))
                viewModel.cleanUpTransfer()
                return
            }
        }

        // get peer. not needed in shared network mode (discovery finds the peer)
        // or when using bluetooth (peer OS is exchanged over BLE)
        val selectedPeer = peerGroup.checkedButtonId
        if (viewModel.connectionMode == ConnectionMode.Hotspot && !viewModel.bluetooth.active) {
            this.viewModel.peer = when (selectedPeer) {
                id.androidButton -> Peer.Android
                id.iosButton -> Peer.iOS
                id.linuxButton -> Peer.Linux
                id.macButton -> Peer.macOS
                id.windowsButton -> Peer.Windows
                else -> {
                    viewModel.outputText(getString(R.string.main_must_select_os))
                    viewModel.cleanUpTransfer()
                    return
                }
            }
        }

        // which of the two send buttons was pressed
        this.viewModel.sendFolder = sendFolder

        when (viewModel.mode) {
            Mode.Sending -> {
                if (viewModel.sendFolder) {
                    // Picking a directory replaces whatever the share sheet handed us -- including
                    // a shared folder, which is armed like any other selection and confirmed with
                    // the files button. This button stays the way to choose a different one
                    // (白い熊, 2026-09-06).
                    sharedSelectionPending = false
                    folderPicker.launch(Uri.EMPTY)
                } else if (sharedSelectionPending) {
                    // The files were chosen in the other app; this press is the confirmation, and
                    // the connection type is whatever has been selected in the meantime. Opening
                    // the picker here would ask for a choice that has already been made.
                    sharedSelectionPending = false
                    beginTransferWithSelection()
                } else {
                    filePicker.launch(arrayOf("*/*"))
                }
            }
            Mode.Receiving -> folderPicker.launch(Uri.EMPTY)
        }

    }

    // Bluetooth is usable in both connection modes (fork, 白い熊 2026-08-07): in hotspot mode it
    // negotiates the hotspot credentials, in shared network mode it carries the transfer password
    // alone. The switch itself belongs to the user -- changing the connection mode never turns it
    // on or off, and the choice outlives a restart (useBluetoothRemembered). Only Bluetooth being
    // unavailable overrides it, and that disables the switch rather than pretending it is off.
    private fun applyConnectionModeUi() {
        val sharedNetwork = viewModel.connectionMode == ConnectionMode.SharedNetwork
        // usable if initialized, or if only permissions are missing (tapping the
        // switch then re-requests them, #101)
        setBluetoothSwitchEnabled(bluetoothAvailable || bluetoothPermissionsMissing)
        if (!bluetoothAvailable) {
            setBluetoothSwitchChecked(false)
        }
        // the switch listener only runs when the value actually changes, so assert this here too
        // rather than leaving "Bluetooth is on" and "the switch is on" free to disagree
        viewModel.bluetooth.active = bluetoothSwitch.isChecked
        bluetoothIcon.isVisible = bluetoothSwitch.isChecked
        // peer OS comes from discovery in shared network mode and over BLE when Bluetooth is on,
        // so the group is only asked for in hotspot mode without Bluetooth. Set after the switch
        // listener has run, since that makes the peer group visible.
        val needPeer = !sharedNetwork && !viewModel.bluetooth.active
        peerGroup.isVisible = needPeer
        peerInstruction.isVisible = needPeer
        updateBluetoothHint()
    }

    // The line under the switch. With Bluetooth off it says who will display the QR code and
    // password and who will scan or type it -- before the transfer starts, rather than when the QR
    // code is already on screen (白い熊 2026-08-07). Hotspot mode stays deliberately vague about
    // which device is which: there it follows from the peer's OS, not from send/receive.
    // Portrait only: the landscape layout has no room under the switch, and findViewById returns
    // null there, which this tolerates.
    private fun updateBluetoothHint() {
        val hint = findViewById<TextView>(id.bluetoothHint) ?: return
        val sending = findViewById<MaterialButtonToggleGroup>(id.modeGroup)?.checkedButtonId
        hint.text = when {
            bluetoothSwitch.isChecked -> getString(R.string.bluetoothHintOn)
            viewModel.connectionMode != ConnectionMode.SharedNetwork ->
                getString(R.string.bluetoothHintHotspot)
            sending == id.sendButton -> getString(R.string.bluetoothHintSending)
            sending == id.receiveButton -> getString(R.string.bluetoothHintReceiving)
            else -> getString(R.string.bluetoothHintOff)
        }
    }


    // The other device already has a file we are about to send. Asked here, on the sending device,
    // because this is where the user who chose the files is -- upstream decides it silently on the
    // receiving one. Fork-only: the exchange behind it is version-guarded (see confirmVersion).
    private fun askFileConflict(
        who: String,
        name: String,
        identical: Boolean,
        moreFiles: Boolean,
        answer: (FileConflictAnswer) -> Unit,
    ) {
        val box = ForkDialog.box(this)
        // Named when it is known: with several transfers running, "the other device" is no
        // longer one device.
        box.addView(
            ForkDialog.heading(this, if (who.isEmpty()) getString(R.string.main_other_has_file) else getString(R.string.main_who_has_file, who))
        )
        box.addView(ForkDialog.spacer(this, 10))
        box.addView(
            TextView(this).apply {
                text = if (identical) getString(R.string.main_already_identical, name)
                        else getString(R.string.main_already_different, name)
                setTextColor(ForkDialog.accent(this@MainActivity))
                textSize = 15f
            }
        )

        // The rename field, only used if Rename is chosen; pre-filled the way the desktop does.
        val input = EditText(this).apply {
            setText(suggestRename(name))
            setTextColor(ForkDialog.accent(this@MainActivity))
            setHintTextColor(ForkDialog.accent(this@MainActivity))
            inputType = InputType.TYPE_CLASS_TEXT
            visibility = View.GONE
        }
        box.addView(ForkDialog.spacer(this, 10))
        box.addView(input)

        // Offered only while files remain: on the last one it would be a control that does nothing.
        // Said only when it is ticked, because it only matters then -- a repeated rename has no box
        // to type in, so it becomes "keep both" with an automatic name.
        val hint = ForkDialog.note(this, getString(R.string.main_rename_note)).apply {
            visibility = View.GONE
            setPadding(ForkDialog.dp(this@MainActivity, 34), 0, 0, 0)
        }
        val applyToAll = if (moreFiles) {
            ForkDialog.checkbox(this, getString(R.string.main_apply_all)).also {
                it.setOnCheckedChangeListener { _, checked ->
                    hint.visibility = if (checked) View.VISIBLE else View.GONE
                    // A rename that stands for every file names them itself, so there is nothing
                    // to type; the box goes away again if the tick is taken back.
                    if (checked) input.visibility = View.GONE
                }
                box.addView(ForkDialog.spacer(this, 4))
                box.addView(it)
                box.addView(hint)
            }
        } else {
            null
        }

        val dialog = ForkDialog.wrap(this, box, cancelable = false)
        var answered = false
        val finish = { choice: FileConflictChoice ->
            if (!answered) {
                answered = true
                dialog.dismiss()
                answer(FileConflictAnswer(choice, applyToAll?.isChecked == true))
            }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            clipChildren = false
            setPadding(0, ForkDialog.dp(this@MainActivity, 16), 0, 0)
        }
        val gap = { view: Button ->
            view.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = ForkDialog.dp(this@MainActivity, 10) }
            }
        }
        row.addView(gap(ForkDialog.pill(this, getString(R.string.main_skip)) { finish(FileConflictChoice.Skip) }))
        // First tap reveals the name field, second tap sends it -- one dialog, no second window.
        // Under "apply to all" there is no field: the name is derived per file, so one tap is all.
        val renameButton = ForkDialog.pill(this, getString(R.string.main_rename)) {}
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
            ForkDialog.pill(this, getString(R.string.main_overwrite), destructive = true) { finish(FileConflictChoice.Overwrite) }
        )
        box.addView(row)

        dialog.show()
    }

    // shared network mode, sending: ask for the password displayed on the receiving device
    // Shared network mode, sending: one dialog that scans AND types. The camera preview is embedded
    // here rather than launched as zxing's full-screen CaptureActivity, so the password field stays
    // on screen the whole time -- there is nothing to back out of to reach the keyboard, which is
    // what a separate full-window scanner forced.
    //
    // The preview is only started once CAMERA has been granted; refused, or on a device without a
    // camera, the dialog quietly becomes the typing dialog it already is.
    private fun promptForPassword() {
        val accent = ForkDialog.accent(this)
        val box = ForkDialog.box(this)
        box.addView(ForkDialog.heading(this, getString(R.string.main_password_title)))
        box.addView(ForkDialog.spacer(this, 12))

        val preview = DecoratedBarcodeView(this).apply {
            setStatusText("")
            barcodeView.decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ForkDialog.dp(this@MainActivity, 200),
            )
            visibility = View.GONE   // shown by startScannerPreview() once permission is in hand
        }
        box.addView(preview)
        box.addView(ForkDialog.spacer(this, 10))

        val hintLabel = ForkDialog.label(
            this,
            getString(R.string.main_point_camera),
        )
        box.addView(hintLabel)
        box.addView(ForkDialog.spacer(this, 6))

        val input = EditText(this).apply {
            hint = getString(R.string.main_password_title)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setTextColor(accent)
            setHintTextColor((accent and 0x00FFFFFF) or 0x80000000.toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        box.addView(input)

        val dialog = ForkDialog.wrap(this, box, cancelable = false)
        scannerView = preview
        scannerHint = hintLabel

        // Everything that closes this dialog goes through here, so the camera is released exactly
        // once however the dialog ends -- scanned, typed, or cancelled.
        val close = {
            preview.pause()
            scannerView = null
            scannerHint = null
            dialog.dismiss()
        }
        val accept = { entered: String ->
            if (entered.length < 10) {
                viewModel.outputText(getString(R.string.main_password_short))
                close()
                viewModel.cleanUpTransfer()
            } else {
                close()
                viewModel.gotSharedNetworkPassword(entered)
            }
        }

        preview.decodeSingle(object : BarcodeCallback {
            override fun barcodeResult(result: BarcodeResult) {
                val text = result.text ?: return
                // shared network QR codes carry just the password, but accept "ssid;password" too
                // in case the other device is showing a hotspot-mode code
                val parts = text.split(';')
                accept((if (parts.size > 1) parts[1] else parts[0]).trim())
            }

            override fun possibleResultPoints(resultPoints: MutableList<ResultPoint>?) {}
        })

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            clipChildren = false
            setPadding(0, ForkDialog.dp(this@MainActivity, 16), 0, 0)
        }
        row.addView(
            ForkDialog.pill(this, getString(R.string.main_cancel)) {
                close()
                viewModel.outputText(getString(R.string.main_transfer_cancelled))
                viewModel.cleanUpTransfer()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = ForkDialog.dp(this@MainActivity, 10) }
            },
        )
        row.addView(ForkDialog.pill(this, getString(R.string.main_ok), main = true) { accept(input.text.toString().trim()) })
        box.addView(row)

        dialog.show()
        startScannerPreview()
    }

    // Starts the embedded preview if we may use the camera, and asks for it if we have not been
    // told yet. A refusal is not fatal: the dialog stays up and the password can be typed.
    private fun startScannerPreview() {
        val preview = scannerView ?: return
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            preview.visibility = View.VISIBLE
            preview.resume()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // shared network mode, receiving: show the generated password as a QR code with the password
    // itself printed underneath it, so both ways of passing it over are on screen at once and
    // nothing has to be dismissed first. (it's also in the output box, as a record.)
    private fun displaySharedNetworkPassword(password: String) {
        runOnUiThread {
            val qrCode = findViewById<ImageView>(id.qrCodeView)
            viewModel.qrBitmap = getQrCodeBitmapWithCaption(password, password)
            // never tint a QR code -- it must stay black on white to scan. The logo that normally
            // occupies this ImageView is tinted yellow by the fork, and that filter outlives the
            // drawable, so without clearing it here the code came out yellow on black.
            qrCode.colorFilter = null
            qrCode.tag = Appearance.QR_TAG
            qrCode.setImageBitmap(viewModel.qrBitmap)
            qrCode.bringToFront()
        }
    }

    /**
     * Fork: hotspot and password-mode transfers run on the single slot and have the Wi-Fi to
     * themselves — a hotspot takes this device off the network the lanes are running on. True,
     * with the reason in the log, when lanes are in the way of starting one.
     */
    private fun lanesBlockSingleSlot(): Boolean {
        if (!TransferLanes.anyActive) return false
        viewModel.outputText(
            getString(R.string.main_lanes_block)
        )
        return true
    }

    private fun cleanUpUi() {
        // toggle UI and replace icon
        runOnUiThread {
            // The lanes hold the orientation too, for as long as there are any — see
            // observeLanes().
            if (!TransferLanes.anyActive) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            toggleUI(true)
            val qrCode = findViewById<ImageView>(id.qrCodeView)
            val drawable = AppCompatResources.getDrawable(applicationContext, R.drawable.icon1024)
            qrCode.setImageDrawable(drawable)
            qrCode.tag = null
            // The logo is back — re-apply its tint (cleared while a QR code was shown).
            Appearance.applyLogoTint(this)
        }
    }

    private fun displayQrCode(ssid: String, password: String) {
        if (viewModel.peer == Peer.iOS || viewModel.peer == Peer.Android) {
            // display qr code
            val qrCode = findViewById<ImageView>(id.qrCodeView)
            viewModel.qrBitmap = getQrCodeBitmap(ssid, password)
            qrCode.colorFilter = null   // never tint a QR code — it must stay black/white to scan
            qrCode.tag = Appearance.QR_TAG
            qrCode.setImageBitmap(viewModel.qrBitmap)
            qrCode.bringToFront()
        } else { // peer is macOS, because if windows or linux we wouldn't be hosting
            ForkDialog.alert(
                this,
                getString(R.string.main_mac_title),
                getString(R.string.main_mac_body, ssid, password),
            )
        }
    }

    private fun toggleUI(enabled: Boolean) {
        findViewById<Button>(id.sendButton).isEnabled = enabled
        findViewById<Button>(id.receiveButton).isEnabled = enabled
        findViewById<Button>(id.hotspotButton).isEnabled = enabled
        findViewById<Button>(id.sharedNetworkButton).isEnabled = enabled
        findViewById<Button>(id.androidButton).isEnabled = enabled
        findViewById<Button>(id.iosButton).isEnabled = enabled
        findViewById<Button>(id.linuxButton).isEnabled = enabled
        findViewById<Button>(id.macButton).isEnabled = enabled
        findViewById<Button>(id.windowsButton).isEnabled = enabled
        // Cleared while a transfer runs, not merely greyed out — the same as the other half of its
        // row. The start button goes invisible below and the cancel button takes its place, so a
        // still-visible "Directory to send" sat next to CANCEL TRANSFER offering something that was
        // no longer on offer (白い熊, 2026-08-10). Restored from the mode, which is what governs it
        // the rest of the time: it belongs to send mode alone.
        findViewById<Button>(id.sendDirButton).let { dir ->
            dir.isEnabled = enabled
            val sending = findViewById<MaterialButtonToggleGroup>(id.modeGroup)
                ?.checkedButtonId == id.sendButton
            dir.isVisible = enabled && sending
        }

        findViewById<Button>(id.startButton).isInvisible = !enabled
        findViewById<Button>(id.cancelButton).isInvisible = enabled

        findViewById<TextView>(id.aboutButton).isClickable = enabled
        setBluetoothSwitchEnabled(
            enabled && (bluetoothAvailable || bluetoothPermissionsMissing)
        )

        // Last, not first. refreshLastFolderButton() decides visibility partly from the start
        // button's, so running it ahead of the line above made it read the value left over from the
        // transfer that had just ended -- and the one-tap receive button stayed gone until the mode
        // buttons were tapped again.
        if (this::lastFolderButton.isInitialized) {
            if (enabled) refreshLastFolderButton() else lastFolderButton.isVisible = false
        }
    }

    // The switch paints its thumb, track and label from state lists keyed on the view's
    // drawable state, and the Material switch drawables animate between those states. Setting
    // isEnabled updates the state but the repaint could be dropped — a transition started while
    // the transfer was running, or while the window wasn't drawing, left the switch showing the
    // disabled colors after the transfer ended and only correcting itself on the next drawable
    // state change, i.e. when the user touched it. Re-resolve the state and snap the drawables
    // (and any half-finished thumb animation) to it so a change to the switch is always visible
    // immediately. Every isEnabled write goes through here so no call site can reintroduce it.
    // Every programmatic check/uncheck goes through here, so the listener can tell the app's own
    // writes from the user's tap and only remember the latter.
    private fun setBluetoothSwitchChecked(checked: Boolean) {
        settingBluetoothSwitch = true
        bluetoothSwitch.isChecked = checked
        settingBluetoothSwitch = false
    }

    private fun setBluetoothSwitchEnabled(enabled: Boolean) {
        bluetoothSwitch.isEnabled = enabled
        bluetoothSwitch.refreshDrawableState()
        bluetoothSwitch.jumpDrawablesToCurrentState()
        bluetoothSwitch.invalidate()
    }

    // The output box is a bare TextView, not a ScrollView. android:gravity="bottom" keeps the
    // newest line visible only while the log is shorter than the box: TextView clamps its
    // vertical gravity offset to zero once the text is taller than the view, so past that point
    // the box pins to the top and stops following, which is why long transfers appear to stall.
    // scrollbars="vertical" only draws the scrollbar; it doesn't move the view. So scroll it
    // ourselves after every line, as the desktop and Apple apps already do.
    private fun scrollOutputToBottom() {
        // post() because append() invalidates the layout — the new line's position isn't
        // measurable until the next pass.
        outputBox.post {
            val layout = outputBox.layout ?: return@post
            if (layout.lineCount == 0) return@post
            val visibleHeight =
                outputBox.height - outputBox.compoundPaddingTop - outputBox.compoundPaddingBottom
            val overflow = layout.getLineBottom(layout.lineCount - 1) - visibleHeight
            // Below the overflow point this is a no-op scroll to 0, leaving gravity="bottom"
            // to hold the text against the bottom edge as before.
            outputBox.scrollTo(0, overflow.coerceAtLeast(0))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // NB: the output log is deliberately not saved here — it lives in the ViewModel so it
        // can't overflow the Binder transaction buffer. See MainViewModel.outputSnapshot().
        val modeGroup = findViewById<MaterialButtonToggleGroup>(id.modeGroup)
        val modeIndex = when (modeGroup.checkedButtonId) {
            id.sendButton -> 1
            id.receiveButton -> 2
            else -> 0
        }
        outState.putInt("mode", modeIndex)
        val peerGroup = findViewById<MaterialButtonToggleGroup>(id.peerGroup)
        val peerIndex = when (peerGroup.checkedButtonId) {
            id.androidButton -> 1
            id.iosButton -> 2
            id.linuxButton -> 3
            id.macButton -> 4
            id.windowsButton -> 5
            else -> 0
        }
        outState.putInt("peer", peerIndex)
        val transferRunning = !findViewById<Button>(id.startButton).isVisible
        outState.putBoolean("transferRunning", transferRunning)
        val progressBarValue = findViewById<ProgressBar>(id.progressBar).progress
        outState.putInt("progress", progressBarValue)
        outState.putBoolean("bluetoothEnabled", bluetoothSwitch.isEnabled)
        outState.putBoolean("sharedNetwork", viewModel.connectionMode == ConnectionMode.SharedNetwork)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        val modeGroup = findViewById<MaterialButtonToggleGroup>(id.modeGroup)
        when (savedInstanceState.getInt("mode")) {
            1 -> modeGroup.check(id.sendButton)
            2 -> modeGroup.check(id.receiveButton)
        }
        val peerGroup = findViewById<MaterialButtonToggleGroup>(id.peerGroup)
        when (savedInstanceState.getInt("peer")) {
            1 -> peerGroup.check(id.androidButton)
            2 -> peerGroup.check(id.iosButton)
            3 -> peerGroup.check(id.linuxButton)
            4 -> peerGroup.check(id.macButton)
            5 -> peerGroup.check(id.windowsButton)
        }
        // Fork: only if the transfer is still alive. When the process was killed in the
        // background the Bundle still says "running", and the screen came back with Cancel
        // showing over an empty log and nothing behind it (白い熊, 2026-11-14).
        val transferRunning = savedInstanceState.getBoolean("transferRunning") &&
            viewModel.transferIsRunning
        toggleUI(!transferRunning)
        if (transferRunning) {
            viewModel.qrBitmap?.let {
                findViewById<ImageView>(id.qrCodeView).apply {
                    colorFilter = null   // restored view is showing a QR code; keep it untinted
                    tag = Appearance.QR_TAG
                    setImageBitmap(it)
                }
            }
        }
        findViewById<ProgressBar>(id.progressBar).progress = savedInstanceState.getInt("progress")
        setBluetoothSwitchEnabled(savedInstanceState.getBoolean("bluetoothEnabled"))
        // restore connection mode last: checking the button fires the listener, which
        // reapplies peer group visibility and the bluetooth switch state
        connectionGroup.check(
            if (savedInstanceState.getBoolean("sharedNetwork")) {
                id.sharedNetworkButton
            } else {
                id.hotspotButton
            }
        )
    }

    // bluetooth

    // What we ask for at startup. The Bluetooth half is settled from Android 12; the WiFi half is
    // what moves. NEARBY_WIFI_DEVICES took over from ACCESS_FINE_LOCATION as the permission
    // startLocalOnlyHotspot() wants in Android 13, and asking for it here rather than leaving
    // startHotspot() to request it means the prompt lands with the others at startup instead of
    // interrupting a transfer that is already half-negotiated over Bluetooth. Location is not in
    // the 33+ list at all -- BLUETOOTH_SCAN carries neverForLocation, so scanning no longer needs
    // it, and the manifest stops declaring it above API 32.
    private var permissions = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.NEARBY_WIFI_DEVICES,
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> arrayOf(
            // NEARBY_WIFI_DEVICES does not exist below 33, so the hotspot still needs this one
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
        )
        else -> arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.BLUETOOTH_ADMIN,
            Manifest.permission.BLUETOOTH,
        )
    }

    // Logcat, not outputText: a raw permission constant is developer information, and this
    // runs on every onResume as well as at startup, so on a first launch the transfer output
    // opened with several lines of android.permission.* before the user had done anything.
    // The user-facing half of this is the denial message in the request callback, which says
    // what to do about it.
    private fun checkForBluetoothPermissions(): Boolean {
        for (permission in permissions) {
            if (ActivityCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                Log.i("Flying Carpet", "Missing permission: $permission")
                return false
            }
        }
        Log.i("Flying Carpet", "All permissions granted")
        return true
    }

    private fun bluetoothOnCreate() {
        val bluetoothManager = getSystemService(BluetoothManager::class.java)
        viewModel.bluetooth.bluetoothManager = bluetoothManager

        bluetoothRequestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results: Map<String, Boolean> ->
            // An empty map means the request never reached the user: Android drops a
            // permission request raised while another is already in flight, and dispatches
            // the empty result synchronously, inside the launch() call. The loop below then
            // never runs, allPermissionsGranted stays true, and initializeBluetooth() is
            // re-entered — which finds the permissions still missing and launches again,
            // recursing until the stack overflows. Cheap to hit: any second launch() during
            // onCreate was enough. Bail instead; the switch stays tappable to retry (#101).
            if (results.isEmpty()) {
                Log.e("Bluetooth", "Permission request returned no results; not retrying")
                return@registerForActivityResult
            }
            var allPermissionsGranted = true
            for (result in results) {
                // one logcat line per permission rather than four constants in the output box;
                // the single summary below is what the user needs
                Log.i("Flying Carpet", "Have permission ${result.key}: ${result.value}")
                // Only the Bluetooth permissions gate Bluetooth. ACCESS_LOCAL_NETWORK is in
                // the same request but denying it must not disable BLE — it only affects
                // whether a transfer can reach the peer, which the start button reports.
                if (!result.value && result.key in permissions) {
                    allPermissionsGranted = false
                }
            }
            if (allPermissionsGranted) {
                viewModel.outputText(getString(R.string.main_bt_granted))
                initializeBluetooth()
            } else {
                // leave the switch enabled: tapping it re-requests permissions (#101)
                viewModel.outputText(getString(R.string.main_bt_denied))
                Log.e("Bluetooth", "To use Flying Carpet, either grant Bluetooth permissions to the app, or turn off the Use Bluetooth switch.")
                setBluetoothSwitchChecked(false)
            }
        }

        bluetoothIcon = findViewById(id.bluetoothIcon)
        // the idle tint comes from the fork's Appearance layer rather than a hardcoded black:
        // the icon's resting color must follow the theme, or it goes invisible against the
        // dark background from the end of the first transfer (when status goes back to false).
        viewModel.bluetooth.status.observe(this) {
            bluetoothIcon.drawable.setTint(Appearance.bluetoothIconColor(this, it))
        }
        bluetoothSwitch = findViewById(id.bluetoothSwitch)
        bluetoothSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked && !bluetoothAvailable) {
                // user is turning Bluetooth on after a permission denial: retry
                // initialization, which re-requests permissions if still missing (#101).
                // uncheck first; initializeBluetooth() checks it on success.
                setBluetoothSwitchChecked(false)
                initializeBluetooth()
                return@setOnCheckedChangeListener
            }
            bluetoothIcon.isVisible = isChecked
            // shared network mode never asks for the peer OS, Bluetooth or not: discovery finds it
            val needPeer = !isChecked && viewModel.connectionMode == ConnectionMode.Hotspot
            peerGroup.isVisible = needPeer
            peerInstruction.isVisible = needPeer
            viewModel.bluetooth.active = isChecked
            updateBluetoothHint()
            // remember it across restarts -- but only when this is the user's doing, not the app
            // reasserting the UI (an unavailable radio, a failed callback)
            if (settingBluetoothSwitch) return@setOnCheckedChangeListener
            settings.setText(USE_BLUETOOTH_KEY, if (isChecked) "1" else "0")
        }

        // Register for bluetooth bonding events exactly once, and against the application rather
        // than this Activity: the receiver belongs to the ViewModel and outlives us, so a second
        // registration from a recreated Activity would deliver every bond broadcast twice.
        if (!viewModel.bluetooth.receiverRegistered) {
            val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            applicationContext.registerReceiver(viewModel.bluetooth.bluetoothReceiver, filter)
            viewModel.bluetooth.receiverRegistered = true
        }

        if (initializeBluetooth()) {
            viewModel.outputText(getString(R.string.main_bt_initialized))
        } else if (bluetoothPermissionsMissing) {
            // a permission request is in flight; its callback re-runs
            // initializeBluetooth() if granted. keep the switch enabled so the user
            // can re-trigger the request by tapping it after a denial (#101).
        } else {
            // Bluetooth merely being switched off arrives here by the same route as a device
            // with no BLE support — openGattServer() returns null either way — and "can't use"
            // reads as a hardware verdict, so name which one it is.
            val adapter = viewModel.bluetooth.bluetoothManager.adapter
            if (adapter != null && !adapter.isEnabled) {
                viewModel.outputText(getString(R.string.main_bt_off))
            } else {
                viewModel.outputText(getString(R.string.main_bt_unusable))
            }
            setBluetoothSwitchChecked(false)
            setBluetoothSwitchEnabled(false)
        }
    }

    private fun initializeBluetooth(): Boolean {
        if (!checkForBluetoothPermissions()) {
            Log.e("Bluetooth", "Missing permissions")
            bluetoothPermissionsMissing = true
            bluetoothAvailable = false
            viewModel.bluetooth.active = false
            setBluetoothSwitchChecked(false)
            applyConnectionModeUi()
            bluetoothRequestPermissionLauncher.launch(permissionsToRequest())
            return false
        }
        bluetoothPermissionsMissing = false
        // Bluetooth was already granted, so the request above -- the one ACCESS_LOCAL_NETWORK
        // rides on -- never went out. Ask for it on its own instead. No dialog is in flight in
        // this branch, so there is nothing for Android to drop.
        requestLocalNetworkPermissionAtLaunch()
        var initialized = false
        try {
            val initializedPeripheral = viewModel.bluetooth.initializePeripheral(this)
            val initializedCentral = viewModel.bluetooth.initializeCentral()
            if (!initializedPeripheral) {
                Log.e("Bluetooth", "Device cannot act as a Bluetooth peripheral")
            } else if (!initializedCentral) {
                Log.e("Bluetooth", "Device cannot act as a Bluetooth central")
            } else {
                initialized = true
            }
        } catch (e: Exception) {
            Log.e("Bluetooth", "Could not initialize Bluetooth: $e")
        }
        bluetoothAvailable = initialized
        // Not plain `isChecked = initialized`: an available radio comes up in whatever state it was
        // last left in (on for a first run), and this write must not be recorded as the user's own.
        setBluetoothSwitchChecked(initialized && useBluetoothRemembered())
        viewModel.bluetooth.active = bluetoothSwitch.isChecked
        applyConnectionModeUi()
        return initialized
    }

    // disable Bluetooth if a callback fails. every caller is a BLE callback, which the OS
    // delivers on a binder thread, so hop to the UI thread before touching these views —
    // unchecking the switch fires its listener, which changes the peer group's visibility and
    // would hit ViewRootImpl's thread check.
    private fun enableBluetoothUi(enabled: Boolean) {
        runOnUiThread {
            setBluetoothSwitchChecked(enabled)
            setBluetoothSwitchEnabled(enabled)
            bluetoothIcon.isVisible = enabled
        }
    }
}

// TODO:
//   share sheet
//   open folder button after receiving
//   need to not start peripheral when receiving, or central when sending? other how to check if we can initialize?
//   one permission check for all permissions?
//   transfer "completing" if receiving end quit?
//   test what happens if wifi is turned off - done. hotspot still runs, not sure about joining.
//   don't show progress bar till transfer starts?

// https://developers.google.com/ml-kit/code-scanner
