const { core, dialog, os } = window.__TAURI__;
import { QRCode } from './deps/qrcode.js'
import { t, N_, onLanguageChange } from './i18n.js'
import { isSingleFile } from './lanes.js'

let aboutButton;
let canUseBluetooth = false;
let usingBluetooth;
let bluetoothSwitch;
// Set by whichever of the two send buttons started this transfer: "Files to send" or
// "Directory to send". It replaced a "Send Folder" tick box that had to be found and ticked
// before pressing Start (白い熊, 2026-08-08).
let sendingFolder = false;
let peerLabel;
let peerBox;
let outputBox;
let startButton;
let cancelButton;
let progressBar;
let lastDirButton;
let progressDetails;
let progressTotalDetails;
let totalProgressBar;
let appWindow;
let connectionModeLabel;
let connectionModeBox;

let selectedMode;
let selectedPeer;
let selectedFiles;
let selectedFolder;
// Fork default: Shared Network rather than upstream's Hotspot.
let connectionMode = 'shared_network';

// 'idle' -> 'starting' (user is picking files/password) -> 'running' -> 'cancelling' -> 'idle'.
// Everything that can kick off or stop a transfer (the buttons, Enter, drag and drop) checks
// this first, so clicks that arrive while a transfer is starting or winding down are dropped
// instead of queueing up behind it. The backend enforces the same rule independently.
let transferState = 'idle';

// save UI if user refreshes
window.onunload = () => {
  let uiState = {
    usingBluetooth: usingBluetooth,
    // canUseBluetooth:
    sendingFolder: sendingFolder,
    selectedMode: selectedMode,
    selectedPeer: selectedPeer,
    selectedFiles: selectedFiles,
    selectedFolder: selectedFolder,
    output: outputBox.innerText,
    transferRunning: startButton.style.display === 'none',
    progressBarValue: progressBar.value,
    progressBarVisible: progressBar.style.display !== 'none',
    connectionMode: connectionMode,
    progressDetailsText: progressDetails.innerText,
    progressTotalText: progressTotalDetails.innerText,
    totalProgressValue: totalProgressBar.value,
  };
  let uiJSON = JSON.stringify(uiState);
  sessionStorage.setItem('pageState', uiJSON);
}

