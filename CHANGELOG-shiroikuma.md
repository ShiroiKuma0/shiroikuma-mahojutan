# Changelog of 白い熊 魔法絨毯

Every change this fork makes on top of stock
[Flying Carpet](https://github.com/spieglt/FlyingCarpet), newest first. Upstream keeps no changelog
file; its notes are its GitHub releases.

Versions are `<upstream release>+<NNN>`, identical on the APK and the `.deb` — every build yields
both. `NNN` is the build counter: it rises by one with every build and restarts at `+000` on a new
upstream release. The Android version code is a separate plain number that only ever rises. Both
are kept in `Android/FlyingCarpet/gradle.properties` and raised by `build-fork.sh`.

From `10.0.6+096` on, a release's section reads `### 白い熊 <label>` with our changes, then
`### Upstream Flying Carpet <versions>` with upstream's notes for what the release newly contains;
the sections below keep the form they were written in.

## 10.0.6+111 — 2027-01-01

Built on upstream release 10.0.6, like `+108`. One build, an APK and a `.deb`; the `.deb` differs
from `+108` only in its version. All changes are in the Android app.

### 白い熊 魔法絨毯

- **One file dialog of the app's own**, the one all sister apps share, in place of Android's picker
  and of the app's own lists: for the files and the directory to send, the directory received files
  are saved in, the receive directory of a paired device, a font file, the backup directory, and the
  backup to import. Android's picker is still used where the access to all files is missing, and
  always on Android 10.
- **Five looks of the list** (columns, one column, compact, tiles, large tiles), four orders, hidden
  files, and a menu of the storages and the directories used last. A path can also be typed.
- **Search in the open directory and everything below it**: by name, by tags behind “ -- ”, or by a
  regular expression, with the house filters over the results. The path of a tag list, an Org file,
  is set on the UI page.
- **A receive directory chosen in the new dialog is a real path.** A directory chosen earlier in
  Android's picker keeps working.
- **New on the UI page:** the sections “File dialog” and “Filters” with their colours and measures,
  and “Reset filter order” under Maintenance.
- **The backup directory is no longer typed into a field of its own**; the dialog's “Type a path” does it.
- **The access to all files is asked for at the start.** Opened by hand without it, the app asks
  at once, after Android's own permission requests: “Grant” opens the page with the switch, “Not
  now” goes on with Android's picker until the next start. A share from another app is never
  interrupted. The row on the UI page shows the present state; where a phone has no such page for a
  single app, it opens the list of all apps.
- **The release build stops at any call that the oldest supported Android does not have.** Builds
  `+109` and `+110`, which were not released, crashed on Android 11 to 13 when the file dialog opened.

## 10.0.6+108 — 2026-12-30

Built on upstream release 10.0.6, like `+107`. One build, an APK and a `.deb`; the `.deb` differs
from `+107` only in its version. All changes are in the Android app, when it sends.

### 白い熊 魔法絨毯

- **A file whose size the other app does not report is no longer sent as an empty one.** An app that
  shares a file may leave its size out. Such a file arrived with 0 bytes, and both devices said
  “Transfer complete”. The size is now taken from the opened file itself. This holds for shares,
  quick targets, picked files and directories, and a transfer restarted from the narrow-channel
  dialog.
- **If the size cannot be found at all, the file is not sent, and the app says so.** A file that is
  truly empty is still sent as an empty file.
- **A file that ends before its announced size now fails the transfer.** Before, the other device
  kept the cut-off file under its real name, and both sides reported success. The files after it in
  the same transfer are not sent either.
- **A quick target that had to leave out one of several files says so.** Its dialog stays open with
  the reason, instead of showing the green tick and closing; with the dialog put away, a
  notification says it.
- **A picked file that will not open** is reported in the log also where opening it used to crash
  the app.

## 10.0.6+107 — 2026-12-30

Built on upstream release 10.0.6, like `+105`. One build, an APK and a `.deb`; the `.deb` differs
from `+105` only in its version. Contains the changes of `+106`, which was not released.

### 白い熊 魔法絨毯

- **A quick target no longer brings the whole app to the front.** A one-tap share to a chosen
  paired device now shows a small dialog over the app it came from: this app's icon, the file
  being sent, a progress ring, the amount sent, a speed graph, speed, time left, time elapsed,
  the starting time, and whether the files go over the Wi-Fi or the USB cable. It needs a calling
  app that uses the new entry — 白い熊 書類管理 from `1.7.5+2026-10-15.07-33.g93c33396+053` on.
- **The dialog closes itself once the files are sent**, after showing a green tick for a moment. If
  the transfer fails, it stays open and says why.
- **“Continue in the background”** puts the dialog away and the transfer goes on; a tap on the
  transfer's notification brings it back. A transfer that fails while the dialog is away is
  reported by a notification of its own. **Cancel**, in red, stops the transfer.
- **“That file is already there” is asked over the dialog too**, and the notification says when an
  answer is awaited.
- **The full screen stays the fallback**: for a target set to the hotspot route, a device that is
  no longer paired, files another app must not have sent unasked, a missing local-network
  permission, and while a hotspot or password-mode transfer is running.
- **The entry for other apps**: activity action `shiroikuma.action.SEND_TO_DESTINATION`, with the
  files and `shiroikuma.extra.SHARE_DESTINATION` as on an ordinary share. An app that still sends
  an ordinary share gets the full screen, as before.
- **Five new colours on the UI page**, under “Transfer lanes”: the dialog's ring, values, captions,
  icons and frames.

## 10.0.6+105 — 2026-12-30

Built on upstream release 10.0.6, like `+103`. One build, an APK and a `.deb`; the `.deb` differs
from `+103` only in its version. Contains the changes of `+104`, which was not released.

### 白い熊 魔法絨毯

- **A quick target can name the paired device, and one tap sends.** Another app that keeps one-tap
  share targets — 白い熊 書類管理 from `1.7.5+2026-10-15.07-33.g93c33396+052` on — can open this app's
  new device picker while a target is set up. The picker lists every paired device under the route
  toggle: “This network”, which uses the USB cable when it is plugged in, or “Hotspot”. A share
  through such a target goes to that device at once, without the device sheet. A share that names
  no device shows the sheet as before.
- **The sheet stays the fallback.** If the device is no longer paired, or the shared files are ones
  another app must not have sent unasked (a `file://` address, or this app's own data), the sheet
  opens and the log says why.
- **The cable is waited for.** When the phone is connected to a computer by USB, a quick target
  gives the PC up to 4.5 seconds to report the cable before it falls back to Wi-Fi.
- **The picker for other apps**: activity action `shiroikuma.action.PICK_SHARE_DESTINATION`, result
  extras `shiroikuma.extra.SHARE_DESTINATION` (opaque, to be put on the share as it is) and
  `shiroikuma.extra.SHARE_DESTINATION_LABEL`.
- **Reopening the app from Recents no longer repeats the share it was started with.**
- **A share that arrives while a hotspot or password-mode transfer runs is refused**, with a line in
  the log. It used to replace the list of files that the running transfer was reading.
- **Fixed: after a transfer over the USB cable, a send without the cable could go to the phone
  itself.** The PC's last address was stored as the cable tunnel's own `127.0.0.1`. Such an address
  is no longer stored, and one already stored is dropped.
- **Fixed: the app could be killed when a transfer failed at once.** The foreground service was
  stopped before it had finished starting, which Android punishes by ending the app.

## 10.0.6+103 — 2026-12-16

Built on upstream release 10.0.6, like `+102`. One build, an APK and a `.deb`; the `.deb` differs
from `+102` only in its version.

### 白い熊 魔法絨毯

- **The share sheet shows the device on the USB cable.** On the “This network” route a send to a
  paired device on the PC's USB cable goes through the cable, and the sheet now says so the way
  the main page's top pill does: the plug in place of the Wi-Fi fan, the thick frame and “· USB”
  beside the name — e.g. “sktx · USB”. The “not seen recently on this network” line is left off
  for it, since the network is not used. Plugging the cable in or pulling it while the sheet is
  open redraws it at once. The hotspot route keeps the bolt, as it does not use the cable.

## 10.0.6+102 — 2026-12-16

Built on upstream release 10.0.6, like `+101`. One build, an APK and a `.deb`; the `.deb` differs
from `+101` only in its version.

### 白い熊 魔法絨毯

- **The phone's transcript is now `transcript.txt`**, in
  `Android/data/shiroikuma.mahojutan/files/logs/`. EMUI's Phone Manager deletes every `*.log`
  file under `Android/data` in its nightly clean-up, so `transcript.log` could vanish overnight.
  A `transcript.log` left by an older build is renamed on the first transfer line (or appended,
  if a `transcript.txt` is already there).

## 10.0.6+101 — 2026-12-16

Built on upstream release 10.0.6, like `+100`. One build, an APK and a `.deb`.

### 白い熊 魔法絨毯

- **A Clear pill on the log box, on both apps.** A small pill, “Clear” (「消去」 in Japanese), sits
  on the log box's top-right corner — the corner new lines reach last, since the log fills from
  the bottom. It wears the colours of the Devices and UI pills.
- **Android**: a tap empties the on-screen transcript. A rotation afterwards keeps the box empty
  and does not print the welcome line again. The transcript file on disk is left whole, as the
  record of what happened.
- **Desktop**: a tap empties the box, and the first line after it starts at the top, without a
  blank line above it.

## 10.0.6+100 — 2026-12-16

Built on upstream release 10.0.6, like `+098`. Two builds were made on the way, `+099` and `+100`,
each as an APK and a `.deb`; this release is the second. The cable needs `+099` or later on both
devices; over Wi-Fi it pairs and transfers with `+098`.

### 白い熊 魔法絨毯

- **Transfers over the USB cable.** When a paired phone hangs on the PC's USB cable, the desktop
  app finds it through adb every three seconds (only devices on USB, never one adb reaches over
  Wi-Fi), opens `adb forward` into the phone's paired listener and `adb reverse tcp:3292 tcp:3291`
  back to its own, and sends a new control request, `REQUEST_CABLE` (5), through the forward. The
  handshake that gets through says which paired phone it is; the phone takes the request only from
  loopback and keeps the cable for ten seconds per request. Sends in both directions then go
  through the tunnels — same protocol, same key, same encryption. Measured on the USB 2 cable:
  35 MB/s by `adb push`, against 0.4 MB/s over the crowded 2.4 GHz network that prompted it.
- **A failed cable send on the desktop falls back to Wi-Fi**; files the phone already has whole
  are skipped there as usual.
- **Shown on both apps**: the device's top pill reads “‹name› · USB”, with a plug instead of the
  Wi-Fi fan and the thick 3 dp frame; a line under the pills, in the green of connecting, names the
  device on the cable (“On the USB cable: sktx — transfers go over the cable.”); a running
  transfer's heading ends in “· USB”; and the log says once when the cable comes and once when it
  goes. The desktop's Devices panel shows “● on the USB cable”.
- **Quiet**: the cable requests write nothing to either log; the listener holds a connection's
  lines until its offer shows that it moves files.
- **Cable transfers stay out of the Wi-Fi figures**: no narrow-channel check and no entry in the
  best-speed record.
- Every new text is in Japanese as well.

### Upstream Flying Carpet

Nothing new: still release 10.0.6.

## 10.0.6+098 — 2026-12-08

Built on upstream release 10.0.6, like `+096`. Two builds were made on the way, `+097` and `+098`,
each as an APK and a `.deb`; this release is the second. It pairs and transfers with `+096`.

### 白い熊 魔法絨毯

- **Section icons on both UI pages.** Every section heading now carries an icon at its left, and
  every chip of the index the same icon in the same colour; the chips stay as wide as their icon
  and label. On Android the icon sits in the heading's indent, so the words stay on the indentation
  ladder and the underline stays as wide as the text.
- **Seven section-icon colours, by what the section is**: yellow for the app and its settings,
  green for controls you operate, light blue for words written and read, heavy blue for the frame
  and its boxes, orange for what asks, offers or hands over, red for warnings and resets, and rose,
  kept for a brief flash, used by none yet. In the default order no two neighbouring sections share
  a colour.
- **The seven are settable**, as a “Section icons” / “セクションのアイコン” group in the Icons
  section, with their own reset.
- **App language's globe is light blue** on both pages (it was the device cyan on the desktop and
  had no heading icon on Android).
- **Android: “Devices and sheets” now comes between Dialogs and Menus** in the default order, so
  that the two orange sections are kept apart. An order you dragged is left as it is.
- **New icons**: dialog, sheet, menu, window, lanes and a warning triangle on Android; close,
  frame and key on the desktop.
- Every new text is in Japanese as well.

### Upstream Flying Carpet

Nothing new: still release 10.0.6.

## 10.0.6+096 — 2026-12-08

Built on upstream release 10.0.6, like `+094`. Two builds were made on the way, `+095` and `+096`,
each as an APK and a `.deb`; this release is the second. It pairs and transfers with `+094`.

### 白い熊 魔法絨毯

- **Japanese, in both apps.** Every text of the Android app and of the desktop app — screens,
  dialogs, menus, notifications, the device sheet, the narrow-channel dialog and the speed check,
  the lines in the output box, the UI page and the About text — now exists in Japanese as well as
  English: 834 texts on Android, 520 in the desktop page, and the messages of the desktop's
  transfer engine.
- **A new first section on both UI pages, “App language” / “アプリの言語”.** Its one row,
  “Language: ‹current›”, opens a dialog with 日本語 and English as two pills on top, each with its
  flag, and “System default” in a framed box below. The choice applies at once and to this app
  only; it travels in Export / Import. On Android it survives an update installed over the app.
  On the desktop it also switches the language of the messages the transfer engine writes.
- **Desktop: the paired devices and the Bluetooth switch sit beside the logo**, under the title,
  instead of below the whole header (`+095`). The empty band of about 136 px above them is gone,
  and that height goes to the log box — about eight lines instead of two during a transfer at the
  default window size.
- **The single-file check no longer reads the English wording.** The second progress row is hidden
  for a transfer of one file by looking at the numbers only; before, “File 1 of 12” was taken for
  “File 1 of 1” as well.
- **Versioning.** The Android version code is a plain number that only ever rises (`240096` for
  `+096`) instead of `24 × 10000 + <counter>`; the counter restarts at `+000` on a new upstream
  release. One script, `build-fork.sh`, builds both artefacts with one version.
- **The keystore password is out of the repository.** The build instructions no longer carry it;
  the old value was retired and opens nothing.
- **This file** is renamed from `CHANGELOG.md` to `CHANGELOG-shiroikuma.md`; the repository keeps no
  local Claude Code skills or settings any more.

### Upstream Flying Carpet 10.0.6

Nothing new from upstream: the base is still `v10.0.6`.

## 10.0.6+094 — 2026-11-21

Built on upstream release 10.0.6, like `+091`. Three builds were delivered on the way (`+092`,
`+093` and `+094`), each as an APK and a `.deb`; this release is the third. A `+094` device still
pairs and transfers with a `+091` one; the new dialogs need `+092` or later on the PC.

### The narrow-channel dialog (phone, with a Linux PC)

- **A transfer held back by a narrow Wi-Fi channel says so.** A few seconds into every paired
  transfer with a Linux peer, the phone asks the PC how its Wi-Fi link looks. When the PC's hop of
  the transfer runs on a quarter of the network's width or less, on a network of 80 MHz or more, a
  red dialog names the device, the width and the rate.
- **Two narrow readings in a row are needed** before the dialog is raised, a few seconds apart, so
  one stray frame never raises it. The link is looked at again every twenty seconds for as long as
  the transfer runs.
- **“Reconnect …'s Wi-Fi”** cancels the transfer, has the PC reconnect to its network, waits for it
  to come back — looking for it again if its address changed — and reads the link once more.
- **The result is stated**: reconnected, with the new widths and figures; still narrow; or not back
  within a minute. A failed reconnect can be tried again.
- **“Restart the transfer”** sends the same files again without picking them. For files the PC was
  sending, the PC is asked to send them again; it keeps the last unfinished send to each device for
  ten minutes for this.
- **“Keep going”** silences the automatic dialog for that device for fifteen minutes; **“Cancel
  transfer”** cancels and nothing more.
- **The PC refuses to reconnect** while it has transfers running with other devices, or a hotspot
  or password transfer, and says which.
- **The dialog survives the screen being rebuilt.** Turning or unfolding the phone during a
  reconnect no longer loses it or its result.
- **Only the PC's link is judged and repaired.** Android lets no app reconnect its own Wi-Fi.

### Speed check (phone, with a Linux PC)

- **“Speed check ›” on every running lane**, beside its Cancel, and **“Wi-Fi speed check ›”** as the
  first row of a Linux device's menu, for use with no transfer running.
- **Three figures in MB/s**: the transfer's rate over the last seconds; what the phone's hop and the
  PC's hop allow together, as a range; and the fastest finished transfer with that device in that
  direction, with its date. With no transfer running, both directions are shown.
- **One sentence of verdict**: the Wi-Fi link is the brake; the link could carry more and the brake
  is elsewhere; this is as fast as these two have gone; the transfer runs at what the link gives;
  nothing to compare with yet; or the reading is stale, when the transfer outruns it.
- **The raw rates of both devices** in small print, and what a reconnect costs: every transfer with
  that PC is cut, a restart begins from zero, and how much has already moved.
- **“Best seen” is recorded from finished transfers of 50 MB or more**, from this build on.

### On the wire (fork peers only)

- **Three control requests in the paired offer**: link status, reconnect, send again. They move no
  files, are answered only by the Linux build, and leave no lines in the PC's log.
- **An offer with an unknown request is refused** instead of being taken for a transfer of no files.

### Theme: the black-yellow checklist, in full (both apps)

- **Every colour is a role of its own**, with its default written once and a swatch row on the UI
  page: dialogs, menus, the Devices and Send sheets, transfer lanes, icons, warnings, text fields,
  sliders and the page itself. New sections on the page hold them: Dialogs, Menus, Devices and
  sheets, Transfer lanes, Icons, Warnings, Maintenance.
- **No colour is left in XML or CSS**, apart from the black a window shows before any code runs, the
  launcher icon ground and two icon masks. Stored settings keep working under their old keys.
- **The UI page is a folding accordion with a chip index.** Every section starts folded; a chip per
  section jumps to it, and holding a chip drags the sections into a new order. Order and fold state
  are remembered and travel in the export.
- **Every row of the UI page has an icon**, coloured by what the row does.
- **Maintenance** holds “Reset section order”, “Reset all colours” and “Reset all to defaults”.
- **The device menu is a menu**: full-width pills with icons, a switch row for “Accept without
  asking”, clear lines between groups, and a red “Forget this device”. On the desktop it opens at
  the pointer.
- **Lists and pickers have icons**: the Devices and Send sheets, the directory browser, the backup
  list, the pairing choices.
- **Font and style dropdowns became themed pickers.**
- **No stock dialog is left.** Android's About dialog and the desktop's native confirmations,
  alerts, Bluetooth PIN question and password display all use the fork's own dialog.
- **Cancel buttons are red by default**, on the main page and on every lane; deleting, overwriting
  and resetting actions are red too. All remain settable.
- **Two reds**: the warning keeps `#FF5252`; whatever deletes uses `#FF0000`.
- **Desktop**: Escape answers a waiting dialog; the window is black before the page loads.

### Fixes and behaviour

- **Android**: the dimmed route icon on a device not seen recently is actually dimmed.
- **Android**: `ic_folder` and `onPickFolder` are renamed to say “directory”.

### Not yet checked

- The theme has been checked in the code and by opening the main surfaces, not surface by surface on
  the devices. The dialogs for a PC-sent transfer have not been run on the devices.

## 10.0.6+091 — 2026-11-17

Built on upstream release 10.0.6, like `+089`. Two builds were delivered on the way (`+090` and
`+091`), each as an APK and a `.deb`; this release is the second. Nothing on the wire changed: a
`+091` device pairs and transfers with a `+089` one, which simply takes one transfer at a time.

### Several transfers at once (both apps)

- **A running transfer no longer blocks the next one.** A twenty-minute send to the desktop used to
  hold the whole app until it finished. A paired transfer over a shared network now runs in a lane
  of its own, with its own connection and its own encryption session, so a small file can go to a
  second device while the big one is still moving.
- **Up to four lanes run at the same time.** Sends and receives count alike.
- **A paired send no longer takes the screen.** Tapping a device pill starts the lane and leaves the
  main page free: pick other files and tap another device straight away. The files belong to the
  lane from that moment, so choosing new ones does not disturb a transfer already under way.
- **Each lane has its own block above the main bars.** “→ Name” for a send or “← Name” for a
  receive, the current file's bar and figures, a total bar when there is more than one file, and a
  thin Cancel pill that stops that lane and no other. The list is capped at two fifths of the screen
  height and scrolls beyond that.
- **A second send to a device already in a transfer is queued, not refused.** It waits behind the
  first, in either direction, shows as queued, starts on its own, and can be cancelled while it
  waits. A fifth send is queued the same way until a lane frees up.
- **A fifth incoming transfer is refused as busy.** The sending device shows its usual “busy”
  sentence. A second incoming transfer from a device that already has a lane is accepted.
- **Hotspot and password-mode transfers stay exclusive.** They need the whole radio or the whole
  page, so they refuse to start while a lane is running or queued, and paired transfers are refused
  while one of them runs. Each refusal says why in the log.
- **Log lines from a lane start with “[Name]”**, so two transfers writing at once stay readable.
- **File-conflict questions come one at a time and name the device.** Two lanes that both meet an
  existing file no longer stack two dialogs on top of each other.
- **Android: the notification follows the lanes.** With the main page idle, “Transfer running”
  shows the oldest running lane and how many are running. The foreground service and the Wi-Fi and
  wake locks are held for as long as any lane runs.
- **Desktop: the listener accepts while a transfer runs.** Each incoming connection gets a task of
  its own, so a long transfer from one device never keeps the next one waiting at the door.

### Fixes

- **Cancel works for paired sends on the desktop.** It did nothing for them before; each lane now
  has its own Cancel.
- **Desktop: the `pairedReceiveEnded` event is gone.** It existed to clear the main bars after a
  received transfer (`+089`). Received transfers no longer draw on the main bars at all — their
  lane block is removed when they end — so the event, its listener and the flag behind it were
  dead and are removed (`+091`).

### Known limits

- **Both ends need this release to receive in parallel.** An older build on the receiving side
  still takes one transfer at a time and answers “busy” to a second.
- **Closing the desktop window does not tell running lanes to stop.** They end with the process, and
  the other device sees a dropped connection.

## 10.0.6+089 — 2026-11-14

Built on upstream release 10.0.6, like `+084`. Five builds were delivered on the way (`+085` to
`+089`), each as an APK and a `.deb`; this release is the last of them. Nothing on the wire changed:
a `+089` device pairs and transfers with a `+084` one.

### Transfers keep running in the background (Android)

- **A transfer no longer dies when the app leaves the screen.** A 33-file send from the file manager
  stopped at file 4 the moment the app went behind another one: the phone froze the process, then
  killed it, and the PC was left with “early eof” and frozen bars. A transfer now holds a foreground
  service for exactly as long as it runs — whether it was started from the share sheet, a device
  pill, the Start button, or received while “Stay reachable” is on.
- **A “Transfer running” notification** shows the same progress line and bar as the main screen,
  updated once a second and silent. Tapping it brings the app back over the same transfer. It
  disappears when the transfer ends.
- **No stuck Cancel button after a killed process.** The restored screen used to trust its saved
  state and showed “Cancel transfer” over an empty log with nothing running. It now shows a transfer
  as running only if one is.

### The black-yellow theme, in full (both apps)

- **Every action is an outlined pill, never a filled one.** The main action of a block has a 3 dp
  frame and a bold label: *Files to send*, *Done* on the UI page, *Export*, and the rightmost button
  of every dialog. Every other action has a 1.25 dp frame: *Directory to send*, the last-directory
  button, *Cancel* (no longer in capitals), *Devices +*, the UI button, the device pills, *Reset to
  default*, *Regenerate*. Disabled pills dim to 38 %.
- **Send / Receive, Hotspot / Shared Network and the peer-OS buttons are separate pills.** On Android
  they were joined into one bar. The selected one carries the thick frame and bold label; nothing is
  filled in either state. The route switch in the send sheet works the same way. On the desktop,
  selecting a button no longer nudges the labels beside it.
- **Switches are an outline with a dot.** A 52 × 28 round outline with a solid dot inside: bright
  and on the right when on, a darker opaque yellow (`#8C8C00`) and on the left when off. This
  replaces the filled yellow track with a dark thumb, on the main page and the UI page.
- **“About” is a pill.** It was a bare word that happened to be tappable.
- **Pressable rows on the UI page are pills as wide as their label**, with the explanation beneath
  and a › when the row opens something: *Export / Import…*, *Devices*, *Battery settings for this
  app*. Rows with their own control stay plain rows.
- **Described rows have one shape.** A bold label, a dim-gold explanation, and a thin dim-gold rule
  down the left edge, with minimal padding. Explanations and hints are dim gold (`#C8C800`)
  everywhere, including the lines under the two main-page switches; red still means “fix this”.
- **No stock dialogs are left on these pages.** Rename this device, reset all, the colour picker,
  “nothing to be reachable for”, “notifications are required” and the Mac hotspot credentials are
  all the fork’s own black dialog with pills.
- **Desktop: no white controls.** The font dropdowns were grey boxes and the slider knobs white;
  both are drawn in the theme now.
- **Colour settings changed to match.** “Switches” has two colours, *On* and *Off*, in place of the
  four thumb and track colours of “Bluetooth switch”. The toggle buttons’ selected colours default
  to black with yellow text, and their border-width slider sets the unselected frame. “Notes, hints
  and explanations” sets the dim gold.

### Fixes

- **The carpet stays yellow during a transfer (Android).** Its tint was switched off for the whole
  length of any transfer, to protect a QR code that a paired send never shows, which left the logo
  white. The tint is now skipped only while a code is actually on screen.
- **The progress bars clear after a received transfer (desktop).** A transfer sent by a paired
  device left both bars full and the “0s left” lines up under “Transfer complete”, because the
  standing receiver never told the window a session had ended. It now does, after every session,
  finished or failed, and the window clears the readout unless a transfer of its own is running.
- **“Directory”, not “folder”.** Every text either app shows — the Export / Import panel, the
  devices sheet and menu, the transfer log, error messages, notifications and the About text — now
  says “directory”.

## 10.0.6+084 — 2026-10-30

Built on upstream release 10.0.6, rebased from 10.0.5. One delivered build, shipping both artifacts.
Nothing the fork does changed, and nothing on the wire changed: a `+084` device pairs and transfers
with a `+083` one.

### Upstream 10.0.6

- **Linux release builds move to CI.** Upstream now builds its official Linux `.AppImage`, `.deb`
  and `.rpm` in a GitHub Actions workflow, inside an Ubuntu 22.04 container, so the binaries run on
  glibc 2.35 and newer. Their 10.0.5 AppImage was built on Mint 22, needed glibc 2.39, and failed
  the AppImage catalog test. This changes how *upstream* ships, not what the app does. Our `.deb` is
  still built locally for this machine.
- **Everything else is version and docs.** The desktop version fields, the version line in the About
  dialog, and README notes on the new `.rpm`, the glibc floor and the updated Ubuntu build
  dependencies. The transfer engine, the encryption, the Bluetooth LE exchange and the Android app
  are untouched, so there was nothing to mirror into the Kotlin reimplementation.
- **All 80 fork commits replayed onto it.** Four files needed a hand, and each kept the fork's side.
  Upstream's own `CLAUDE.md` and README are replaced by ours. The desktop bundle config keeps our
  package and binary names either side of upstream's version bump. The About dialog keeps our fork
  header and takes upstream's new version line. Apart from upstream's changes, the rebased code is
  identical to `+083`.

### The build counter carried on again

- **This release is `+084`, not `+001`.** Upstream's Android `versionCode` has been `24` since
  v10.0.3, and its Android `versionName` still reads `10.0.3`. Upstream has not shipped an Android
  change since then. A reset would build `240001` against the `240083` already installed, which
  Android refuses as a downgrade, so the counter continues for the third upstream release in a row.

## 10.0.5+083 — 2026-10-30

Built on upstream release 10.0.5, like `+082`. One delivered build, shipping both artifacts. Nothing
on the wire changed. A `+083` device pairs and transfers with a `+082` one.

### Desktop: right-click a paired device for its menu

- **The menu Android shows on a long press, now on the PC.** Right-clicking a paired device opens it,
  either the device's pill on the main page or its row in the Devices panel. It has the same six
  items in the same order: **Rename…**, **Receive directory…**, **Ask before accepting** /
  **Accept without asking**, **Send over hotspot**, **Receive over hotspot** and **Forget this
  device**. Before this, a device could only be forgotten from the small buttons in the Devices
  panel, and right-click did nothing.
- **Rename sets a name for this PC only.** It is stored apart from the name the device announces, so
  the next scan cannot undo it. Leaving it empty goes back to the announced name. It works the same
  way as Android's alias.
- **Each device can have its own receive directory.** Files from that device land there, and
  devices without one keep using the shared *Receive into* directory. Unattended transfers and
  *Receive over hotspot* both follow it, and the device's panel row shows *Receives into …* when
  one is set.
- **Forget asks first.** The confirmation dialog explains what is lost: the device's name, its
  directory and its remembered address. It can be found again by scanning, because forgetting does
  not un-pair anything. The panel's small buttons now run the same actions as the menu.
- **Existing pairings carry over.** The two new per-device settings are optional fields in the
  pairing store, so a store written by `+082` loads unchanged.

### Android

- **No changes.** This APK is built only as the paired artifact for `+083`.

## 10.0.5+082 — 2026-09-26

Built on upstream release 10.0.5, rebased from 10.0.4. One delivered build, shipping both artifacts.
Nothing the fork does changed, and nothing on the wire changed: a `+082` device pairs and transfers
with a `+081` one.

### Upstream 10.0.5

- **A version-bump release.** Upstream's whole delta is the three desktop version fields, the version
  line in the About dialog, and a README paragraph about installing the official Windows build via
  `winget`. The transfer engine, the Noise transport, the chunk format, the Bluetooth LE credential
  exchange and the Android app are all untouched — so there was nothing to mirror into the Kotlin
  reimplementation of the protocol, and no reason for a `+082` device to behave differently from a
  `+081` one.
- **The desktop crates caught up with their own release tag.** They had been reading `10.0.1` while
  the tags moved on to 10.0.2, 10.0.3 and 10.0.4; at v10.0.5 they finally say `10.0.5`. Android's
  `versionName` still lags at `10.0.3`, so the release tag remains the only honest source for the
  version both our artifacts carry.
- **All 76 fork commits replayed onto it.** Three files needed a hand: the desktop bundle config kept
  our package and binary names either side of the version upstream bumped, the fork README replaces
  upstream's wholesale, and the About dialog kept our fork header while taking upstream's new version
  line — that line documents the release we are built on, and no fork commit owns it.

### The build counter carried on instead of resetting

- **This release is `+082`, not `+001`.** Upstream's Android `versionCode` has stood at `24` since
  v10.0.3 — 10.0.4 bumped only the Apple apps, 10.0.5 only the desktop crates — and ours is derived
  as `<upstream's> × 10000 + <build number>`. Resetting the counter would have built `240001` against
  the `240081` already on the phone, which Android refuses as a downgrade. So the counter continues,
  for the second upstream release in a row, and the skip is now written into `build.gradle` beside the
  numbers themselves.

## 10.0.4+081 — 2026-09-18

Built on upstream release 10.0.4. One delivered build, shipping both artifacts. Nothing on the wire
changed: a `+081` device pairs and transfers with a `+080` one. The Android app is unchanged — its
APK is built for the paired-artifact rule.

### A running transfer keeps its progress bars on screen (desktop)

- **The readout was being pushed off the bottom of the window.** Sending from the desktop showed no
  progress bars at all and the last log line sliced in half under the *Cancel Transfer* button. The
  main page is a fixed-height flex column whose last two children are the two bars, so whatever does
  not fit is not merely cramped — it is pushed past the bottom edge and lost. Measured at the default
  600×800 with six files in flight, the column wanted 783px against 747px of viewport, and 855px with
  Bluetooth off, which adds the peer row: the output box, the only item in the column that can shrink,
  absorbed the whole deficit and collapsed to its own border and padding, and both bars fell off the
  end. The fork's own additions are what filled the column — the logo block, the device-pill strip,
  the Bluetooth hint and the two-line readouts.
- **A transfer now takes the screen.** While one runs, the device-pill strip, the Bluetooth row and
  its hint, and the file-mode, connection-mode and peer rows fold away — none of them can be touched
  mid-transfer — and come back the moment it ends. That returns about 320px: the column fits the same
  window with both bars on screen, and the log grows from 16px to 301px. The top bar stays, since a
  hotspot transfer without Bluetooth shows its QR code and password there.
- **The log also keeps a floor**, so it can never again collapse to a sliver, and the column now
  scrolls rather than silently dropping its last children if the window is dragged shorter than even
  the folded stack needs. Checked idle and running, Bluetooth on and off, at 747, 800 and 640px.

## 10.0.4+080 — 2026-09-13

Built on upstream release 10.0.4. One delivered build, shipping both artifacts. Nothing on the wire
changed: a `+080` device pairs and transfers with a `+079` one. The desktop app is unchanged — its
`.deb` is built for the paired-artifact rule.

### A “Stay reachable” transfer shows on the screen brought over it (Android)

- **The log and the progress bars now show a transfer the background service is running.** With
  the switch on, a paired device could send to the phone and the files landed — but opening the
  app during the transfer showed a still log and no bars over a transfer that was in fact under
  way. The service runs its transfers on a ViewModel of its own (there may be no screen to borrow
  one from), and the log and bars were fields of *each* ViewModel, so the service's transfer posted
  into LiveData nobody watched while the screen watched its own, identical but separate, fields.
  They are now one per process: the transcript, its sequence number and the four progress LiveData
  live in a single `TransferFeed`, and both ViewModels write into it. Bringing the app to the
  front seeds the log from the shared transcript, picks up the current bar values at once, and
  sees the bars go away when the service's transfer finishes — exactly as for a transfer started
  on screen.
- As a consequence, **lines the service logs while the app is closed** — a network it could not
  listen on, a transfer it refused and why — are in the log the next time the app is opened,
  rather than lost with the ViewModel nobody ever looked at.
- Not changed: the Start button stays enabled and there is no Cancel for a service-run transfer;
  the screen shows it, it does not yet drive it.

## 10.0.4+079 — 2026-09-12

Built on upstream release 10.0.4. One delivered build, shipping both artifacts. Nothing on the wire
changed: a `+079` device pairs and transfers with a `+078` one.

### Files or a folder, from every device pill (both apps)

A device pill opened the file picker and nothing else; sending a *folder* to a paired device meant
falling back to the classic route with its mode and password. Now **each pill is split in two under
one outline**: the name half sends files — exactly the one tap it always was — and a folder-glyph
half on its right sends one folder. Both rows of a column have it, so a device reads
`[ ᯤ Name | 📁 ]` over this network and `[ ⚡ Name | 📁 ]` over a hotspot. It is the strip's version
of the main page's *Files to send | Directory to send* twins: the choice is made by where the tap
lands, with no mode set beforehand and no question asked afterwards.

- **The glyph is a tinted vector on both platforms**, like the Wi-Fi mark, so it follows the UI
  page's colours rather than being the one full-colour emoji on a yellow-on-black screen. A tooltip
  on the desktop, and the long-press label on Android, says what it does.
- **Android:** the folder picker now knows about paired devices exactly as the file picker does, for
  both the network and the hotspot route; the folder-loading code is shared with the classic
  *Directory to send* button; and **an empty folder is refused** with a line in the log rather than
  sent as nothing. The two halves round only their outer ends and overlap by exactly one stroke, so
  they meet as a single hairline. Holding either half still drags the column or opens the menu.
- **Desktop:** a folder goes through the same expansion as the main page's directory button, so it
  is recreated on the far end with its name rather than flattened into loose files.

### Drag to reorder on the desktop

- **Press a column and move it.** It reorders live as it crosses the others — as the Android strip
  has since `+075` — and the order is saved on release. The store's array order *is* the order,
  on both platforms, with the same rules: unknown ids are ignored and peers left out keep their
  places at the end, so a stale view of the list can never silently drop a device.
- Written with pointer events rather than HTML5 drag-and-drop, because the window's native drop
  handler — the one that takes files dropped onto the app — is the machinery HTML5 drags go through.
  A press that never moves is still a click; one that did is not allowed to become a click
  afterwards, so letting go of a dragged pill never opens a file picker. A copy of the column rides
  under the pointer while the column itself fades in the slot it is being moved to, and a scan
  finishing mid-drag no longer redraws the strip out from under it.

## 10.0.4+078 — 2026-09-12

Built on upstream release 10.0.4. Three delivered builds (`+076` … `+078`), each shipping both
artifacts. **Both ends must be on `+078`** — the presence record and a new pre-handshake hello
changed the wire, so a `+078` device cannot pair or transfer with a `+075` one.

### Pairwise pairing keys — no group, no direction

The `+075` design shared **one** key between all of a person's devices. Pairing a third device by
scanning *its* fresh code silently replaced the key on the phone that scanned it — stranding the
device it had been paired with before, and leaving a stale, seemingly-reachable pill on screen. This
replaces that model wholesale.

- **Each pair of devices has its own 32-byte key.** A device holds one key per peer, plus the keys of
  codes it has shown and nobody has claimed yet. Pairing is symmetric: either device shows a code,
  the other scans or types it, and **a third pairing adds a key without touching the others**.
- **How the two ends learn each other.** The shown code (pairing URI **v2**) carries the shower's
  device id and a fresh key. The scanner stores the shower at once and introduces itself over
  presence under that key; the shower — seeing a valid introduction under a code it showed — stores
  the scanner and spends the code. One code, one pairing.
- **Presence record v2** adds a 4-byte key id after the device id, so a device holding one key per
  peer picks the right one to verify a packet with instead of trying each. New known-answer vector,
  byte-identical in Rust and Kotlin.
- **A hello before the handshake.** Between the plaintext preamble and the Noise handshake, a paired
  connection now exchanges who is calling and under which key id — so the listener chooses its pair
  key *before* the handshake, and answers **"not paired with you"** or **"different pairing key —
  pair again"** in words rather than a bare handshake failure. Every hello byte is bound into the
  Noise prologue, exactly like the preamble.
- **Per-pair credentials throughout.** The Noise PSK, the presence HMAC key, the derived Wi-Fi
  hotspot password and the Bluetooth doorbell tag all derive from the one pair key; the BLE OS
  characteristic carries the caller's id in a paired session so a hotspot host can derive them.
- **Existing pairings migrate.** Each peer known under the old shared key keeps it as the pair key
  with that one device, so a pairing that already worked keeps working after the update.

### "Stay reachable" on the main page

- **The switch that lets a paired device reach a phone with the app closed now sits directly under
  *Use Bluetooth*** on the main screen — it is the most consequential toggle in the app and the one
  with a real battery cost, so it belongs in front of you rather than three taps deep in the UI page.
  Same setting as the UI page's row; the line under it turns red while it is on.
- **The notification's Stop clears the setting**, and returning to the app restarts a service the
  phone has killed — but never one you turned off yourself.

### Desktop

- **"Devices ＋"** gains the ＋ to match the Android control.
- **The Devices panel no longer renders its contents twice.** Opening it, a scan finishing and a
  store change each redrew, and two overlapping refreshes both appended; the body is now built
  off-screen and only the newest refresh is allowed to land.
- **The main page gains the paired-device pill strip** — the desktop end of the Android strip: a
  Wi-Fi pill to send over this network and a ⚡ pill over a hotspot, one column per device, drawn
  from the store and refreshed on every change.

### Fixes

- **A second pairing no longer kills the desktop's listener** (the `+076`/`+077` regression). Pairing
  called `restart_serving`, which tore down and immediately re-bound the TCP accept socket while the
  old one was still in its 250 ms poll loop — hitting `EADDRINUSE` and leaving the port dead, so the
  desktop silently stopped accepting connections (its `SO_REUSEADDR` UDP responder survived, so it
  still *answered* presence but refused every transfer). `restart_serving` is now idempotent: the
  serve loops read the keys afresh per connection, so a new pairing needs no rebind at all.
- **The send sheet's device pill** is a normal wrap-content pill again, not a full-width bar.

## 10.0.4+075 — 2026-09-11

Built on upstream release 10.0.4. Eight delivered builds (`+068` … `+075`), each shipping both
artifacts. **Both ends must be on `+075`** — the paired offer's wire format changed.

**Paired devices**: send to a device you already know, in one tap, with nothing to do on the
device receiving.

### Why this exists

Upstream's Shared Network mode already had the hard parts — the Noise transport, HMAC-authenticated
LAN discovery, the whole file protocol. What it did not have was **identity** or **standing
presence**, so every transfer still meant arming both devices within the same minute and agreeing a
ten-character password by QR or Bluetooth. That choreography, not the transport, was what made
sending a file a ceremony.

### Major features

- **A device group.** One 32-byte random key, carried once by QR — scanned, or read off the grouped
  base32 printed under it. From it everything else derives with a labelled HMAC: the presence key,
  the Noise pre-shared key, and the Wi-Fi credential a paired hotspot uses.
- **It is stronger than what it replaces.** There is no PBKDF2 on this path and there must not be:
  stretching exists to slow a dictionary attack on a low-entropy password, and a 256-bit random key
  has no dictionary. The residual gap named in `docs/shared-network-crypto.md` §2 — an in-path
  attacker's offline crack of the ~58-bit generated password — simply does not exist here.
- **Presence** on a new record (`FCPR`, port 3291), deliberately *not* an extension of `FCAP`: that
  layout is pinned by a known-answer vector shared with Apple, is keyed on the transfer password,
  and answers a different question.
- **A standing receiver.** A paired device serves transfers while its app is open, so the sending
  side needs no arming on the far end at all.
- **The hotspot needs no password either.** Both ends derive it, and an Android host's Wi-Fi Direct
  group name is `DIRECT-fc-` plus that password — so the one SSID a *generated* password could never
  produce is exactly the one a *derived* password can.
- **And it needs nothing tapped over there.** A paired device advertises over BLE while it is open,
  so a sender reaches it over the LAN where the network passes traffic between clients, and over
  Bluetooth where it does not — which is the case the hotspot route exists for. The offer carries a
  `request` field for this; version 2, in Rust and Kotlin together.

### Built for this network, not a textbook one

- **The receiver does not beacon; it answers.** The sender shouts, and only while a device list is
  on screen — which puts the cost on the device whose screen is already lit.
- **Broadcast, not just multicast.** On 2026-08-10 a transfer died on a `/21` that dropped multicast
  between clients. The subnet broadcast address needs no group join and is what arrives there.
- **Each peer's last address is remembered and tried first.** A unicast packet reaches a phone whose
  Wi-Fi driver is filtering multicast and broadcast, which is its state nearly all of the time — so
  an idle receiver needs no `MulticastLock` in the ordinary case.
- **Wi-Fi, never cellular.** Presence asks `ConnectivityManager` for a Wi-Fi or Ethernet network,
  the same rule the shared-network transfer already applied. Walking `NetworkInterface` instead
  returns `rmnet_data0` before `wlan0` on a phone with mobile data on, which sent every probe out
  over the carrier's interface to a broadcast address computed from a carrier-assigned `/30`.

### Interface

- **Two rows of device pills** under the settings pill: this network on top, hotspot below. One
  `HorizontalScrollView` holding a column per device, so the rows align by construction and scroll
  together. **Hold** a pill to rename, set its folder, or forget it; **drag** it to reorder.
- **A share into the app asks which device**, rather than asking to press a button labelled “Files to
  send” — which at that moment was untrue, since pressing it sent the share rather than picking
  files. The pause itself stays: it exists so Hotspot and Shared Network can be chosen, and now they
  are — by a **remembered toggle**, not two more buttons.
- **The send button stops lying**: with a share armed it reads 「共有された N 件を送る」, themeable as
  `start.sharedText`.
- **Per-device receive folders**, seeded from the main screen's folder when a device is paired, and
  **red when unset** — a device with no folder refuses every transfer, which should be visible
  rather than discovered when something fails to arrive.
- **A local alias** per device, which survives every announcement — the announced name is refreshed
  constantly, so a rename stored there would be undone by the next scan.
- **A Wi-Fi icon** on the network pills: a tinted vector, because the `📶` emoji renders in full
  colour and would be the one coloured thing on a strictly yellow-on-black page.
- **The Devices pill** is a pill, styled from the UI page like its neighbour, rather than the stock
  filled Material button it inflated as.

### Stay reachable (opt-in, off by default)

- A foreground service, `specialUse` — the app already holds that permission for the automation
  door, and Android 15+ caps a `dataSync` service at six hours in any twenty-four, which an
  always-on receiver would hit daily.
- **What it costs is written on the switch**, including that these phones freeze background apps and
  that EMUI's protected-app list matters as much as the battery exemption.
- Per-device auto-accept, an optional size ceiling, and a notification naming what arrived — without
  which an unattended transfer is indistinguishable from nothing having happened.
- **BLE wake** for the hotspot route, off by default and only meaningful while the above is on: an
  8-byte manufacturer-data payload tagged with a rolling HMAC of the group key. No GATT, no bonding,
  no device name in the advertisement — none of the things that have cost this fork dearly.

### Fixes

- **A paired receive refused itself, every time.** The busy guard read `transferIsRunning` live, and
  both callers set it immediately before running the transfer whose offer exchange calls the guard —
  so it was always looking at the very transfer it was being asked about. It now takes the answer as
  a parameter, sampled before arming, which makes the wrong version hard to write again.
- **Pairing was one-way.** The device that *showed* the code only ever answers probes, and both
  apps discarded any peer they had not already heard of — so it never listed the device that had
  just joined it. Fixed on Android and on the desktop.
- **Every Wi-Fi Direct and `LocalOnlyHotspot` failure now says what it means** instead of printing a
  number: `reason 2` reads as “the Wi-Fi framework is busy; a Wi-Fi Direct group may already exist”.
- **The fallback hotspot asks for what it needs.** `createGroup` can return `BUSY` before the
  framework checks anything, so the transfer could arrive at `startLocalOnlyHotspot` with the
  permission question unanswered; it threw, and the raw framework message was printed with no
  context. It now checks below API 33 for itself, checks the master Location switch separately, and
  resumes *the fallback* rather than restarting Wi-Fi Direct.
- **And waits for the removed group to let go of the radio** before asking for it, since
  `removeGroup()` is asynchronous and reports nothing.
- **`onFailed` no longer leaves the transfer hanging** on a hotspot that will never exist.
- **The UI page's four “白い熊 魔法絨毯 UI” button settings finally generate CSS.** Background, border
  colour, border width and corner radius have been in the catalog since the page was written and
  never did anything; the button was taking its box from the static stylesheet instead. Its text
  settings were in the same position.

### Testing

Cross-platform known-answer vectors for all three key derivations and for the presence record are
asserted on both sides, so Rust and Kotlin cannot drift. **57 Rust and 65 Kotlin tests.**

## 10.0.4+067 — 2026-09-10

Built on upstream release 10.0.4. Three delivered builds (`+065`, `+066`, `+067`), each shipping
both artifacts. **This one changes the desktop as well as Android**, so update both ends: the GATT
characteristics' security flags are part of the contract between them.

One thing, and it is a retraction as much as a fix: **the app no longer pairs over Bluetooth at
all.**

### The symptom

A pairing dialog on every transfer, on both screens. Then, worse, a direction that stopped working
outright — one phone sat on 「Advertising…」 while the other counted to ninety seconds and gave up
with `status 133`, Android's catch-all GATT failure. Clearing the pairings fixed it for a while and
it always came back. Sending to and from the Linux desktop asked for a PIN every time too.

### The cause

The three characteristics carrying the OS, the SSID and the password were declared
`ENCRYPTED_MITM`, which can only be read over a bonded, MITM-authenticated link. So the app called
`createBond()`.

Android has no public API to advertise at a stable address. Every pairing therefore landed on
whatever resolvable private address the peer was wearing at that moment, and Android filed a **new**
bond record instead of refreshing the existing one. From there it compounds: a controller's
resolving list holds only a handful of identity keys, so once it fills the peer stops resolving,
`bondState` reads `BOND_NONE` on a device that is demonstrably bonded, the app pairs again — and in
goes another record.

Counted on the two test phones: **fifteen bond records for one peer**, thirty-seven bonds in total,
against the other phone's five. The phone with thirty-seven was the one that failed as GATT central,
every time, in exactly the direction that made it connect out. The desktop was never really the same
fault — it advertises at its permanent public address, so nothing about it needs resolving.

### The fix

The characteristics become plain on all three platforms, and both `createBond()` call sites go with
the helper that held one. Nothing pairs, so nothing accumulates. The central reads the OS
characteristic immediately instead of bonding first and waiting for `BOND_BONDED` to re-issue the
read. Android, Linux (`secure_read`/`secure_write`) and Windows (`GattProtectionLevel::Plain`) move
in one commit — a peer still demanding encryption would force the bonding the others no longer do.

### The trade

The credential exchange is no longer encrypted at the link layer. For the few hundred milliseconds
of the handshake, someone within Bluetooth range could read the transfer password off the air. That
is a deliberate choice, taken knowingly, and the reasoning sits in the code comment beside the
permissions so it is not quietly reverted later. Everything after the handshake is unaffected: the
transfer itself is still Noise-encrypted with a key derived from that password, exactly as before.

### A wrong turn, recorded

Build `+065` shipped a "duplicate bond" pruner and made things materially worse before this was
understood. A dual-mode bond is **one** bond that Android exposes as **two** `BluetoothDevice`
entries — one at the classic address, one at the LE address, carrying the same name — and the
pruner read that as a duplicate and removed one. Removing either entry destroys the whole bond on
that side, leaving the peer holding keys this device had forgotten: a one-sided removal, the exact
thing `docs/bluetooth-field-guide.md` says never to do. That is what turned the repeated PIN prompts
into failed reads. `+066` reverted it wholesale and added the diagnostics that made the fifteen
records countable; `+067` removes the reason to bond in the first place.

## 10.0.4+064 — 2026-09-07

Built on upstream release 10.0.4. Two delivered builds (`+063`, `+064`), each shipping both
artifacts: the signed Android APK and the amd64 `.deb`. Android only — nothing in the transfer
engine, the wire protocol or the desktop app changed, so a `+062` device and a `+064` device
transfer with each other exactly as before.

One thing: **a folder shared to the app is now sent as a folder.**

### The bug

Sharing a folder to 魔法絨毯 from a file manager armed it as though it were a file, and then killed
the transfer partway through. `open(2)` on a directory with `O_RDONLY` succeeds on Linux, so
`ContentResolver.openInputStream()` handed back a perfectly healthy stream; the header went out
carrying the directory's own 3.44 KB "size"; and the first `read()` in `Send.kt` failed with
`EISDIR (Is a directory)` — after the transfer had connected, negotiated and announced the file.
The only way to send a folder was to open the app and pick it again through 「Directory to send」.

### Detection, done properly

Whether a shared URI is a folder cannot be settled by asking politely. A file manager sharing
through a plain `FileProvider` answers every cheap question wrongly:

- **its mime type is a guess from the name** — Total Commander offered a folder called
  `Unfamiliar -- [7][107] (2026) 1080p.10bit` as an ordinary 3.44 KB file, because the name looks
  like it ends in an extension;
- **its URI is not a document URI**, so there is no document id to resolve into a path or a tree;
- **`openFile()` hands over a real directory descriptor** without a word of complaint.

So the app asks the kernel, which no provider can misreport: `S_ISDIR` on the `fstat` of the
descriptor the sender itself opened. The cheaper checks — tree URI, directory mime type, `file://`
path — still run first and cover the other senders; the descriptor probe is the backstop that
catches everything else.

### Expansion, by whichever route the URI allows

- A **tree URI** carries a grant over its children and is listed directly.
- A **document URI** grants only itself, so its id is rebuilt as a tree URI and tried.
- Everything else is walked on the filesystem — the path recovered by `readlink`-ing
  `/proc/self/fd/<n>`, which is the only way a `FileProvider` URI will give one up. Depth-limited,
  because a symlink pointing at its own ancestor would otherwise recurse for ever.

The folder's own name seeds the relative paths, so the receiving device recreates the folder and its
subdirectories rather than dumping the contents loose — the same rule 「Directory to send」 already
followed.

### Failing out loud

- A folder held by a **cloud app** has no path to walk and cannot be expanded by either route. It is
  now skipped with a line saying so, and the rest of the share still goes — instead of arming a
  transfer that would die at the first read.
- An **empty** folder says it is empty, which is a different sentence from "could not read it".

### Mixed shares

Files *and* folders in one share now work as a single selection. The share path never wrote the
relative-path list at all, and the three lists — files, streams, paths — are paired by position, so
loose files would otherwise have inherited the folder's path.

「Directory to send」 still opens the picker unconditionally, so there is always a way to choose a
different folder than the one that was shared.

## 10.0.4+062 — 2026-09-04

Built on upstream release 10.0.4. One delivered build (`+062`), shipping both artifacts: the signed
Android APK and the amd64 `.deb`. Nothing in the transfer engine, the wire protocol or the desktop
app changed — a `+061` device and a `+062` device transfer with each other exactly as before.

This release is the fork's half of the sister-app **automation contract v2**: the backup surface that
lets 白い熊's other apps trigger this one's export, and now take its data and give it back.

### The token stops being the gate

- **Automation ships on.** The master switch now defaults to **on**, and a new 「Use authorization
  token?」 switch defaults to **off**. A pasted secret cannot survive a wipe, and the case this
  contract now serves is a companion app restoring apps *and their data* onto a clean phone, where
  nothing has been configured and nobody has pasted anything.
- **A token sent to us while the switch is off is ignored, never refused.** Tokens sit in task
  arguments and workspace variables that outlive the setting they were pasted for; refusing one
  would turn a switch nobody flipped into half a backup batch mysteriously failing.
- **Turn it on and it works exactly as before** — the 24-byte token is generated on the phone,
  compared in constant time, and kept in a preferences file the backup itself never reads, so it can
  never travel inside an archive.
- **The token row is hidden while no token is being asked for.** A 48-character secret sitting under
  an off switch only invites pasting it somewhere it will do nothing.
- Both checks now live in **one** function, so “automation disabled” and “bad token” cannot drift
  apart into two different answers.

### A second, stricter door — data out, and data back

- **A `ContentProvider` at `<app id>.automation`** answers `describe`, `export`, `import` and
  `cancel`. It exists because a broadcast cannot tell you who sent it, and because a companion app
  drawing a row per installed app needs a synchronous answer rather than a round trip.
- **The caller is checked three ways**: an exact package name — never a prefix, since any sideloaded
  app may call itself `shiroikuma.something` — then the uid the kernel reports, then a **pinned
  signing certificate**. Every app in this family has its own key, so each permitted caller is
  pinned by name.
- **Payload moves through a file descriptor the caller opens**, never a path and never a URI. The
  caller assembles a backup in a temporary place and renames it on commit, and encrypts and
  checksums per file it knows about — a file this app dropped in itself would be renamed out from
  under it, sit in plaintext inside an encrypted backup, and go unverified. The descriptor is
  duplicated before it leaves the call and closed on every path out.
- **Restoring is possible only here.** It never gets a broadcast action: the open door is exported
  without a permission, so an import there would let any app on the phone flatten this one.
- **`describe` answers a header without exporting anything** — app id, version, archive format and
  the oldest format this build can still read — so a restore can be refused before megabytes are
  streamed into an app that would reject them.
- **The work runs in a foreground service**, because a backgrounded app writing for any length of
  time is frozen mid-stream on this phone, and a truncated archive under a success reply is the
  worst possible failure: indistinguishable from a good backup until the day it is restored.
- **An import is spooled to the cache and validated there** rather than read whole into memory, and
  nothing is written until the entire archive has arrived and been checked.
- **The app can be listed while it is frozen.** Three manifest entries advertise the contract, so a
  companion app can answer “can this be backed up” for a disabled package without waking it.

### Stopping an export, and never leaving half a backup behind

- **`CANCEL_EXPORT` is new** — this fork had no way to stop a running export from outside. It is
  declared on the exported receiver, because a stop button living on a private service cannot be
  reached by the app that started the export.
- **The export unwinds at a category boundary**, never mid-write, so a cancelled archive is never
  half a file.
- **The archive is now written to `<name>.part` and renamed into place only once it is complete.**
  It used to be written straight to its final name, so a cancelled or killed export left a truncated
  file behind — and since every app's backups share one folder sorted by date, that file silently
  became “the latest backup” of this app. A cancelled run now leaves the folder exactly as it found
  it.
- **The cancelled run still reports that it was cancelled**, through the same single-fire guard that
  makes a success and a failure mutually exclusive, so a stopped export can never be confused with
  one still running unseen.
- **A cancel that arrives when nothing is running does nothing at all** — not an error, not a crash.
- **Only one export at a time**, guarded in memory and released on every exit path. The flag is
  deliberately never persisted: one crash would otherwise wedge backups for good.

### Progress that says which row is running

- Every progress message now carries **the category being written**, so a caller's panel highlights
  the right row instead of guessing from a count.
- Real counts, never a percentage, at most one message every 500 ms with the final one always sent —
  and one implementation shared by both doors, rather than two copies to drift apart.

### Fixes found while porting

- **`<queries>` was missing from the manifest entirely.** Without it, `setPackage` on this app's
  reply and progress broadcasts fails **silently** on Android 11+, and the package lookups behind
  the identity check are visibility-filtered too. Both automation callers are now named.
- **A refused foreground-service start no longer strands the caller's open file.** The descriptor is
  taken into single ownership the moment it arrives and closed if the start is refused — a real leak
  on a path that only appears when the system declines a background start.

## 10.0.4+061 — 2026-08-14

Built on upstream release 10.0.4. One delivered build (`+061`).

### One answer for the whole transfer

- **The file-conflict dialog now carries “Apply to every remaining file”.** Sending a folder the
  other device already has asked the same question once per file — ten files, ten identical dialogs,
  each one a stop to walk back to. A ticked answer now stands for the rest of the transfer.
- **Nothing on the wire changed.** The answer is remembered on the *sending* device, where it is
  given: a local in the send loop on the desktop, a field cleared at the start of every send loop on
  the phone (and again in `cleanUpTransfer()`, since the viewmodel outlives a transfer). Each file
  still sends the same `0`/`1`/`2` it always did, so a device still running `+060` understands every
  file of the transfer and no new version guard was needed.
- **A repeated *rename* means “keep both”, not “reuse that name”.** A name is used once; reapplying
  the one that was typed would send every remaining file under it and pile them all onto the first at
  the far end. So what is remembered is the *rule*, and each file takes its own `name (copy).ext`.
  That settles the dialog too: with the box ticked there is nothing to type, so **Rename** is a
  single click, the name field stays away, and a hint line says where the names will come from. The
  first file goes through the rule as well, so the answer cannot depend on which file happened to
  collide first.
- **The toggle appears only while files remain** — on the last file it would be a control that does
  nothing. And clicking away from the desktop dialog is still *skip this one*, never *skip all*: a
  stray click must not decide the rest of the transfer.
- Left alone deliberately: a file with the same name **and** size is still hashed before the sender
  can answer, even under a standing *skip all*. Skipping that needs a wire change, which would break
  conflict handling against the `+060` build already installed on both devices.

### Under it

- `suggest_rename()` now exists in all three places that need it and is tested in all three:
  `core/src/utils.rs`, Android's `Utilities.kt` (moved out of `MainActivity`, which the sticky path
  could not reach), and `main.js`. All three must answer the same, or a transfer would name its
  files differently depending on which app is sending.
- A protocol test (`transfer_tests::apply_to_all_answers_the_rest`) runs three already-present files
  through both halves of the exchange over a duplex, for each of the three answers, and asserts the
  two things nothing else would catch: that the question is put **exactly once**, and that a sticky
  rename lands three separately named copies rather than three writes to one.

## 10.0.4+060 — 2026-08-12

Built on upstream release 10.0.4. Two delivered builds (`+059`, `+060`).

### The log says which device is being waited on

- **Choosing what to transfer now prints what to do on the other device.** Picking the files to send,
  or the directory to receive into, arms this device and then goes quiet until the other one is armed
  too — indistinguishable from a hang unless you already know the other end is what is holding things
  up. A send now prints *"Files selected. Now on the OTHER device: choose Receive and pick the
  destination folder."*, a receive the converse, and both follow it with *"This device will wait until
  the other device is ready."*
- It is one insertion per app rather than one per picker, placed where every selection route converges:
  `beginTransfer()` in the desktop's `main.js`, after the selection block and before the password
  handling, and `beginTransferWithSelection()` on Android. That covers the file picker, the folder
  picker, drag-and-drop, the share sheet and the one-tap *Receive in …* button alike. On Android the
  lines sit *below* the local-network and Location guards — those unwind the transfer and return, so a
  line above them would promise a wait that never starts.