window.addEventListener('DOMContentLoaded', async () => {
  aboutButton = document.getElementById('aboutButton');
  peerLabel = document.getElementById('peerLabel');
  peerBox = document.getElementById('peerBox');
  outputBox = document.getElementById('outputBox');
  startButton = document.getElementById('startButton');
  cancelButton = document.getElementById('cancelButton');
  progressBar = document.getElementById('progressBar');
  lastDirButton = document.getElementById('lastDirButton');
  progressDetails = document.getElementById('progressDetails');
  progressTotalDetails = document.getElementById('progressTotalDetails');
  totalProgressBar = document.getElementById('totalProgressBar');
  bluetoothSwitch = document.getElementById('bluetoothSwitch');
  connectionModeLabel = document.getElementById('connectionModeLabel');
  connectionModeBox = document.getElementById('connectionModeBox');

  appWindow = window.__TAURI__.window.getCurrentWindow();

  // check for bluetooth support
  let error = await core.invoke('check_support');
  if (error != null) {
    output(t('Bluetooth initialization failed: {0}. Disable the Bluetooth switch in 白い熊 魔法絨毯 on the other device to run a transfer.', error));
    bluetoothSwitch.disabled = true;
    bluetoothSwitch.checked = false;
    usingBluetooth = false;
    canUseBluetooth = false;
  } else {
    output(t('Bluetooth is supported.'));
    bluetoothSwitch.disabled = false;
    // whatever it was last set to, or on for a first run
    bluetoothSwitch.checked = rememberedBluetooth();
    usingBluetooth = bluetoothSwitch.checked;
    canUseBluetooth = true;
  }

  // about button (fork: themeable in-page dialog instead of the native alert)
  aboutButton.onclick = () => {
    window.forkUI.showAbout(aboutText());
  }

  // output handler
  await appWindow.listen('outputMsg', (event) => {
    output(event.payload.message);
  });

  // progress bar handlers
  await appWindow.listen('showProgressBar', (_event) => {
    progressBar.style.display = '';
    progressDetails.style.display = '';
    // the second bar and line only earn their space when there is more than one file
    let multi = totalProgressBar.dataset.multiFile === 'true';
    totalProgressBar.style.display = multi ? '' : 'none';
    progressTotalDetails.style.display = multi ? '' : 'none';
  });
  await appWindow.listen('updateProgressBar', (event) => {
    progressBar.value = event.payload.value;
  });
  await appWindow.listen('updateProgressDetails', (event) => {
    progressDetails.innerText = event.payload.current;
    progressTotalDetails.innerText = event.payload.total;
    // "File 1 of 1" needs no second row; anything else does (the test reads only the numbers,
    // since the Rust side writes the line in the language in force)
    let multi = !isSingleFile(event.payload.total);
    totalProgressBar.dataset.multiFile = multi ? 'true' : 'false';
    totalProgressBar.style.display = multi ? '' : 'none';
    progressTotalDetails.style.display = multi ? '' : 'none';
  });
  await appWindow.listen('updateTotalProgressBar', (event) => {
    totalProgressBar.value = event.payload.value;
  });

  // enable UI when transfer finishes. ignored mid-cancel: the aborted transfer task emits
  // this as it unwinds, and re-showing the Start button before the cancel has actually
  // finished is what used to let a stray click start a second transfer.
  await appWindow.listen('enableUi', (_event) => {
    if (transferState === 'cancelling') {
      return;
    }
    enableUi();
  });

  // the receiving device already has a file we are about to send: ask what to do with it.
  // fork-only (the exchange behind it is version-guarded in core), and the question belongs
  // here, on the device whose user picked the files.
  await appWindow.listen('fileConflict', async (event) => {
    let { name, identical, more_files } = event.payload;
    let answer = await askConflict(name, identical, more_files, null);
    await core.invoke('user_file_conflict', answer);
  });

  // show bluetooth PIN and allow user to choose whether to pair on windows
  await appWindow.listen('showPin', async (event) => {
    console.log(event);
    // fork: asked in the theme's own dialog, pills and all, rather than the platform's box
    let choice = await window.forkUI.confirm(
      t('Confirm Bluetooth PIN'),
      t('Is this code displayed on the other device?') + `\n\n${event.payload.message}`,
      { confirm: t('Yes'), cancel: t('No') },
    );
    console.log('choice:', choice);
    await core.invoke('user_bluetooth_pair', {
      choice: choice,
    });
    console.log('invoked user_bluetooth_pair');
  });

  // have Enter start/cancel transfer
  document.getElementById('mainContainer').addEventListener("keyup", event => {
    if (event.key !== "Enter") {
      return;
    }
    if (startButton.style.display != 'none' && !startButton.disabled) {
      startButton.click();
    }
    if (cancelButton.style.display != 'none') {
      cancelButton.click();
    }
    event.preventDefault();
  });

  // handle drag and drop
  await appWindow.onDragDropEvent(async event => {
    if (event.payload.type != 'drop') {
      return;
    }
    // ignore drops once a transfer is under way: startTransfer() would refuse anyway, but
    // the selection below would still have overwritten the running transfer's file list
    if (transferState !== 'idle') {
      return;
    }
    if (selectedMode === 'send') {
      selectedFiles = await core.invoke('expand_files', { paths: event.payload.paths });
      startTransfer(true);
    } else if (selectedMode === 'receive') {
      if (event.payload.length !== 1) {
        output(t('Error: if receiving, must drop only one destination directory.'));
        return;
      }
      let is_dir = await core.invoke('is_dir', { path: event.payload[0] });
      if (is_dir) {
        selectedFolder = event.payload[0];
        rememberFolder(selectedFolder);
      } else {
        output(t('Error: if receiving, must select directory as destination.'));
      }
      startTransfer(true);
    } else {
      output(t('Error: must select whether sending or receiving before dropping files or directory.'));
    }
    checkStatus();
  });

  checkStatus();
  await resolveHomeDir();
  refreshLastDirButton();
  // the default connection mode is set in markup and fires no change event, so the Bluetooth
  // switch has to be brought in line with it once on a fresh load
  applyBluetoothAvailability();

  // rehydrate UI if user refreshed
  let uiState = JSON.parse(sessionStorage.getItem('pageState'));
  if (uiState) {
    usingBluetooth = uiState.usingBluetooth;
    bluetoothSwitch.checked = usingBluetooth;
    sendingFolder = !!uiState.sendingFolder;
    selectedMode = uiState.selectedMode;
    if (selectedMode === 'send') {
      document.getElementById('sendButton').checked = true;
    } else if (selectedMode === 'receive') {
      document.getElementById('receiveButton').checked = true;
    }
    selectedPeer = uiState.selectedPeer;
    ['android', 'ios', 'linux', 'mac', 'windows'].forEach((os) => {
      let button = os + 'Button';
      if (selectedPeer === os) {
        document.getElementById(button).checked = true;
      }
    });
    // restore connection mode
    connectionMode = uiState.connectionMode || 'shared_network';
    if (connectionMode === 'shared_network') {
      document.getElementById('sharedNetworkButton').checked = true;
    } else {
      document.getElementById('hotspotButton').checked = true;
    }
    applyBluetoothAvailability();
    selectedFiles = uiState.selectedFiles;
    selectedFolder = uiState.selectedFolder;
    outputBox.innerText = uiState.output;
    progressBar.style.display = uiState.progressBarVisible ? '' : 'none';
    progressBar.value = uiState.progressBarValue;
    progressDetails.innerText = uiState.progressDetailsText || '';
    progressDetails.style.display = uiState.progressBarVisible ? '' : 'none';
    progressTotalDetails.innerText = uiState.progressTotalText || '';
    totalProgressBar.value = uiState.totalProgressValue || 0;
    let hadTotal = uiState.progressBarVisible && !!uiState.progressTotalText;
    progressTotalDetails.style.display = hadTotal ? '' : 'none';
    totalProgressBar.style.display = hadTotal ? '' : 'none';
    modeChange(selectedMode);
    if (uiState.transferRunning) {
      disableUi();
    }
    checkStatus();
  }
  refreshLastDirButton();
});

// The directory picked last time, remembered across restarts so receiving is one tap.
const LAST_FOLDER_KEY = 'shiroikuma_last_receive_folder';

// Home directory, resolved once, so a path inside it can be shown as "~/tmp" rather than spelled
// out in full. Left empty if the path API is unavailable, in which case paths show verbatim.
let homeDir = '';
async function resolveHomeDir() {
  try {
    homeDir = (await window.__TAURI__.path.homeDir()).replace(/\/+$/, '');
  } catch (e) {
    homeDir = '';
  }
}

function prettyPath(p) {
  if (homeDir && (p === homeDir || p.startsWith(homeDir + '/'))) {
    return '~' + p.slice(homeDir.length);
  }
  return p;
}

function refreshLastDirButton() {
  if (!lastDirButton) {
    return;
  }
  let last = localStorage.getItem(LAST_FOLDER_KEY);
  let show = selectedMode === 'receive' && !!last && startButton.style.display !== 'none';
  lastDirButton.style.display = show ? '' : 'none';
  if (last) {
    lastDirButton.innerText = t('Receive in “{0}”', prettyPath(last));
    lastDirButton.title = last;
  }
}

// Same as picking that directory again: skip the file dialog and start listening.
window.useLastDirectory = () => {
  let last = localStorage.getItem(LAST_FOLDER_KEY);
  if (!last) {
    return;
  }
  selectedFolder = last;
  startTransfer(true);
};

function rememberFolder(folder) {
  if (folder) {
    localStorage.setItem(LAST_FOLDER_KEY, folder);
    refreshLastDirButton();
  }
}

function output(msg) {
  // after "Clear" the box is empty, and its first line needs no blank line above it
  outputBox.innerText = outputBox.innerText ? outputBox.innerText + '\n' + msg : msg;
  outputBox.scrollTop = outputBox.scrollHeight;
}

// Fork: the "Clear" pill on the log box's corner (白い熊, 2026-12-16).
function clearOutput() {
  outputBox.innerText = '';
  outputBox.scrollTop = 0;
}

// in-page replacement for window.prompt(), whose title shows the webview origin.
// resolves to the entered string, or null if cancelled.
let showPrompt = (message, prefill) => {
  return new Promise((resolve) => {
    let overlay = document.getElementById('promptOverlay');
    let input = document.getElementById('promptInput');
    let okButton = document.getElementById('promptOk');
    let cancelButton = document.getElementById('promptCancel');
    document.getElementById('promptMessage').innerText = message;
    input.value = prefill || '';
    let finish = (value) => {
      overlay.style.display = 'none';
      okButton.onclick = null;
      cancelButton.onclick = null;
      input.onkeydown = null;
      resolve(value);
    };
    okButton.onclick = () => finish(input.value);
    cancelButton.onclick = () => finish(null);
    input.onkeydown = (event) => {
      event.stopPropagation();
      if (event.key === 'Enter') {
        finish(input.value);
      } else if (event.key === 'Escape') {
        finish(null);
      }
    };
    overlay.style.display = 'flex';
    input.focus();
  });
}

// a single choice out of `options`. resolves with the selected index, or null on cancel.
// fork: the theme's own list -- a full-width pill per option, each with its icon -- instead of
// a dropdown inside the prompt card, whose opened list the platform drew in its own colours.
let showSelect = (message, options) => {
  return window.forkUI.choose(
    message,
    options.map((label) => ({ label: label, icon: 'network', tint: 'connect' })),
  );
}

// "example.jpg (copy).jpg" reads worse than "example (copy).jpg": keep the extension last.
function suggestRename(name) {
  let dot = name.lastIndexOf('.');
  let slash = name.lastIndexOf('/');
  if (dot > slash + 1) {
    return name.slice(0, dot) + ' (copy)' + name.slice(dot);
  }
  return name + ' (copy)';
}

// One file-conflict question, start to finish, and never two at once. Parallel paired
// transfers (lanes.js) can each hit a file the far device already has, and two dialogs
// stacked on one another would be answered blind -- so every question, whichever transfer
// asks it, waits here for the one before it. `peer` names the device when the asker is a
// lane; the single hotspot/password transfer has only one "other device" and passes null.
//
// Resolves to {choice, newName, applyToAll}, the shape both answer commands take.
let conflictQueue = Promise.resolve();
let askConflict = (name, identical, moreFiles, peer) => {
  let turn = conflictQueue.then(async () => {
    let { choice, applyToAll } = await showConflict(name, identical, moreFiles, peer);
    // Renaming one file asks what to call it. Renaming every remaining one cannot -- a name is
    // used once -- so it means "keep both" and core names each file itself (utils::suggest_rename).
    if (choice === 'rename' && !applyToAll) {
      let suggestion = suggestRename(name);
      let newName = await showPrompt(t('Send “{0}” as:', name), suggestion);
      if (newName === null || !newName.trim()) {
        return { choice: 'skip', newName: null, applyToAll: false };
      }
      return { choice: 'rename', newName: newName.trim(), applyToAll: false };
    }
    return { choice: choice, newName: null, applyToAll: applyToAll };
  });
  // The queue must survive a question that threw, or one failure would silence every later one.
  conflictQueue = turn.catch(() => {});
  return turn;
};
window.forkConflict = { ask: askConflict };