- The prompts name the **action** ("choose Receive") rather than quoting a button label: the peer is
  frequently a different platform with its own wording, and this fork lets those labels be renamed
  from the *白い熊 魔法絨毯 UI* page, so a quoted label could contradict both screens at once.

### From upstream 10.0.4

- **A hotspot join that failed by a few milliseconds now retries.** `joinHotspot()` starts the
  transfer from `onLinkPropertiesChanged`, but the network's IPv4 route is not necessarily in the
  kernel the instant those properties arrive, and `bindProcessToNetwork` is not guaranteed to have
  taken effect either. The connect got exactly one attempt, so a little skew ended the transfer with
  `ENETUNREACH` — a local "no route" error, meaning nothing ever reached the host, which sat waiting
  for a connection it was never sent. The shared-network path already retried for 30 seconds; both now
  go through the same `connectToPeerWithRetry()`. Upstream's own fix, arriving with this rebase.

### Packaging

- **The build counter did not reset for this upstream bump.** It normally restarts at `+001` on each
  rebase, which stays monotonic only because Android's `versionCode` is
  `<upstream's versionCode> × 10000 + <build number>` and upstream's number climbs alongside the
  release. `10.0.4` left it at `24` — the tag bumps only the Apple apps — so a reset would have built
  `versionCode 240001` against the `240058` already on the phone, and Android would have refused the
  APK as a downgrade. The counter carried on from `+058` instead, and `upstreamVersionCode` still
  mirrors upstream verbatim.