// Skip / Overwrite / Rename, wearing the fork's dialog dress. Resolves to {choice, applyToAll};
// dismissing it counts as skipping this one file, which is the only harmless default.
//
// The "apply to all" tick is offered only while files remain (moreFiles): on the last one it would
// be a control that does nothing.
let showConflict = (name, identical, moreFiles, peer) => {
  return new Promise((resolve) => {
    let overlay = document.createElement('div');
    overlay.className = 'fork-overlay';
    let box = document.createElement('div');
    box.className = 'fork-info-box';
    let title = document.createElement('div');
    title.className = 'fork-info-title';
    title.innerText = peer
      ? t('{0} already has this file', peer)
      : t('The other device already has this file');
    let body = document.createElement('div');
    body.className = 'fork-info-body';
    body.innerText = identical
      ? t('“{0}” is already there, and it is identical to the one being sent.', name)
      : t('“{0}” is already there, with different contents.', name);
    box.appendChild(title);
    box.appendChild(body);

    let applyAll = null;
    if (moreFiles) {
      // One thing that is on or off, so the theme's switch -- not a tick box.
      let row = document.createElement('label');
      row.className = 'fork-list-toggle';
      applyAll = window.forkUI.switchInput(false, true);
      let text = document.createElement('span');
      text.className = 'fork-list-text';
      text.innerText = t('Apply to every remaining file');
      row.appendChild(window.forkUI.icon('file', 'view'));
      row.appendChild(text);
      row.appendChild(applyAll);
      // Said only when it is ticked, because it only matters then: a repeated rename has no box to
      // type in, so it becomes "keep both" with an automatic name.
      let hint = document.createElement('div');
      hint.className = 'fork-info-hint';
      hint.innerText = t('Rename will add “ (copy)” to each name.');
      hint.style.display = 'none';
      applyAll.addEventListener('change', () => {
        hint.style.display = applyAll.checked ? '' : 'none';
      });
      box.appendChild(row);
      box.appendChild(hint);
    }

    let actions = document.createElement('div');
    actions.className = 'fork-info-actions';
    let finish = (choice) => {
      overlay.remove();
      resolve({ choice: choice, applyToAll: !!(applyAll && applyAll.checked) });
    };
    // Three ways on and none of them the obvious one, so no pill is the main one. Overwrite
    // replaces a file on the other device, which makes it the destructive one: red.
    for (let [label, choice] of [[N_('Skip'), 'skip'], [N_('Rename'), 'rename'], [N_('Overwrite'), 'overwrite']]) {
      let button = window.forkUI.pill(t(label), { danger: choice === 'overwrite' });
      button.onclick = () => finish(choice);
      actions.appendChild(button);
    }
    box.appendChild(actions);
    overlay.appendChild(box);
    // Clicking away is "skip this one", never "skip all": a stray click must not decide the
    // rest of the transfer.
    let dismiss = () => {
      overlay.remove();
      resolve({ choice: 'skip', applyToAll: false });
    };
    overlay.addEventListener('click', (e) => {
      if (e.target === overlay) {
        dismiss();
      }
    });
    // Escape (handled in customize.js) is the same answer; without this the dialog went away
    // and the transfer waited for ever on a question nobody could see.
    overlay._dismiss = dismiss;
    document.body.appendChild(overlay);
  });
}

function makeQRCode(str, caption) {
  let elem = document.getElementById('qrcode');
  elem.innerHTML = '';
  // fork: a quiet zone (4+ modules) in the code's light colour, so the code doesn't bleed into
  // the page background; light and dark are both roles (the UI page, "QR codes").
  // Bootstrap makes everything border-box, so 150 total = 118 QR + 2*16 quiet zone
  elem.style.background = 'var(--role-qr-light)';
  elem.style.padding = '16px';
  elem.style.width = '150px';
  // with a caption the block grows downward instead of squeezing the code
  elem.style.height = caption ? 'auto' : '150px';
  new QRCode(elem, {
    text: str,
    width: 118,
    height: 118,
    colorLight: window.forkUI.colour('role.qr.light'),
    colorDark: window.forkUI.colour('role.qr.dark'),
  });
  if (caption) {
    // The password printed under its own QR code, so a sender can scan it or read it off without
    // a dialog to dismiss first. In the code's dark colour on its light one, clear of the modules.
    const cap = document.createElement('div');
    cap.textContent = caption;
    cap.className = 'fork-qr-caption';
    cap.style.cssText = 'margin-top:6px; font-size:15px; line-height:1.2;';
    elem.appendChild(cap);
  }
}

// Only one transfer can be in flight at a time, and picking files/entering the password
// happens between the click and the transfer actually starting. This gate covers that whole
// window, so a second click (or Enter, or a drop onto the window) while a file dialog is open
// or a transfer is running does nothing.
async function startTransfer(filesSelected) {
  if (transferState !== 'idle') {
    return;
  }
  transferState = 'starting';
  try {
    await beginTransfer(filesSelected);
  } finally {
    // if we bailed out early (no interface, user dismissed a dialog) we never reached
    // disableUi(), so hand the UI back
    if (transferState === 'starting') {
      transferState = 'idle';
    }
  }
}

async function beginTransfer(filesSelected) {

  // fork: a hotspot or password transfer needs the network to itself, so it waits for the
  // paired transfers (lanes.js). Said here, before any picker or password dialog, rather
  // than after the user has answered them all -- the backend refuses the same start anyway.
  if (window.forkLanes?.active()) {
    output(t('A transfer with a paired device is running or waiting. Hotspot and password transfers need the network to themselves — start this one when those have finished.'));
    return;
  }

  // the password is collected after files are chosen (below), so file selection isn't
  // gated on the other device having started and displayed its password yet.
  let password = null;

  // make sure we have a usable interface and prompt for which if more than one.
  // hotspot mode needs a wifi interface; shared network mode works over wired
  // (ethernet) interfaces too, so it uses the broader list. each interface is
  // {name, guid, ip}; label it with its IP (or lack of one) so the user can tell
  // connected interfaces apart, and pass [name, guid] to the backend (a WiFiInterface).
  let wifiInterface;
  let chosen;
  let interfaces = connectionMode === 'shared_network'
    ? await core.invoke('get_network_interfaces')
    : await core.invoke('get_wifi_interfaces');
  let interfaceLabel = (iface) => iface.ip ? `${iface.name} (${iface.ip})` : t('{0} (no network)', iface.name);
  // console.log('interfaces:', interfaces);
  switch (interfaces.length) {
    case 0:
      if (connectionMode === 'shared_network') {
        output(t('No connected network interfaces found. Connect to a network (WiFi or Ethernet) and try again.'));
      } else {
        output(t('No WiFi interfaces found. Hotspot mode only works over WiFi.'));
      }
      return;
    case 1:
      chosen = interfaces[0];
      output(t('Using interface: {0}', interfaceLabel(chosen)));
      break;
    default: {
      let labels = interfaces.map(interfaceLabel);
      let choice = await showSelect(t('Select which network interface to use:'), labels);
      if (choice === null) {
        output(t('Transfer cancelled.'));
        return;
      }
      chosen = interfaces[choice];
      output(t('Using interface: {0}', interfaceLabel(chosen)));
    }
  }
  wifiInterface = [chosen.name, chosen.guid];

  // if using shared network mode, check that we have a network connection
  if (connectionMode === 'shared_network') {
    let hasNetwork = await core.invoke('has_network_connection', { interface: wifiInterface });
    if (!hasNetwork) {
      output(t('No active network connection found. Shared Network mode requires both devices to be on the same local network. Please connect to a network or use Hotspot mode.'));
      return;
    }
    output(t('Network connection detected. Using Shared Network mode.'));
  }

  // get files or folder
  if (!filesSelected) {
    if (selectedMode == 'send') {
      if (sendingFolder) {
        let folder = await dialog.open({
          multiple: false,
          directory: true,
        });
        if (!folder) {
          output(t('User cancelled.'));
          return;
        }
        selectedFiles = await core.invoke('expand_files', { paths: [folder] });
        if (!selectedFiles.length) {
          output(t('Error: the selected directory is empty.'));
          return;
        }
      } else {
        await selectFiles();
        if (!selectedFiles) {
          output(t('User cancelled.'));
          return;
        }
        if (!selectedFiles.length) {
          output(t('Error: no readable files were selected.'));
          return;
        }
      }
    } else if (selectedMode == 'receive') {
      await selectFolder();
      if (!selectedFolder) {
        output(t('User cancelled.'));
        return;
      }
    } else {
      output(t('Must select whether this device is sending or receiving.'));
      return;
    }
  }

  // Say out loud which device is now being waited on. Past this point nothing visible happens
  // here until the OTHER device is armed too, and with no line to that effect the wait reads as
  // a hang -- so name the action to take over there, and say plainly that we are waiting for it.
  // Mirrored in the Android app's beginTransferWithSelection().
  if (selectedMode == 'send' && selectedFiles && selectedFiles.length) {
    output('\n' + t('Files selected. Now on the OTHER device: choose Receive and pick the destination directory.'));
    output(t('This device will wait until the other device is ready.'));
  } else if (selectedMode == 'receive' && selectedFolder) {
    output('\n' + t('Destination directory selected. Now on the OTHER device: choose Send and pick the files to send.'));
    output(t('This device will wait until the other device is ready.'));
  }

  // shared network sender: files are chosen, now get the password from the receiving device.
  // with Bluetooth on there is nothing to ask for -- the receiver writes the password over BLE.
  if (connectionMode === 'shared_network' && selectedMode === 'send' && !usingBluetooth) {
    let promptMessage = t('Enter the password displayed on the receiving device:');
    while (true) {
      password = await showPrompt(promptMessage);
      if (password === null) {
        output(t('Transfer cancelled.'));
        return;
      }
      password = password.trim();
      if (password.length >= 10) {
        break;
      }
      promptMessage = t('Password must be at least 10 characters. Enter the password displayed on the receiving device:');
    }
  }

  // hotspot joiner: files are chosen, now get the password shown on the hosting device.
  // matches the shared-network prompt above so file selection is never gated on the
  // password (previously read from a box before the file dialog opened).
  if (await needPassword() && connectionMode !== 'shared_network') {
    let promptMessage = t('Enter the password displayed on the other device:');
    while (true) {
      password = await showPrompt(promptMessage);
      if (password === null) {
        output(t('Transfer cancelled.'));
        return;
      }
      password = password.trim();
      if (password.length >= 8) {
        break;
      }
      promptMessage = t('Password must be at least 8 characters. Enter the password displayed on the other device:');
    }
  }

  // if we're generating the password (hosting in hotspot mode, or receiving in shared network mode),
  // and not using bluetooth (which exchanges the password automatically), generate and display it.
  if (!await needPassword() && !usingBluetooth) {
    password = await core.invoke('generate_password');
    if (connectionMode === 'shared_network') {
      // peer OS is unknown in shared network mode: show the password as text for desktop/Apple
      // senders and a QR code for Android senders.
      // the password rides under its own QR code, so there is nothing to dismiss before the
      // sender can scan or read it
      makeQRCode(password, password);
      output(t('Password: {0}', password));
      output(t('Start the transfer on the sending device and scan the QR code, or enter the password shown beneath it.'));
    } else if (selectedPeer === 'ios' || selectedPeer === 'android') {
      output('\n' + t('Start the transfer on the other device and scan the QR code when prompted.'));
      makeQRCode(password);
    } else {
      output(t('Password: {0}', password));
      // not awaited: the transfer below must start without waiting for the dialog to be dismissed
      // fork: the theme's own dialog rather than the platform's message box
      window.forkUI.alert('白い熊 魔法絨毯', t('Start the transfer on the other device and enter this password when prompted:') + `\n\n${password}`);
    }
  }

  // disable UI
  disableUi();

  // kick off transfer. the backend returns a message instead of null if it refused to start
  // (a transfer is still running or still cancelling), in which case the UI stays disabled:
  // the transfer that's already going will re-enable it when it ends.
  let refused = await core.invoke('start_async', {
    mode: selectedMode,
    peer: selectedPeer,
    password: password,
    interface: wifiInterface,
    fileList: selectedFiles,
    receiveDir: selectedFolder,
    usingBluetooth: usingBluetooth,
    connectionMode: connectionMode,
    window: appWindow,
  });
  if (refused) {
    output(refused);
    // fork: refused for the sake of paired transfers still running (lanes.js). Nothing of
    // ours is under way in that case, so no ending transfer will ever hand the controls
    // back -- do it here.
    if (window.forkLanes?.active()) {
      enableUi();
    }
  }
}