- The desktop crates remain at `10.0.1` upstream while the tag reads `10.0.4`; as ever the **tag** is
  taken as the release, so both artifacts carry `10.0.4` and keep sharing one version string.

## 10.0.3+058 — 2026-08-12

Built on upstream release 10.0.3. Nine delivered builds (`+050`–`+058`), measured throughout
against both phones over hotspot and shared network.

### The hotspot is now the phone's, and it is four times wider

- **Android hosts the hotspot when the peer is Linux.** Its Wi-Fi Direct group negotiates an
  **80 MHz** channel; NetworkManager exposes `band` and `channel` but nothing for width, so the
  desktop's access point comes up **20 MHz** on any band — measured at 2437 MHz and again at
  5745 MHz, both 20. Measured result: **47.5 MB/s peak against 20.3**. Both sides' `is_hosting`
  move together by necessity; split them and both ends would sit waiting to join.
- **The desktop's own hotspot asks for 5 GHz** (channel 149) with a single fallback to the old
  behaviour, for the cases where it still hosts. One attempt only — a channel the regulatory
  domain refuses takes 25.6 s to fail, so a ladder of candidates would spend minutes in the dark.
- **A joiner uses the SSID the peer sent** instead of deriving it from the password. Every hotspot
  name is normally derived — `flyingCarpet_` plus two bytes of the key — which works only while
  every host names its own access point that way. A Wi-Fi Direct group owner's network name *must*
  begin with `DIRECT-`, so the desktop computed a network that did not exist and NetworkManager
  correctly reported it missing.