async function cancelTransfer() {
  if (transferState === 'cancelling') {
    return;
  }
  transferState = 'cancelling';
  // the transfer can take a while to come out of a blocking wifi or bluetooth call, so say so
  // and stop taking clicks rather than letting them pile up
  cancelButton.disabled = true;
  cancelButton.innerText = t('Cancelling...');
  try {
    output(await core.invoke('cancel_transfer'));
  } catch (e) {
    output(t('Error cancelling transfer: {0}', e));
  } finally {
    cancelButton.disabled = false;
    cancelButton.innerText = t('Cancel Transfer');
    enableUi();
  }
}

// selectedFiles holds {path, name} pairs, where name is the relative path the receiving
// device stores the file under. expand_files resolves that against each selection's own
// parent folder, so a chosen folder is recreated on the other end while chosen files land
// flat. Plain file picks go through it too, so there is only one code path.
let selectFiles = async () => {
  let picked = await dialog.open({
    multiple: true,
    directory: false,
  });
  if (!picked) {
    selectedFiles = null;
    checkStatus();
    return;
  }
  selectedFiles = await core.invoke('expand_files', { paths: picked });
  checkStatus();
}

let selectFolder = async () => {
  selectedFolder = await dialog.open({
    multiple: false,
    directory: true,
  });
  rememberFolder(selectedFolder);
  checkStatus();
}

let bluetoothChange = () => {
  usingBluetooth = bluetoothSwitch.checked;
  // remembered across restarts, so the app never has to be told twice
  localStorage.setItem(BLUETOOTH_KEY, usingBluetooth ? '1' : '0');
  checkStatus();
}

// The switch state, remembered across restarts. Absent means "never touched": Bluetooth on when
// the machine supports it, which is upstream's default.
const BLUETOOTH_KEY = 'shiroikuma_use_bluetooth';
let rememberedBluetooth = () => localStorage.getItem(BLUETOOTH_KEY) !== '0';

// The line under the switch. With Bluetooth off it says who will display the QR code and password
// and who will scan or type it -- before the transfer starts, rather than when the QR code is
// already on screen (白い熊 2026-08-07). Hotspot mode stays deliberately vague about which device
// is which: there it follows from the peer's OS, not from send/receive.
let updateBluetoothHint = () => {
  let hint = document.getElementById('bluetoothHint');
  if (!hint) {
    return;
  }
  if (usingBluetooth) {
    hint.innerText = t('Bluetooth will carry the password: nothing to scan or type.');
  } else if (connectionMode !== 'shared_network') {
    hint.innerText = t('No Bluetooth: one device shows a QR code and password when the transfer starts, and the other scans or types it.');
  } else if (selectedMode === 'send') {
    hint.innerText = t('No Bluetooth: when the transfer starts, scan the QR code shown on the receiving device or type the password under it.');
  } else if (selectedMode === 'receive') {
    hint.innerText = t('No Bluetooth: when the transfer starts, a QR code and password appear here for the sending device to scan or type.');
  } else {
    hint.innerText = t('No Bluetooth: the receiving device shows a QR code and password when the transfer starts, and the sending device scans or types it.');
  }
}

let modeChange = async (button) => {
  // fork: the two labels are customizable
  startButton.innerText = window.forkUI
    ? window.forkUI.startLabel(button)
    : (button === 'receive' ? t('Select directory') : t('Select Files'));
  document.getElementById('sendDirButton').style.display = button === 'send' ? '' : 'none';
  selectedMode = button;
  // after selectedMode is set, not before: refreshing first tested the mode we were leaving, which
  // is why the button turned up in Send mode
  refreshLastDirButton();
  checkStatus();
}

let peerChange = (button) => {
  selectedPeer = button;
  checkStatus();
}