- **`find_gateway()` no longer depends on net-tools.** It shelled out to `route`, which modern
  distributions no longer install, so it returned an empty string and the joining device waited
  for ever for an address NetworkManager had handed it seconds earlier. It also required a default
  route, which a group owner — having no internet to share — need not offer at all. Now: iproute2,
  then NetworkManager's gateway, then the DHCP server itself, which for a group owner *is* the peer.
- **The system network picker opens only once the peer's hotspot is on the air.** It used to be
  asked to pick a network that did not exist yet, sit there, and offer to keep trying — which
  always worked, which was the tell.
- Teardown and the stale-profile sweep both learned about `DIRECT-fc-*` connections, which a
  joining desktop now creates and would otherwise leak one per transfer.

### Sending from the phone over a hotspot works again

- **The BLE role, not send/receive, decides who reads the credentials.** This fork made Linux
  advertise first in both directions so it never has to connect out, which makes a *sending* phone
  the central against a desktop peer. Both `connectToPeer()`'s joining branch and
  `hotspotCredentialsReady()` still assumed sender ⇒ peripheral, so a sending phone took the
  do-nothing branch meant for the other role and never issued the SSID read: the transfer sat on
  "Setting up WiFi for the transfer" indefinitely while the desktop waited to be read. Receiving
  worked only because it happened to fall in the other branch.

### Transfers hold the radio, and notice when the other end disappears

- **A WifiLock (`FULL_LOW_LATENCY`) and a wake lock for the length of a transfer.** Without one the
  WiFi driver power-saves and runs background scans mid-transfer, regardless of the screen being on
  and the app in front — and only the *receiving* side is idle enough for it to happen. The desktop
  peer measured round-trip time swinging from 4.7 ms to 541 ms and the sender's pacing collapsing to
  19.5 mbps. With the lock: 14–41 ms, 191–383 mbps, and that direction roughly doubled.
- **The receive buffer is no longer pinned.** Setting `SO_RCVBUF` by hand switches off receive-window
  autotuning for the life of the socket, freezing the window at 1023 KB — ample at a 20 ms round
  trip, a hard ceiling once latency climbs. The send buffer stays: it is write-ahead rather than a
  window, and removing it halved sending by making storage reads and network writes serialise.
- **TCP keepalive and a 30-second idle timeout on the chunk loop.** Cancelling on the sending device
  drops its WiFi as part of teardown, so the FIN often never arrives and the connection is left
  half-open — the receiving end used to sit blocked in `read` for ever, progress bar frozen, with
  Cancel the only way out. The timeout guards only the chunk loop, where data arrives continuously;
  the waits that legitimately take minutes happen before it.
- **Files are received into `<name>.part` and renamed once whole.** A cancelled or dropped transfer
  used to leave a truncated file wearing the real filename, indistinguishable from a complete one
  and quietly wrong months later. On Android this also fixed an output stream that was never closed.

### The readout says something true

- **Two lines instead of one** — data on the first, clock on the second. They shared a line that
  wrapped anyway, and a wrapped line breaks wherever the glyphs land rather than between the two
  ideas in it.
- **Elapsed as well as remaining.** Remaining answers "how much longer"; elapsed answers "has this
  been going long enough that something is wrong", which is the question a slow transfer provokes.
- **Speed is a rolling five-second rate, quoted MB/s first**, with megabits in brackets. The old
  figure averaged from the first byte, so it dragged connection setup and the file-conflict hash of
  a multi-gigabyte file through itself for ever — a 3.5 GB transfer reported 214 mbps while the wire
  was sustaining about 280 — and a stall never showed at all.
- **Every clock measures the data phase.** Waiting on a file-conflict dialogue is a *human* wait,
  seconds or minutes while somebody types a new filename, and it no longer counts as transfer time.
- **The desktop clears its progress readout when a transfer is cancelled.** The clearing sat behind
  the cancel guard in the `enableUi` handler and simply never ran, leaving a bar and a countdown on
  screen for a transfer that had already stopped.
- **The VPN warning asks whether *our* traffic is tunnelled**, rather than whether any VPN exists
  anywhere on the device. An app on the VPN's excluded list was being told, on every single
  transfer, to turn off something already irrelevant to it.

### Branding

- Every user-visible string names the fork: the welcome line, the About dialogs and their titles,
  the Bluetooth fallback message, the password prompt, the Bluetooth discovery messages, and the
  version-mismatch error — which also pointed people at upstream's download page for an update they
  would never receive, and now points at this repository.
- Deliberately untouched: `PSK_SALT`, `DISCOVERY_INFO`, the `flyingCarpet_` SSID prefix and the code
  namespace. Those are wire constants and packaging identity shared with the stock and Apple builds;
  changing either salt would silently break interoperability with every other implementation.
  Upstream's copyright stays in About, beneath a line identifying the fork.

## 10.0.3+049 — 2026-08-10

- **Sharing a file to the app no longer starts the transfer on the spot.** The share sheet hands over
  files; it does not hand over a decision — and the previous behaviour began transferring immediately
  with whatever connection type happened to be selected last, which is not a detail: hotspot mode
  takes both devices off their network for the duration, and Shared Network does not. There was no
  moment in which to choose.
- The share now **arms** the selection instead of consuming it: the files are preselected, the mode
  switches to Send, and the log says what to do. **Choose Hotspot or Shared Network, then press the
  send button** — the connection type is read at that moment, not at the moment the share arrived.
  The prompt names the send button by its *actual current label*, since that label is one of the
  things the UI page can change.
- Two ways out: pressing **Directory to send** replaces the shared files with a picked directory, and
  switching to **Receive** abandons the selection — those files were handed over to be sent, and the
  button is about to mean something else.

## 10.0.3+048 — 2026-08-10

- **The "Directory to send" button is cleared while a transfer runs.** `toggleUI()` only disabled
  it, so it stayed on screen — greyed out but still there — beside CANCEL TRANSFER, offering
  something that was no longer on offer. It shares its row with the start button, which goes
  invisible so the cancel button can take its place, and the remembered-directory button beside it
  has always been hidden outright; this one was the odd one out. It is hidden for the duration and
  restored from the mode afterwards, which is what governs it the rest of the time. With it gone the
  start button holds the whole row while invisible, so the row keeps its height and CANCEL TRANSFER
  sits centred rather than pushed to one side.

## 10.0.3+047 — 2026-08-10

Hotspot transfers are **three times faster** and work again at all: five separate faults stood
between the two phones, each one hidden behind the last, and the access point Android hands an
ordinary app turned out to be the speed limit.

### Wi-Fi Direct: 17 MB/s → 55 MB/s

- `LocalOnlyHotspot` **cannot be asked for a band**. The overload taking a `SoftApConfiguration` is
  `@SystemApi` behind `NETWORK_SETTINGS`, so an ordinary app gets whatever the framework picks — and
  on the test phone that is always **2.4 GHz, 20 MHz, 802.11n**: every session in the device's own
  softap history sat on 2412 or 2437 MHz, while the same device reports
  `config_wifiSoftap5ghzSupported: true`. Setting 5 GHz in the system hotspot settings does nothing,
  because that is the *tethering* softAP — a different path with its own stored configuration.
- The hotspot is now raised as a **Wi-Fi Direct group owner**. `createGroup()` with a `WifiP2pConfig`
  has been public since API 29 and takes `setGroupOperatingBand()`, and a P2P group owner still
  presents as an ordinary WPA2 access point — so the peer joins it exactly as before, the credentials
  travel over Bluetooth unchanged, and the wire protocol is untouched. **Measured: 17 MB/s → 55 MB/s.**
- The band is a *request*, not an instruction, so the log names the band actually obtained — a silent
  2.4 GHz group would look identical to the hotspot it replaced.
- **Every route out falls back to `LocalOnlyHotspot`**: group creation refused, credentials never
  becoming readable (retried, since some devices announce a group before they can be read), and a
  timeout for the case where neither listener fires. One latch ensures only one fallback can act, so
  two hotspots can never start. The group is removed on teardown, like the reservation beside it.
- This also settles a question worth recording: **encryption was never the bottleneck.** The same
  ChaCha20-Poly1305 path had already run at 42 MB/s over a 5 GHz network while hotspot transfers sat
  at 17 MB/s. Dropping it would have bought nothing and cost the peer authentication.

### The joiner that wiped its own credentials

- `connectToPeer()` clears ssid and password before setting them afresh, and guarded that against the
  deliberate two-connection BLE replay — but **only for the side that hosts**. A device *joining* the
  peer's hotspot set neither guard, so the post-bond OS write fell through and erased the credentials
  it had just been given and was already associating with. The join completed, its network callback
  started the transfer, and the password was gone. Guarded now on `exchangeComplete`, which is set
  only for a non-empty password — so the empty-password retry still gets through.
- A hotspot transfer reaching `startTransfer()` without a password now **names how it got there**
  (hosting, joining, or neither) instead of `derivePsk()`'s generic "the credentials were lost". It
  was that distinction that identified the bug above.

### Bluetooth status 133 could never reach its own retry

- A failed GATT connect reports `STATE_DISCONNECTED` with its status, so **every status 133 fell
  through to the terminal branch** and killed the transfer on the first attempt.
  `connectionAttemptFailed()` was written for exactly this case — *"133 in particular is thrown by a
  healthy stack talking to a peer that is right there and still advertising, and the next attempt
  usually lands"* — but was only reachable from a branch that never fires for it, so its three
  retries were never once invoked.
- The receiving side no longer goes silent for twenty seconds after "Wrote OS to peer": the stretch
  where it drops WiFi and raises a hotspot now **ticks every three seconds**, as the peripheral half
  already did.
- "A device connected over Bluetooth" is no longer announced for links that cannot belong to a live
  transfer. It fires for **any** LE connection to our GATT server — a watch or a pair of earbuds is
  enough — so it turned up under "Transfer complete" and read as though something were restarting.

### Shared Network on a large or locked-down WiFi

- **Android 17 blocks local network access by default.** `ACCESS_LOCAL_NETWORK` is a runtime
  permission there, and the app declared it but never asked for it on an install that already had
  Bluetooth granted, because the request it rode on only fires when a Bluetooth permission is
  missing. Every discovery packet was rejected with `EPERM`. The real gate now sits in
  `beginTransferWithSelection()` — the point every transfer passes through, including the one-tap
  receive and the share sheet, both of which bypassed the old one.
- **A `/21` switched the unicast scan off entirely.** The cap was 1024 hosts and a `/21` has 2046, so
  discovery fell back to multicast alone on exactly the kind of large managed network most likely to
  drop multicast between clients. The cap now covers everything up to a `/20`, and the sweep is paced
  so 2046 datagrams go out as a trickle rather than one burst.
- **Directed broadcast** is sent alongside multicast now: one datagram, independent of subnet size,
  and an ordinary on-link destination that needs no group membership or IGMP snooping to survive the
  access point.

### UI

- **No more white flash.** `Theme.FlyingCarpet` never set `android:windowBackground`, so the window
  behind the yellow-on-black UI stayed the stock light one and showed through whenever a frame was
  drawn before the views were — most visibly returning from the system Wi-Fi dialog when joining the
  peer's hotspot.
- **The send row spans the full width**, in halves, with the same margins as the Send/Receive and
  Hotspot/Shared Network groups above it. It was a ConstraintLayout chain, which cannot express a
  slot holding two alternative buttons: chaining to a `GONE` view collapses, which centred one pill
  and pushed the other off the edge of a folded screen.
- **The title shrinks rather than colliding.** It had no end constraint at all, so it ran under the
  logo and took the About link with it. It is now bounded by the logo and autosizes between 12sp and
  34sp — full size on a wide screen, only as small as a narrow panel requires.
- The idle progress bar is gone. It was the one view in its group with no visibility handling, so the
  fork theme's border drew an empty box under the log whenever no transfer was running.

## 10.0.3+038 — 2026-08-09

Bluetooth transfers work in **both directions** between the desktop and an EMUI phone — six separate
faults were in the way, each able to hide the others — and a name collision at the destination is now
a question asked on the sending device instead of a decision made silently on the receiving one.

### The file that is already there: skip, overwrite, or rename

- Upstream decides a collision on the **receiving** device and says nothing: an identical file is
  skipped, a differing one is quietly saved as `(1) name`. Both are decisions made on the device
  whose user is not the one watching the transfer. **The sending device now asks** — *Skip*,
  *Overwrite*, or *Rename* — on both apps, in the fork's dialog dress, with the rename field
  pre-filled as `name (copy).ext` and the extension left intact.
- **Overwriting really overwrites**: the document that is there is truncated and rewritten
  (`openOutputStream(uri, "wt")` on Android, the same path on the desktop) rather than a `(1) name`
  appearing beside it, which is the whole point of choosing it.
- The receiver's own idea of the answer is gone: it no longer skips or renames behind your back, it
  reports what it found and obeys what comes back.
- **It is version-guarded**, because the exchange is a wire change. The fork announces itself as
  version `10001` (`WIRE_VERSION` in `core/src/lib.rs`, mirrored in `MainViewModel.kt`); stock v10
  sends `10` and, per its own rule, lets the higher-numbered peer decide compatibility — which it
  then obeys. A stock or Apple peer transfers exactly as before and never sees the extra fields. Two
  forks recognise each other and say so once in the log.
- The exchange, spoken only between forks: receiver sends a status (`0` no such file, `1` same name
  and size, `2` same name, different size); on `1` the sender sends its 32-byte hash and the receiver
  answers whether they are identical; on anything but `0` the sender sends its choice (`0` skip,
  `1` overwrite, `2` rename) and, for a rename, a length-prefixed relative name.
- Covered by a protocol test (`transfer_tests::file_conflict_choices_are_obeyed`) that runs both
  halves over a duplex for all three answers and asserts what ends up on disk — with a deadlock guard,
  which immediately caught that an answer sitting in the channel before the question is asked gets
  eaten by the drain that clears stale answers.
- The phone asked about the wrong name: `sendFileDetails()` now returns the relative name it actually
  put on the wire. The `path` argument is the folder part — empty for individually picked files — so
  the dialog was asking about `""` and offering to rename it to `" (copy)"`.

### Bluetooth: both directions, and the reason they kept trading places

- **Discovery could never find the peer.** The desktop advertises on an extended advertising set and
  Android's default scan is legacy-only. The phone now asks for both, and after 15 s falls back to a
  filterless scan that checks the service UUID itself.
- **The desktop's advertisement was over the 31-byte budget** — flags + 128-bit UUID + `Flying Carpet`
  is 36 — so BlueZ had to shuffle data out of it. The local name is gone; the UUID is what the peer
  filters on anyway.
- **Two harmonically related periods.** BlueZ advertised every 1280 ms while Android's `LOW_POWER`
  scan listened 512 ms in every 5120 ms — exactly four times 1280 — so a packet that fell in the gap
  fell in the gap *for ever*. The phone scans continuously while a transfer is being set up; the
  desktop asks for a 100–150 ms interval.
- **Pairing could not complete when the peer initiated it.** EMUI's stack does not present an incoming
  numeric-comparison request (`smp_send_app_cback: Unexpected event: 6`) and resets the bond four
  seconds later. The phone now calls `createBond()` itself, in both roles, before anything encrypted
  is touched.
- **A read that was answered but never delivered stalled the exchange for ever.** `read()` and
  `write()` each issued their GATT operation twice, and the second was refused *because the first was
  still in flight*. One operation per call now, retried through the handler, and every read carries a
  watchdog.
- **And the one that made the working direction alternate:** pairing writes a classic `[LinkKey]`
  beside the LE keys (cross-transport key derivation), after which `Device1.Connect()` dials BR/EDR —
  which carries no GATT. Linux cannot demand LE without experimental `bluetoothd` interfaces; Android
  always passes `TRANSPORT_LE`. So **the roles are negotiated instead of following send/receive**: the
  desktop offers itself as advertiser first in both directions, the phone offers both roles and takes
  the connecting one when it makes contact first, and both the OS exchange and the credential exchange
  follow the negotiated role rather than the transfer direction.
- The desktop reports whether its advertisement actually took an advertising slot, re-registers it if
  BlueZ retires it, and keeps the registration alive for the whole 60-second grace period.
- `all_properties()` on a service or characteristic no longer fails a transfer: BlueZ does not always
  publish MTU, and a debug print must not be fatal.

### Being able to see it happen

- `utils::with_progress` ticks every wait with the seconds counted off, and the Android side has its
  twin, so a Bluetooth step that takes half a minute says so second by second instead of looking hung.
- **The phone writes its transcript** to `Android/data/shiroikuma.mahojutan/files/logs/transcript.log`.
  EMUI drops `Log.i` from third-party apps, so this is the only way to read the phone's half of a
  failed handshake. The scan records every device it hears there, once each.
- Another program's Bluetooth discovery is **named** when one is running: a classic inquiry loop owns
  the radio 10.24 seconds at a time, back to back, and no LE connection can be established under it.
  KDE Connect's was costing about 60 seconds a transfer.

### The send row

- The **Send Folder** tick box is gone from the desktop. Both apps' send row now carries two buttons —
  **Files to send** and **Directory to send** — so the choice is made by pressing the thing you want
  rather than by remembering to tick a box first, and the phone gains folder sending, which it never had.
- The UI page's *start* element dresses all three labels (start, files, directory) together.

### Progress bars

- Both apps draw the desktop's shape: a bordered empty box that fills, rather than a bare line.
- **Thickness is settable** — a slider under *Progress bar* on the UI page, applied to both bars on
  Android and to the desktop's, so it can be a hairline or a slab.

## 10.0.3+013 — 2026-08-08

Bluetooth becomes usable in Shared Network mode — and, along the way, usable at all: the handshake
that took a minute and a half now takes a second, and it stopped destroying pairings to get there.

### Bluetooth carries the password in Shared Network mode
- **The switch is live in both connection modes**, on both apps, and is the toggle it always looked
  like: *use Bluetooth*, or *scan the QR code / type the password*. Upstream greys it out outside
  hotspot mode, because BLE is only used there to negotiate hotspot credentials.
- Who owns the password does not change. The **receiver generates it** either way — the same side
  that would otherwise display it — and hands it over the BLE link instead of putting it on screen.
  The SSID still travels, derived from the password as everywhere else, and is simply unused.
- One rule decides which side supplies the credentials, `we_supply_credentials()` in `core`, read by
  both BLE roles and all three platform implementations: whoever hosts the hotspot in hotspot mode,
  the receiver in shared network mode.