let connectionModeChange = (mode) => {
  connectionMode = mode;
  applyBluetoothAvailability();
  checkStatus();
}

// Bluetooth is usable in both connection modes (fork, 白い熊 2026-08-07). In hotspot mode it
// negotiates the hotspot's SSID and password; in shared network mode there is no hotspot, so it
// carries the transfer password alone -- the switch is the toggle between "use Bluetooth" and
// "scan the QR code or type the password". Which side generates that password does not change:
// the receiver does, and hands it over the BLE link instead of showing it on screen.
//
// The switch is the user's alone: nothing in the app turns it on or off behind their back, least
// of all a change of connection mode, and the choice outlives a restart. (白い熊 2026-08-07: a
// per-mode default that switched Bluetooth off on selecting Shared Network read, correctly, as
// "the app won't let Bluetooth on with shared WiFi".) Unavailable Bluetooth is the one exception,
// and it disables the switch rather than pretending it is off.
let applyBluetoothAvailability = () => {
  bluetoothSwitch.disabled = !canUseBluetooth;
  if (!canUseBluetooth) {
    bluetoothSwitch.checked = false;
  }
  usingBluetooth = bluetoothSwitch.checked;
  updateBluetoothHint();
}

let checkStatus = () => {
  // every path that can change the mode, the connection mode or the switch comes through here
  updateBluetoothHint();
  // the directory button is the start button's twin: same conditions, same moment
  let sendDirButton = document.getElementById('sendDirButton');
  if (connectionMode === 'shared_network' || usingBluetooth) {
    // Shared network: peer OS not needed (discovery handles it)
    // Bluetooth: peer OS not needed (exchanged over BLE)
    peerLabel.style.display = 'none';
    peerBox.style.display = 'none';
    startButton.disabled = !selectedMode;
  } else {
    peerLabel.style.display = '';
    peerBox.style.display = '';
    startButton.disabled = !(selectedMode && selectedPeer);
  }
  if (sendDirButton) {
    sendDirButton.disabled = startButton.disabled;
  }
}

let needPassword = async () => {
  // Shared network: receiver generates password, sender enters it (consistent with hotspot
  // same-platform convention) -- unless Bluetooth is on, which carries it across for us, so
  // neither side has anything to type or display.
  if (connectionMode === 'shared_network') {
    return !usingBluetooth && selectedMode === 'send';
  }
  if (usingBluetooth) {
    return false;
  }
  // if linux, joining windows, hosting mac/ios/android or linux if receiving.
  // if windows, always hosting unless windows and sending.
  let showPassword;
  console.log('os:', os.type());
  switch (await os.type()) {
    case 'linux':
      showPassword = selectedPeer === 'windows' || (selectedPeer === 'linux' && selectedMode === 'send');
      break;
    case 'windows':
      showPassword = selectedPeer === 'windows' && selectedMode === 'send';
      break;
    default:
      window.forkUI.alert('白い熊 魔法絨毯', t('Error in needPassword().'));
  }
  return showPassword;
}

// Hides both bars and the lines above them, and zeroes them for the next transfer.
let clearProgress = () => {
  progressDetails.innerText = '';
  progressTotalDetails.innerText = '';
  progressDetails.style.display = 'none';
  progressTotalDetails.style.display = 'none';
  progressBar.style.display = 'none';
  totalProgressBar.style.display = 'none';
  progressBar.value = 0;
  totalProgressBar.value = 0;
};

let enableUi = async () => {
  transferState = 'idle';
  // give the collapsed controls their space back (see .fork-transferring in customize.css)
  document.getElementById('mainContainer').classList.remove('fork-transferring');
  // Clear the readout here rather than in the enableUi *event* handler, which is where it used
  // to live -- behind that handler's `transferState === 'cancelling'` early return. The guard is
  // right (it stops a stray click starting a second transfer while the cancel unwinds), but it
  // also skipped the clearing, so a cancelled transfer kept its progress bar and its
  // "505.00MB / 4.05GB · 13.61MB/s · 4m 20s left" on screen for ever, still counting down a
  // transfer that had already stopped (白い熊, 2026-08-11). Every path that ends a transfer ends
  // here -- the event handler when it completes, cancelTransfer()'s finally when it is cancelled
  // -- so this is the one place that catches both.
  clearProgress();
  // show start button, and the directory button with it if we are sending
  startButton.style.display = '';
  document.getElementById('sendDirButton').style.display = selectedMode === 'send' ? '' : 'none';
  // hide cancel button
  cancelButton.style.display = 'none';
  // enable bluetooth switch (stays disabled in shared network mode)
  applyBluetoothAvailability();
  // enable send folder box
  // enable radio buttons, file/folder selection buttons
  let radioButtons = ['sendButton', 'receiveButton', 'androidButton', 'iosButton', 'linuxButton', 'macButton', 'windowsButton', 'hotspotButton', 'sharedNetworkButton'];
  for (let i in radioButtons) {
    document.getElementById(radioButtons[i]).disabled = false;
  }
  // replace logo (fork: data-logo marks it tintable — QR codes are never tinted)
  let qrElem = document.getElementById('qrcode');
  qrElem.style.background = '';
  qrElem.style.padding = '0';
  qrElem.style.border = 'none';
  // last, once the start button is back: the check looks at whether that button is showing, so
  // refreshing earlier left the receive-in button hidden until a mode was tapped again
  refreshLastDirButton();
  qrElem.style.width = '150px';
  qrElem.style.height = '150px';
  qrElem.innerHTML = '<img src="assets/icon1024.png" data-logo style="width: 150px; height: 150px;">'
  window.forkUI?.applyLogoTint();
}