- The switch belongs to you now: changing connection mode never flips it, and the choice survives a
  restart (localStorage on the desktop, the fork's settings store on Android). Only an unavailable
  radio overrides it, and that disables the switch rather than pretending it is off.
- **A line under the switch says what will happen**: with Bluetooth off, that the receiving device
  will show a QR code and password when the transfer starts and the sending device will scan or type
  it — worded for whichever side you are. Themeable like everything else, from the new *Line under
  the Bluetooth switch* element. Portrait only on Android; the landscape layout has no room under
  the switch.

### Discovery: from a minute and a half to milliseconds
- **The scan waited on BlueZ events.** `DeviceAdded` fires for a device BlueZ has never seen; for one
  it already knows — a bonded phone — the only thing that can wake the loop is a property change, and
  a bonded peer's UUID list never changes, so what it was really waiting for was an RSSI update on
  BlueZ's own schedule. It now sweeps the adapter's device list every second as well.
- **Both paths require a live signal.** An RSSI means BlueZ is hearing that device now, so a bonded
  peer's stale cache entry — which carries our service UUID from the last transfer — can no longer be
  mistaken for a peer that is on the air. Chasing one cost 22 seconds a round, twice per attempt.
- **The paired-device probe left the scan loop.** It used to be awaited inline, aimed at every paired
  device BlueZ knew of, in range or not: a switched-off headset spent 15 seconds timing out on the LE
  link socket and another 47 in BlueZ's connect, and for that whole minute neither discovery events
  nor the sweep could be processed. It now runs as its own task, only for devices being heard, capped
  at 20 seconds, and reports back over a channel.
- A paired device written off by one failed probe is retried after 30 seconds instead of never.

### Pairing stops breaking itself
- **The retry ladder no longer removes the pairing.** Its second rung used to unpair "and pair
  again" — the one-sided unpairing the fork's own field guide forbids. Measured: it deleted a bond
  that had worked half an hour earlier, and the next round's fresh pairing request reached a phone
  that still held its half, which dropped its bond and reported the pairing as failed. It now says
  what to do if failures persist — remove the pairing on *both* devices — and leaves the bond alone.
- A connect that hits our timeout is cancelled before the retry, so the retry stops coming straight
  back with `Operation already in progress` and wasting its turn.
- `ensure_le_link`'s socket timeout is 5 seconds rather than 15. It is a best-effort nudge toward the
  LE bearer and the code carries on regardless; when the radio is busy it can only ever time out.
- The connect itself is three 15-second attempts instead of one open-ended call that BlueZ abandons
  after 44 seconds in a single silent block.
- The log records which answer the passkey dialog was given, so a peer's refusal can be told apart
  from a dialog dismissed on this side.

### Nothing waits in silence
- `utils::with_progress` ticks every three seconds with the elapsed time through every wait that used
  to be quiet: the LE pairing socket, the connect, the GATT service read, the probe, and each wait
  for the peer's writes. Covered by a unit test on virtual time.
- The scan's own five-second round now reaches the app — "Still looking for the other device over
  Bluetooth... (15s, 7 devices in range)" — and it announces the peer's address when it finds it.
- Android has the same ticker while advertising, scanning, connecting, and waiting for the password,
  stopping the moment the peer touches one of our characteristics.
- Both sides say, once, why nothing may be happening yet: that the other device has to have started
  its transfer too.
- **A discovery held by another program on the computer is called out by name at the start.** It owns
  the radio — a classic-Bluetooth inquiry runs 10.24 seconds at a time, back to back, and an LE
  connection cannot be established under it — and it is not something this app can stop.

### Android: back on the air after a failed contact
- The sending phone comes off the air at the peer's first read or write, which with MITM-encrypted
  characteristics is exactly the access that triggers pairing and can fail. Nothing put it back: it
  sat with a live GATT server, an open transfer and an empty advertisement list while the other
  device rescanned for something that no longer existed. It now re-advertises when the peer
  disconnects before the exchange is done, and says so.
- The GATT callbacks' narration follows the connection mode: no more "it is setting up its hotspot"
  while waiting for a password that arrives over Bluetooth.

### The password dialog wears the fork's dress
- Upstream's dialog card was hardcoded white, so the fork's yellow text sat on white, with Bootstrap
  grey/green buttons. It is now the same black card, 2 px yellow border and 16 px radius as the
  Export/Import dialogs, with ArcaneChat pills — including the focus state, the caret and the network
  interface dropdown's arrow, all of which Bootstrap repaints on its own.
- It is customizable: a new **Password dialog** section on the UI page covers the question text, the
  password box, the buttons and the card's own background and border. The old *Password box* element
  moved into it, keeping its stored keys, so an existing backup still applies.

### Cancelling says so
- Android resets the per-file progress bar on cancel — its two neighbours were being cleared and it
  was not, so it stayed frozen at whatever fraction it had reached — and writes "Transfer cancelled."
  to the log, from the Cancel button rather than from the teardown every finished transfer passes
  through.

### Packaging
- `tokio`'s `test-util` feature as a dev-dependency of `core`, so tests can assert on ten seconds of
  waiting without waiting ten seconds.

## 10.0.3+005 — 2026-08-06

The first pass over v10's new surfaces: the controls upstream added are now in the fork's colours,
shared network is the default, and getting a password from one device to the other takes a glance
rather than a dialog.

### The connection-type row is themed
- **"Select connection type", "Hotspot" and "Shared Network" were still stock.** They arrived with
  v10 and the fork's Appearance layer had never been told about them, so on a yellow-on-black screen
  the label came out white and the selected button Material purple. All three are registered now, so
  they also show up in the 白い熊 魔法絨毯 UI page like everything else: the buttons under
  **Main page** with their own selected/unselected fill and text colours, border colour and
  border-width / corner-radius sliders, the label under **Step instructions**. Nothing new had to be
  styled — the fork's existing toggle default is yellow-on-black with a yellow border, inverting to
  black-on-yellow when selected, which is exactly the intended look.
- The desktop's connection row had the same three unthemed elements and gets the same treatment.
- Fixed on the desktop while there: `modeInstruction.text` still defaulted to v9's "Select Mode" and
  was overwriting v10's "Select File Mode" at runtime — ambiguous now that there are two mode rows.

### Shared Network is the default mode
- Hotspot mode turns the laptop's WiFi card into an access point and takes the phone off the network
  to join it, so both devices lose their connection for the duration. Shared network leaves both
  where they are. **The Bluetooth switch therefore starts disabled**: BLE exists only to negotiate
  hotspot credentials, and every platform greys it out in this mode. Switching to Hotspot re-enables
  it.
- On the desktop the default is set in markup and fires no change event, so the Bluetooth switch is
  brought in line once on a fresh load; without that it stayed enabled in a mode that never uses it.

### A shared network transfer died the moment it found its peer
- **`Transfer error: lateinit property peer has not been initialized`**, immediately after
  `Discovered peer at …`. `startTCP()` began by asking `isHosting()` which end it was, only to log
  "Listening on port …" or "Connecting to …" — fork code from the talkative-log work, written when
  hotspot was the only mode. `isHosting()` reads `peer`, which is set from the peer-OS buttons, and
  shared network mode hides those, so the read threw and ended the transfer. The announcement is
  scoped to hotspot mode now; shared network already names both ends for itself.
- `isHosting()` returns false for an unset peer instead of throwing, so a single unguarded call can
  never take a transfer down this way again.

### Passing the password over
- **The receiver prints the password under its own QR code** and no longer opens a modal to say it.
  Both ways of passing it over are on screen at once, with nothing to dismiss first. The caption is
  drawn into the bitmap rather than added to the layout, because the QR takes over the logo's
  ImageView and the *白い熊 魔法絨毯 UI* button sits directly beneath it; it lies on the quiet zone's
  white and never overlaps a module, so the code scans exactly as before.
- **The sender gets one dialog that scans and types at once.** The camera preview is embedded above
  the password field, in the fork's own black-and-yellow chrome, instead of zxing's full-screen
  capture activity — which had to be backed out of before the keyboard could be reached. A scan
  fills the field and starts the transfer; typing and OK does the same.
- Embedding the preview means requesting `CAMERA` ourselves, which the full-screen activity used to
  do. Declined, or on a device without a camera, the dialog is simply the typing dialog and the hint
  says so — the transfer is not cancelled. The camera is released in `onPause` and on every path out
  of the dialog.
- **The shared-network QR was being tinted yellow.** That ImageView normally holds the fork's logo,
  which is tinted, and the colour filter outlives the drawable — the hotspot path cleared it, the
  shared network path never did. It was rendering yellow-on-black and probably would not scan at
  all, which is a good reason scanning had not been the obvious route before now.

## 10.0.3+001 — 2026-08-06

Rebased onto upstream **Flying Carpet 10.0.3** (113 commits since 9.0.10). Upstream's v10 is a
breaking release, and it reworked several of the areas this fork had been patching, so this entry
records what the fork now adds, what it handed back, and what changed underneath.

### Upstream v10, in brief — read this before transferring
- **The wire protocol is now Noise** (`Noise_NNpsk0_25519_ChaChaPoly_SHA256`), replacing the
  per-chunk AES-256-GCM. The PSK is PBKDF2-HMAC-SHA256 over the password at 600 000 iterations, and
  the plaintext version/mode preamble is bound into the Noise prologue. **A v10 device refuses a v9
  peer**, with a version-mismatch message rather than a failure — update every device you transfer
  between.
- **Shared Network mode**: when both devices are already on the same network (WiFi *or* wired), no
  hotspot is created. The receiver mints a one-time password, shows it with a QR code, and the two
  find each other over authenticated UDP discovery. Bluetooth is deliberately not used in this mode.
- Passwords are single-use and CSPRNG-generated, never chosen and never remembered; the receiver is
  always the TCP server and Noise responder in both modes.
- Android now targets SDK 37 and requests `ACCESS_LOCAL_NETWORK` (Android 17 blocks local-network
  traffic by default at that target); the toolchain moved to Gradle 9.6.1 and AGP 9.3.1.

### Bluetooth — the fork's Linux layer handed back to upstream
- **Bonds are no longer cleared after a transfer** (`CLEAR_BOND_AFTER_TRANSFER = false`). Against v9
  this fork removed the pairing on *both* sides, because a bonded peer was unfindable from Linux —
  BlueZ stops announcing a paired device, and its identity record does not carry our service UUID.
  Upstream v10 settled that the other way: it never removes a bond on cleanup, since a one-sided
  removal leaves the peer holding keys the other end has forgotten, and it fixed the discovery half
  properly by verifying the service over a connection instead of trusting the cached UUID list.
  Keeping the fork's behaviour on one side only would have recreated exactly the asymmetry v10
  removed, so it is off, and the two sides agree again.
- **The fork's Linux BLE work is dropped in favour of upstream's**: the candidate scan-and-reject
  loop, the bounded per-candidate attempt, the LE-only discovery, and the bond clearing. Upstream's
  replacement forces the LE bearer for bonded peers, invalidates stale GATT caches, disconnects on
  every exit path, and is documented in `docs/bluetooth-field-guide.md`.
- Also dropped as redundant: starting the hotspot during the handshake (`hotspot_is_up`), the fork's
  stale-hotspot sweep (upstream has `cleanup_stale_connections`, filtered by connection type), and
  the Linux BLE logging, which upstream did itself.

### Bluetooth — what the fork still carries
- **The advertised device name is measured in UTF-8 bytes, not `String.length`.** `白い熊` is 3
  UTF-16 units and 9 bytes; the extra byte overflows the 31-byte advertisement and the controller
  rejects the whole packet, which EMUI surfaces as advertise error 18 (HCI 0x12, invalid parameters)
  and which looks from the other device like nothing is there at all.
- **The GATT server stays on the air** until something reads or writes one of *our* characteristics,
  instead of stopping on any incoming LE connection — on EMUI a watch or earbuds connecting was
  enough to take the sender off the air seconds after it started advertising.
- **A refused connection is retried**: GATT status 133 on a first `connectGatt()` is common and
  usually transient, so it is retried (3 attempts, 800 ms apart) rather than ending the transfer in
  silence.
- **A read that fails with insufficient authentication or encryption is not a failure** — it is the
  expected answer to the first read of an `ENCRYPTED_MITM` characteristic, so it waits for the bond
  and asks again once the stack reports `BOND_BONDED`. The pending read is cleared once it lands, so
  a later bond cannot re-issue a read that has already been answered.
- Joining the peer's hotspot is retried up to four times, since the system picker gives up after a
  single empty scan.

### Location — still nothing to do with where you are
- `BLUETOOTH_SCAN` keeps its `neverForLocation` disavowal, `ACCESS_FINE_LOCATION` and
  `ACCESS_COARSE_LOCATION` stay capped at `maxSdkVersion="32"`, and the Location gate still explains
  itself on older Androids instead of scanning into silence. Upstream's new `ACCESS_LOCAL_NETWORK`
  declaration is kept alongside them, ungated, as SDK 37 requires.

### Fork features carried forward unchanged
- The yellow-on-black theme and the *白い熊 魔法絨毯 UI* page on both apps; Export / Import as one
  timestamped `.zip` with per-category selection and merging import; the token-gated automation
  export; external font support; the traced-carpet icon set; the share-sheet target; one-tap receive
  into the last directory; `autoconnect no` on both nmcli profiles so a hotspot profile can never
  outlive the app.
- **The two-bar transfer readout** is re-plumbed onto v10's signatures: `send_file`/`receive_file`
  are now generic over the stream and carry the peer-relative name, so `Totals` threads through
  those instead of the old key-and-prefix arguments.

### Packaging
- Versions re-derived: `releaseVersionName` 10.0.3, `upstreamVersionCode` 24, `buildNumber` reset to
  1 — `versionCode` 240001, both artifacts `10.0.3+001`. At this release the upstream sources
  disagree (the tag reads 10.0.3, the desktop crates still read 10.0.1); the tag is the release, and
  using it keeps one version string across the APK and the `.deb`.
- `archivesBaseName` moved to the `base { archivesName }` extension — AGP 9 removed it from
  `defaultConfig`, and the build failed outright on the old form.
- Upstream's `rpm` bundle target inherits the fork's desktop template, so it is rebranded too.

### Fixes found while rebasing
- `MainActivity` had two `onResume` overrides after the replay — the fork's appearance pass and
  upstream's Bluetooth-permission recovery — which is a compile error; they are now one.
- `stopAdvertisingForPeer()` null-checks the adapter, which can vanish if Bluetooth is switched off
  mid-flight.
- Both test `UI` implementations gained the fork's two extra trait methods and the transfer test
  threads a `Totals`, so upstream's cross-platform Noise and discovery known-answer vectors still
  run: 29 core tests pass.

## 9.0.10+071 — 2026-08-04

Built on upstream **Flying Carpet 9.0.10**. With `+070` the receiver found the peer with Location
off and a transfer completed at 84.88 mbps — and then a later attempt stopped one step further
along, having found the device and stopped scanning.

### Bluetooth — a refused connection is now retried
- **GATT status 133 ended the transfer silently.** The receiver's log read `Called connectGatt()`,
  then `onClientConnectionState() - status=133 connected=false`, then nothing. 133 is Android's
  catch-all GATT error and it lands on a first connect often enough not to mean much — typically
  when the connect goes out in the same breath as stopping the scan, before the controller has
  finished with the radio. The next attempt usually lands.
- **There was no next attempt.** `onConnectionStateChange()` looked only at whether the new state
  was `CONNECTED`; the other branch wrote one line to logcat, ignored `status` entirely and
  returned. Scanning had already been switched off by that point, so nothing was left that could
  move: the app sat on “Stopped scanning” while the sender went on advertising — it only comes off
  the air once a peer touches one of its characteristics.
- **A failed connect is now told apart from an ordinary disconnect.** `bluetoothGatt` is set only
  on `CONNECTED` and cleared by `closeGatt()`, so a disconnect with it still null and a non-zero
  status means we never got in. On that the client is closed and the connection asked for again
  after 800 ms, up to three times, each attempt named in the log.
- **A transfer that cannot start no longer looks busy for ever.** When the retries are exhausted
  the error is named and the transfer reset, so the UI unlocks and the button can be pressed again.
  This deliberately avoids `bluetoothFailed()`, which switches the Bluetooth toggle off — the right
  answer when Bluetooth itself will not work, the wrong one when a single connection attempt did
  not land.

## 9.0.10+070 — 2026-08-04

Built on upstream **Flying Carpet 9.0.10**. A send from the Huawei Mate XT to a Samsung phone left
the receiver sitting on “Scanning for Bluetooth peripherals…” indefinitely. The sender was
advertising correctly throughout — a scan from the desktop's own Bluetooth found it at −58 dBm,
service UUID and all — and the receiver's scan filter was registered with the framework. It had
simply been handed nothing since the moment it started.

### Bluetooth — scanning with the Location switch off
- **Android withholds every BLE scan result while the device's master Location toggle is off.**
  There is no error: `startScan()` returns success, `onScanFailed()` is never called, and results
  simply never arrive — indistinguishable from “the other device is not there”. Granting the app
  `ACCESS_FINE_LOCATION` does *not* turn that toggle on; the permission and the switch are
  different things, and the permission prompt appearing at startup makes it look as though the
  requirement has been met.
- **The guard for this existed but the receive path skipped it.** `locationEnabledForScanning()`
  was written for exactly this failure — log line, dialog and an “Open settings” button — and wired
  into `beginTransferWithSelection()`, which covers the share-intent and one-tap-last-folder
  routes. The folder picker's callback carried a *copy* of that function's body minus the check,
  and picking the destination folder is how a receive normally starts, so the one entry point that
  actually scans was the one entry point without the guard. It now calls
  `beginTransferWithSelection()` like every other route.
- **`BLUETOOTH_SCAN` is now declared `neverForLocation`** — the assertion that a scan result is
  never used to derive the phone's physical location, which takes scan results out from under the
  Location toggle entirely on Android 12 and up. The documented cost is that some beacon formats
  are filtered from results; the app looks for a plain 128-bit service UUID, which is not one of
  them.
- **Location permission is gone above Android 12L.** It was only ever wanted for WiFi here, and
  `startLocalOnlyHotspot()` takes `NEARBY_WIFI_DEVICES` instead from API 33 — so
  `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` now carry `maxSdkVersion="32"`, and the app
  asks for no location permission at all on a modern phone.
- **`NEARBY_WIFI_DEVICES` is requested at startup.** It was declared in the manifest but never
  requested, so it sat ungranted and `startHotspot()` would have prompted for it mid-transfer,
  after the Bluetooth handshake was already under way. It now joins the other permissions at
  launch.
- **The Location dialog is scoped to Android 11 and below**, where the toggle genuinely still
  governs scan results; above that it would have blocked transfers that work. When Location happens
  to be off there, one line in the log says it is not needed — so if a vendor build ever ignored
  the disavowal, the symptom arrives with its own explanation instead of as silence.

## 9.0.10+067 — 2026-08-04

Built on upstream **Flying Carpet 9.0.10**. Android-to-Android transfers now complete: the
Bluetooth handshake between two phones used to stall with both sides sitting on “Bluetooth
connection released”, and every fault behind it failed in silence. Six builds of diagnosis
(`+061`…`+067`), each of which is below.

### Bluetooth — the handshake between two Android phones
- **The central opened a second GATT client.** The scan callback was changed to call
  `connectGatt()` directly, but the bond receiver's own `connectGatt()` — left over from when the
  scan callback only called `createBond()` — was never removed, so both fired. `bluetoothGatt` was
  then set by whichever connection changed state last and the characteristics by whichever
  discovered services last; when those were different instances, `readCharacteristic()` could not
  find the characteristic in its own handle map, returned `false`, and never called back. The
  handshake stopped there with nothing in the log for 26 seconds until the link timed out. The bond
  handler now resumes the pending read on the connection it already has.
- **A second GATT *server* could be opened**, putting two copies of the service in the GATT
  database while `sendResponse()` only ever answers through the current one — so a read landing on
  the orphaned copy got no reply at all. The server is now closed before another is opened.
- **`MainActivity` is `singleTask`.** Without a launch mode, a share from a file manager started a
  second Activity instance, with its own `ViewModel`, its own `Bluetooth` object and therefore its
  own `openGattServer()` — the actual source of the second server. The existing `onNewIntent()`
  handler was written for exactly this and could never fire.
- **`readCharacteristic()` and `writeCharacteristic()` had their results discarded.** Both refuse
  requests by returning a failure and never calling back, so an unchecked call stalled the
  handshake in total silence. Both are now checked, retried once, and reported. Writing our OS back
  is the step that triggers `connectToPeer()`, so a lost write stranded both sides.
- **`onCharacteristicRead()` ignored `status`.** A failed read still delivers a value — an empty
  one — so a failure was passed on as though the peer ran an OS called `""`. Insufficient
  authentication/encryption is the *expected* first answer for the `ENCRYPTED_MITM`
  characteristics: it now waits for the bond and asks again.
- **GATT clients are `close()`d, not merely dropped.** Dropping the reference leaks the client
  interface registration; ours stayed registered long after a transfer ended.
- **The bond receiver registers once**, against the application rather than the Activity, since it
  belongs to the ViewModel and outlives any one Activity instance.
- **Pairing is announced once.** The stack emits `BOND_BONDING` twice for a single pairing; echoing
  every transition made the log read as though the phones had paired two separate times.
- **Our own `clearBond()` is no longer reported as a failure.** The `BOND_NONE` raised by the
  deliberate post-transfer bond removal was announced as “Pairing did not complete” one line after
  “Cleared pairing with peer” had reported the same event as a success.

### Transfer — hotspot and teardown
- **The one-tap “receive in the last folder” button never armed the transfer.** The start button
  sets `transferIsRunning` and the share-target path sets it; the fork's own one-tap button set the
  directory and mode and went. The hotspot's `onStarted` callback reads that flag as “the user
  cancelled”, so every one-tap receive handed the access point back 110 ms after the framework
  granted it — through the one branch that returned without printing anything. It now arms the
  transfer and locks orientation exactly as the start button does, and that branch says what it is
  doing.
- **`transferFinished` was a one-way latch.** `finishTransfer` posted `true` and nothing ever posted
  `false`; LiveData is sticky, so every observer registered afterwards was immediately handed
  `true` — and the Activity re-registers on each recreation, which a fold or a permission dialog is
  enough to cause. That redelivery called `cleanUpTransfer()` in the middle of the *next* transfer.
- **The joining phone never got its WiFi back.** Nothing ever called
  `unregisterNetworkCallback()`. While a `WifiNetworkSpecifier` request is registered the framework
  deliberately holds the device on that network, so the sender stayed on the peer's hotspot after
  the transfer instead of returning to its own WiFi. The retry path made it worse, building another
  callback and registering another request without releasing the last — leaking one per attempt for
  the life of the process, against a platform ceiling of about a hundred. The callback is now kept
  and released, before each retry and at the end of every transfer once the sockets are closed.
- **The one-tap receive button stopped disappearing after a completed transfer.** `toggleUI()`
  refreshed it first, but that decides visibility partly from the start button's, which `toggleUI()`
  only updates ten lines later — so it read the value left over from the transfer that had just
  ended.

### Diagnostics
- **The on-screen log is mirrored to logcat** (tag `FlyingCarpet`). The sending side says everything
  interesting through `outputText`, and with it going only to a `LiveData`, half of a stalled
  handshake could only be read off a photograph of the screen. This is what made the remaining
  faults findable.

## 9.0.10+052 — 2026-08-03

Built on upstream **Flying Carpet 9.0.10**. Bluetooth transfers between the Android app and the
Linux desktop app now work end to end, and a transfer tells you what it is doing while it runs.

### Bluetooth — Android
- Advertising failed outright with EMUI error 18 (HCI `0x12`, invalid command parameters). The
  advertisement included the adapter name, guarded by `name.length <= 8`, which counts UTF-16 units:
  “白い熊” is 3 of those but **9 UTF-8 bytes**, overflowing the 31-byte packet by one. Measured in
  bytes now, and the log says when the name is dropped.
- The GATT server stopped advertising on *any* incoming LE connection. On EMUI that callback fires
  for links unrelated to this app — a watch, earbuds, a system service — taking the sender off the
  air seconds after it started. It now stops only once something reads or writes one of our own
  characteristics, which only the real peer does.
- Advertise and scan failures are reported by name instead of a bare integer, and say what to do
  next rather than silently ending the transfer.
- The hotspot join is retried automatically: the system network picker gives up after one empty
  scan, which is the “no device found, hit retry” everyone runs into. A WiFi scan is also requested
  before the network request, so the framework has fresh results to match against.
- The pairing is cleared on both sides after a transfer, in step with the desktop.

### Bluetooth — Linux desktop
- `scan()` returned the first device BlueZ announced, including devices it merely knows about — a
  paired headset in the room was enough to end a transfer. It now requires our service UUID, prefers
  whatever is actually on the air (by RSSI), and remembers what it has rejected.
- A wrong candidate is no longer fatal: each gets a bounded attempt covering both the characteristic
  lookup and the handshake, generous enough for a passkey to be typed on both devices.
- Discovery is LE-only. With `Auto`, BlueZ merges the peer's BR/EDR record into the same device and
  `Connect()` brings up classic profiles instead of an ATT link, after which every read fails with
  “Not connected”.
- Reading a characteristic's properties that early returns “No such property 'MTU'” — a diagnostic
  print that was aborting the whole handshake. Diagnostics can no longer fail a transfer.
- The device is removed after each transfer, so every transfer pairs afresh. Reusing the bond was
  tried twice and cannot work: BlueZ stops announcing a paired peer during discovery, and its
  identity record does not carry our service UUID, so a bonded peer is unfindable.
- The hotspot is brought up **during** the handshake, before the peer is told the credentials, so it
  is beaconing by the time the peer looks. It used to be created after the handshake returned,
  leaving the peer scanning for an SSID that did not exist yet.

### Transfer progress — both apps
- A readout above the bar: bytes sent of total, current speed, and ETA.
- A **second bar and second line for the whole transfer**, so multi-file transfers show overall
  position instead of restarting at zero for every file. Shown only when there is more than one file.
- Sending is byte-exact (all sizes known up front); receiving is weighted by file count and reports
  bytes received, because the wire protocol carries filename + size per file and a grand total would
  break compatibility with the other platforms.
- Redraws throttled to 4 Hz.
- The desktop cleared neither line at the end of a transfer, leaving stale figures on screen.

### Receiving directory — both apps
- A second button beside *Select directory* reads **Receive in “~/tmp”** and starts listening in the
  directory picked last time, with no dialog. Android persists the tree Uri with a persistable grant
  (without which it would be a dead link after a restart); the desktop stores the path and
  abbreviates `$HOME` to `~`.
- “Select Folder” is now “Select directory”, in normal capitalization — Android was shouting it via
  Material's default `allCaps` — and the desktop button no longer spans the full width.

### UI & wording
- The *Customize UI* pill is **白い熊 魔法絨毯 UI** on both apps.
- The desktop page uses the same Kanji logo as Android instead of the stock Flying Carpet icon.
- “Device disconnected” is now “Bluetooth connection released”: it is the normal handover to WiFi,
  and it read like a failure.

### Packaging
- The shared build counter is **zero-padded to three digits** (`+052`, never `+52`) in the
  versionName, both artifact filenames, and the release tag, so builds sort in build order. The
  `versionCode` keeps the plain integer. Builds up to `+25` predate the rule and keep their names.

## 9.0.10+24 — 2026-07-25

Built on upstream **Flying Carpet 9.0.10**. This release gives both apps a real backup surface and
brings their settings pages to one shared house style.

**Artifacts**

- Android: `shiroikuma-mahojutan_9.0.10+24_arm64-v8a.apk` (app id `shiroikuma.mahojutan`,
  versionCode `210024`, signed with the fork keystore, universal — the app has no native code).
- Linux desktop: `shiroikuma-mahojutan_9.0.10+24_amd64.deb` (dpkg package and binary
  `shiroikuma-mahojutan`).

### Major features

- **Export / Import, on both apps** — the first section of the UI page. A settable backup folder,
  the newest backup in it reported whenever the page or the panel opens, per-category checkboxes
  under a *Select all*, and a button bar with *Cancel* alone on the left and *Import* / *Export*
  grouped on the right, all as round pills.
- **One archive per export** — a single timestamped
  `shiroikuma-mahojutan_<yyyy-MM-dd_HH-mm-ss>.zip` holding a `manifest.json` plus one entry per
  category. Nothing is written beside it and nothing is split across files.
- **Three independently selectable categories** — the main screen's appearance, the UI page's own
  appearance, and the imported font files (the real `.ttf`/`.otf` bytes, not just their names).
- **Import merges per key** rather than replacing wholesale, so restoring a backup never destroys
  settings it did not cover, and re-importing the same file is idempotent. Categories the archive
  does not carry are skipped silently.
- **Cross-platform guard** — both apps write the same file name, so the manifest records which one
  produced the archive and an import of the other kind is refused with a message instead of
  corrupting settings (an Android colour is an ARGB integer, a desktop one is `#rrggbb`).
- **Automation export (Android)** — the sister-app state-export contract, so an external automation
  app can back this one up headlessly: `EXPORT_STATE` and `LIST_CATEGORIES` intents, gated by a
  master switch that defaults to **off** and a token that must also match. The reply is a fresh
  broadcast carrying the absolute path, the real byte count, a human-readable size and the category
  count; failures reply with a specific reason (`automation disabled`, `bad token`, `no-directory`,
  `no-storage-access`, `unknown category in items: …`). Progress broadcasts carry real counts and a
  unit, never a percentage, throttled to one per 500 ms, with the final one always sent. The export
  runs off the main thread under `goAsync()`, and exactly one terminal reply is ever sent.
- **The token never travels** — it lives in its own preferences file, which the backup engine does
  not read, so it cannot end up inside an archive. It is 24 `SecureRandom` bytes, generated on first
  read, compared in constant time, shown abbreviated, copied whole on tap, and regenerable.

### UI and theming

- Both settings pages are restyled to one house look: a full-width hairline marking the boundary
  between top-level sections, a **text-width** underline under every heading rather than a
  full-width rule, and a fixed indentation ladder — section, element, control — replacing the
  earlier very deep single indent.
- The backup folder is shown in **red** everywhere it is unset: the UI page's summary line, the
  panel's status line, and the folder box's own border.
- Export and import finish in a black, yellow-bordered dialog. Acknowledging a **successful** one
  closes the whole chain — the dialog, the panel beneath it, and the UI page — while a failure
  closes only the dialog, leaving the panel open so the problem can be fixed on the spot. The import
  dialog additionally offers *Restart now*.
- Folder entry, the folder browser and the backup chooser are all fork-drawn black-and-yellow
  surfaces rather than platform-default dialogs.

### Desktop app

- The backup engine runs in the frontend, because the desktop settings live in `localStorage` where
  the Rust side cannot see them; Rust supplies only what a webview cannot do — read a file, write a
  file, list a folder, restart the app.
- Archive payloads cross the IPC bridge base64-encoded instead of as a JSON array of numbers, with a
  small hand-written codec on the Rust side, so no new crate is pulled in for it.
- The ZIP is written and read directly (stored entries, own CRC-32), again with no added dependency.

### Fixes and behaviour

- The desktop QR code is drawn inside a yellow quiet zone with yellow light modules, so it is
  black-on-yellow with the 4-module margin the format requires — previously it was drawn straight
  onto the black window with no quiet zone at all. The container is reset when the logo returns.

### Packaging

- Every delivered build now ships **both** artifacts for the same `+N`; the two build skills each
  finish by running the other, which is what earlier gaps in the `.deb` and APK lines came from.

## 9.0.10+20 — 2026-07-23

Built on upstream **Flying Carpet 9.0.10**. This release adds the desktop app to the fork: it is now
rebranded and themed just like the Android app, and ships as an amd64 `.deb`.

**Artifacts**

- Android: `shiroikuma-mahojutan_9.0.10+20_arm64-v8a.apk` (app id `shiroikuma.mahojutan`,
  versionCode `210020`, signed with the fork keystore, universal — the app has no native code).
- Linux desktop: `shiroikuma-mahojutan_9.0.10+20_amd64.deb` (dpkg package and binary
  `shiroikuma-mahojutan`, first build of the desktop line — same `+N` as the APK, from the shared
  build counter).

### Major features

- **Customize UI page** — an in-app settings screen (opened from the *Customize UI* button under the
  logo) that restyles every surface of the app: per-element label text, text colour, font family,
  font style and text size, each with a live preview.
- **Per-element colours and geometry** — every toggle button (Send, Receive, and the Android / iOS /
  Linux / macOS / Windows peer buttons) has its own selected and unselected fill colour, selected and
  unselected text colour, border colour, border-width slider and corner-radius slider, configured in
  that button's own block. The Select Files button, Cancel button, output log box, Send Folder
  checkbox, Bluetooth switch, progress bar, About dialog and window background are configurable the
  same way.
- **External fonts** — every font dropdown ends with *Add external font…*, which copies a picked
  `.ttf`/`.otf` into app storage and then offers it, rendered in its own glyphs, in every font menu.
- **Desktop app forked and shipped** — the Tauri/Rust Linux app is rebranded and carries a port of
  the same theme and Customize UI engine, delivered as an amd64 `.deb`.

### UI and theming

- Yellow-on-black defaults everywhere: yellow text, yellow 1 dp borders, black backgrounds, 10 dp
  rounded corners — overridable per property, with border width and corner radius as sliders that
  start at zero, so a border can be removed entirely.
- Settings distinguish "unset → fork default" from an explicit `0`, so a fresh install is fully
  themed rather than half-styled.
- The settings page is organised into logical sections (Main page, Title bar, Step instructions, Peer
  OS buttons, Send Folder checkbox, Cancel button, Transfer output, Window, About page, and the
  settings page itself), folding each element's text, colours and borders into one block.
- The settings page is itself themeable and uses a yellow-on-black dark theme so its native controls
  stay legible; Done / Reset / Apply are styled buttons and are configurable too.
- Per-group *Reset to default* buttons throughout, plus a global *Reset all to defaults*.
- The About dialog is themeable (background, title, body) and defaults to yellow on black.
- The app logo is tinted with a luminance-preserving colorize, which keeps the carpet's "FC" line
  detail visible instead of flattening it into a solid shape; QR codes are never tinted so they stay
  scannable.
- The main title reads 白い熊 魔法絨毯, and the version label shows the full fork version
  (e.g. `9.0.10+20`) with no "Version" prefix.
- *Customize UI* is a button under the logo, right-justified, in both orientations; landscape moves
  the version and About links onto the top row.
- Deeper indentation on the settings page (controls at 144 dp, sub-items at 72 dp) for scannability.
- Settings persist in `SharedPreferences` (store `shiroikuma_ui`) and are applied in
  `MainActivity.onResume`.

### Desktop app (Linux)

- dpkg package and `/usr/bin` binary renamed to `shiroikuma-mahojutan`; installs side-by-side with the
  official desktop build.
- Launcher entry, window title and in-app heading all read 白い熊 魔法絨毯, via a dedicated
  `.desktop` template wired in through `bundle.linux.deb.desktopTemplate`.
- Full icon set regenerated from the fork's yellow-traced carpet.
- Yellow-on-black theme and the Customize UI page ported from the Android engine, with the same
  catalog, the same "unset inherits the fork default" semantics, and live application; settings
  persist in `localStorage` under `shiroikuma_ui`.
- External fonts supported on the desktop too, stored with the app and registered as web fonts.
- The About box moves from a native alert to a themeable in-page dialog; the version label reads the
  fork version straight from the app.
- Build: `cargo tauri build --bundles deb` from the repo root produces the `.deb`; its filename, dpkg
  `Version:` field and in-app version label all come from one value in `tauri.conf.json`.

### Icon and branding

- Custom launcher icon: the 「魔法」 kanji on a traced flying carpet, yellow on black, replacing the
  stock logo and the stock green-Android legacy placeholder.
- Regenerated across all densities: adaptive-icon foreground, legacy `ic_launcher`, round mask, and
  the store asset; a dedicated black adaptive background is used so the night-theme asset stays
  untouched.
- Matching yellow-traced icon set for the desktop app.
- Launcher label 白い熊 魔法絨毯.

### Packaging and versioning

- `applicationId shiroikuma.mahojutan` while the code namespace stays `dev.spiegl.flyingcarpet`, so
  the fork installs alongside the official app with no source edits.
- Fork versioning: `versionName = "<release>+<buildNumber>"`, where the release tracks the upstream
  `v*` tag rather than the value upstream leaves in the Android `build.gradle` (which lagged at
  `9.0.8` at the `v9.0.10` release); `versionCode = <upstream Android versionCode> * 10000 +
  <buildNumber>`, keeping sideloaded upgrades monotonic across upstream bumps.
- The desktop `.deb` carries the same `+N` as the APK — one build counter is shared across both
  artifacts, so the same code always builds as the same version; dpkg orders
  `9.0.10+20 > 9.0.10+1 > 9.0.10`, so each build installs as an upgrade.
- Every build gets a unique filename — build numbers are never reused and older artifacts are never
  overwritten.
- Non-interactive release signing from a gitignored `keystore.properties`, with `SIGNING_*`
  environment variables as a fallback; clean APK filenames via `archivesBaseName`.
- Upstream's `FUNDING.yml` removed — the fork does not inherit upstream funding links.

### Repository

- `CLAUDE.md` documents the fork model, branch strategy (`main` mirrors upstream fast-forward only,
  `custom` carries the fork and is rebased onto each release), versioning and hard rules.
- Repo skills automate the recurring work: `build-apk`, `build-deb`, and `upstream-new-version`
  (rebase onto a new upstream release, re-derive both version lines, rebuild both artifacts).
- Commits in this repository carry no AI-assistant attribution trailers.