let disableUi = async () => {
  transferState = 'running';
  // fork: collapse the rows a running transfer cannot use, so the progress readout and the log
  // have room instead of being pushed off the bottom of the window (see customize.css)
  document.getElementById('mainContainer').classList.add('fork-transferring');
  if (lastDirButton) {
    lastDirButton.style.display = 'none';
  }
  // hide both send buttons
  startButton.style.display = 'none';
  document.getElementById('sendDirButton').style.display = 'none';
  // show cancel button
  cancelButton.style.display = '';
  // disable bluetooth switch
  document.getElementById('bluetoothSwitch').disabled = true;
  // disable send folder box
  // disable radio buttons, file/folder selection buttons
  let radioButtons = ['sendButton', 'receiveButton', 'androidButton', 'iosButton', 'linuxButton', 'macButton', 'windowsButton', 'hotspotButton', 'sharedNetworkButton'];
  for (let i in radioButtons) {
    document.getElementById(radioButtons[i]).disabled = true;
  }
}

// The two send buttons. Each says what it will send and starts the transfer in one press.
window.startFiles = () => {
  sendingFolder = false;
  startTransfer(false);
};
window.startDirectory = () => {
  sendingFolder = true;
  startTransfer(false);
};

window.startTransfer = startTransfer;
window.cancelTransfer = cancelTransfer;
window.clearOutput = clearOutput;
window.selectFiles = selectFiles;
window.selectFolder = selectFolder;
window.bluetoothChange = bluetoothChange;
window.modeChange = modeChange;
window.peerChange = peerChange;
window.connectionModeChange = connectionModeChange;

// The About text, a paragraph at a time; the two blocks of names, addresses and the upstream
// copyright stay as they are written.
const ABOUT_PARAGRAPHS = [
  '白い熊 魔法絨毯\nhttps://github.com/ShiroiKuma0/shiroikuma-mahojutan',
  N_('A personal fork of Flying Carpet, whose original author and copyright follow.'),
  'https://flyingcarpet.spiegl.dev\nVersion: 10.0.6\ntheron@spiegl.dev\nCopyright (c) 2026, Theron Spiegl\nAll rights reserved.',
  N_('白い熊 魔法絨毯 transfers files between two Android, iOS, Linux, macOS, and Windows devices over ad hoc WiFi. In Hotspot mode, no access point or shared network is required, just two WiFi cards in close range. Hotspot mode does not work from one Apple device (macOS or iOS) to another, because Apple no longer allows hotspots to be started programmatically: use Shared Network mode for those transfers.'),
  N_('In Shared Network mode, both devices must be connected to the same network. No hotspot is created: the devices find each other on the network automatically. The receiving device generates the password either way, and the "Use Bluetooth" switch decides how the sending device gets it: with the switch off the receiver displays the password and its QR code, to be typed or scanned on the sender; with the switch on it is handed over Bluetooth and there is nothing to type or scan.'),
  N_('INSTRUCTIONS'),
  N_('Turn Bluetooth on or off on both devices. If one side fails to initialize Bluetooth or has it turned off, the other side must disable the "Use Bluetooth" switch in 白い熊 魔法絨毯.'),
  N_('Select Sending on one device and Receiving on the other. If not using Bluetooth, select the operating system of the other device. Click the "Start Transfer" button on each device. On the sending device, select the files or directory to send. On the receiving device, select the directory in which to receive files. (To send a directory, check "Send Directory" before clicking "Start Transfer", or drag the directory onto the window. A directory you send is recreated inside the destination directory on the receiving device, with its contents inside.)'),
  N_('If using Bluetooth, confirm the 6-digit PIN on each side. The WiFi connection will be configured automatically. If not using Bluetooth, you will need to scan a QR code or type in a password.'),
  N_('If prompted to join a WiFi network or modify WiFi settings, say Allow. On Windows you may have to grant permission to add a firewall rule. On macOS you may have to grant location permissions, which Apple requires to scan for WiFi networks. 白い熊 魔法絨毯 does not read or collect your location, nor any other data.'),
  N_('TROUBLESHOOTING'),
  N_('Disable any VPN on both devices.'),
  N_('If using Bluetooth fails, try manually unpairing the devices from one another and starting a new transfer.'),
  N_('If sending from macOS to Linux, you must first initiate pairing from the macOS System Settings > Bluetooth menu. Otherwise, disable Bluetooth on both sides and enter the password manually when prompted.'),
  N_('白い熊 魔法絨毯 may make multiple attempts to join the other device\'s hotspot.'),
  N_('Licensed under the GPL3: https://www.gnu.org/licenses/gpl-3.0.html#license-text'),
];

function aboutText() {
  return ABOUT_PARAGRAPHS.map((paragraph) => t(paragraph)).join('\n\n');
}
window.forkAboutText = aboutText;

// A new language: the lines this page sets itself. The log keeps what it already said.
onLanguageChange(() => {
  updateBluetoothHint();
  refreshLastDirButton();
  if (cancelButton && transferState !== 'cancelling') cancelButton.innerText = t('Cancel Transfer');
});
