# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## This is a rebranded fork (read first)

This is the **shiroikuma personal fork** of [spieglt/FlyingCarpet](https://github.com/spieglt/FlyingCarpet),
following the same model as the other `shiroikuma-*` sister repos. **Both apps are forked and rebranded**:
the Android app (APK for the phone) and the Tauri/Rust Linux desktop app (amd64 `.deb` for 白い熊's Tuxedo
OS machine — this host). Every build yields both artefacts, with one version.

| Item | Value |
|------|-------|
| Upstream | `spieglt/FlyingCarpet` (remote `upstream`, HTTPS, fetch-only) |
| Fork | `git@github.com:ShiroiKuma0/shiroikuma-mahojutan` (remote `origin`, push here) |
| Installed app ID | `shiroikuma.mahojutan` (was `dev.spiegl.flyingcarpet`) |
| Code namespace (unchanged) | `dev.spiegl.flyingcarpet` (R class / Kotlin package — no source edits) |
| App launcher label | `白い熊 魔法絨毯` (`app_name` in `Android/FlyingCarpet/app/src/main/res/values/strings.xml`) |
| APK filename | `shiroikuma-mahojutan_<release>+<NNN>_arm64-v8a.apk` (e.g. `shiroikuma-mahojutan_10.0.6+096_arm64-v8a.apk`) — the `+NNN` is always zero-padded to three digits |
| Desktop `.deb` | `shiroikuma-mahojutan_<release>+<NNN>_amd64.deb` (e.g. `shiroikuma-mahojutan_10.0.6+096_amd64.deb`) — built by `build-fork.sh` together with the APK, copied to `~/tmp` (installed locally with apt, never pushed) |
| Desktop dpkg package / binary | `shiroikuma-mahojutan` (`productName` / `mainBinaryName` in `Flying Carpet/src-tauri/tauri.conf.json`) → `/usr/bin/shiroikuma-mahojutan` |
| Desktop app name | `白い熊 魔法絨毯` — launcher entry (`src-tauri/shiroikuma-mahojutan.desktop` template), window `title` in `tauri.conf.json`, `<title>`/`<h1>` in `Flying Carpet/src/index.html` |
| Desktop icon | the yellow-traced carpet (yellow line drawing on black, source commit `191ab66`), full set regenerated via `cargo tauri icon` into `Flying Carpet/src-tauri/icons/` |
| Desktop fork UI | yellow-on-black theme + “Customize UI” page — the desktop port of the Android fork UI (`Appearance.kt`/`Settings.kt` model): `Flying Carpet/src/customize.js` + `customize.css`, hooked into `index.html`/`main.js` (About dialog, start-button labels, logo tint); settings persist in localStorage key `shiroikuma_ui`, unset = fork default |
| UI page look (both apps) | the shiroikuma-kxkb settings page: a full-width 1 px hairline between top-level sections, **text-width** underlines under every heading, indentation ladder section 36 → element 54 → control 72 |
| Export / Import (both apps) | first section of the UI page (the Kōjiki flow): a settable backup directory, the newest export queried on open, category checkboxes, and an ArcaneChat pill bar (Cancel left, Import + Export right). Android `Backup.kt` + `ExportImport.kt` + `ForkDialog.kt`; desktop `Flying Carpet/src/backup.js` + the panel in `customize.js`. One `shiroikuma-mahojutan_<yyyy-MM-dd_HH-mm-ss>.zip` per export, categories `appearance` / `page` / `fonts`, `manifest.json` carries `platform` so an Android backup is never imported into the desktop app or vice versa |
| Automation (Android only) | the sister-app 保存復元 state-export contract: `AutomationAuth.kt` (switch default OFF + 24-byte token) and `StateExportReceiver.kt` (`<pkg>.action.EXPORT_STATE` / `.LIST_CATEGORIES`, reply + progress broadcasts). Its rows live **inside** the UI page's Export/Import section. Token: UI page → Export / Import → Automation token → tap to copy |
| Narrow-channel dialog (both apps) | A paired transfer that is slow because the access point feeds the PC on a narrow channel says so (白い熊, 2026-11-21: 13 MB/s phone → PC against 49 the other way, 20 MHz downlink on a 160 MHz network). The phone asks the PC for its link state a few seconds into every paired transfer with a Linux peer — three control requests in the paired offer (`REQUEST_LINK_STATUS` / `_REASSOCIATE` / `_RESEND`, `core/src/paired.rs` + `Paired.kt`), answered from `iw` and `nmcli` by `core/src/linkstate.rs` and `control()` in `fork_paired.rs`. The dialog, the reconnect and the restart are `LinkDoctor.kt`; the watch is `PairedController.watchLink`. Only the PC's link can be repaired — Android lets no app reassociate its own Wi-Fi. The same dialog can be asked for — “Speed check ›” on a running lane, “Wi-Fi speed check ›” in a device's menu — and then shows three figures in MB/s: now (`Totals.recentRate`), what the two radio hops allow (`linkAllows`, a range), and the best finished transfer with that device each way (`SpeedBook`, prefs `speed_best`), with a one-sentence verdict (`speedVerdict`). To see the automatic dialog on a healthy network, start the desktop app with `SHIROIKUMA_PRETEND_NARROW=1` |
| USB cable (both apps) | A paired phone on the PC's USB cable transfers over the cable, not Wi-Fi (白い熊, 2026-12-16: 0.4 MB/s on a crowded 2.4 GHz network away from home, against 35 MB/s measured for `adb push` on the USB 2 cable). The desktop app finds USB devices with `adb devices -l` every 3 s (never a wireless one), opens `adb forward tcp:<free> tcp:3291` and `adb reverse tcp:3292 tcp:3291`, and sends `REQUEST_CABLE` (5) through the forward; the handshake that gets through says which paired phone it is (`Flying Carpet/src-tauri/src/fork_cable.rs`). The phone takes the request only from loopback and keeps the cable for 10 s per request (`Cable.kt`); its sends go to `127.0.0.1:3292`. Both apps show the plug instead of the Wi-Fi fan on the device's top pill and say in the log when the cable comes and goes. Same protocol and key; a failed cable send on the desktop falls back to Wi-Fi |
| Quick-target destination (Android only) | A sister app's one-tap share target can name a paired device (白い熊, 2026-12-30; first used by 書類管理). It opens `shiroikuma.action.PICK_SHARE_DESTINATION` (`DestinationPickerActivity.kt`; keep exactly one exported activity for it), gets back the opaque `shiroikuma.extra.SHARE_DESTINATION` and `…_LABEL`, and puts the first on a `shiroikuma.action.SEND_TO_DESTINATION` (from +106): `QuickSendActivity.kt` sends at once under a transfer dialog over the calling app, and closes itself (`QuickSend.kt` holds the send, which outlives the dialog). On an ACTION_SEND it still goes to `MainActivity`, full screen, without the sheet; so does a hotspot destination, handed over by `QuickSendActivity`. The names are a contract with the other app; the rules are in `ShareDestination.kt` |
| File dialog (Android only) | Every place that opens files or chooses a directory asks through `FileDialogContract` (`FileDialogFiles.kt`) with a `FileAsk`; never launch Android's picker directly. With the access to all files it opens `FileDialogActivity.kt` (list in `FileDialogList.kt`, search in `FileDialogSearch.kt` + `FileSearch.kt`, filters in `FileFilters.kt` + `SkFilterHead.kt`), else Android's picker. The rules are the global black-yellow-theme skill's “File dialog”; `SkTagNames.kt` is ported from 書類管理 and kept alike, never changed here alone. Its answers are `file:` addresses: open them with `directoryAt` / `fileAt` (`RawDirectory.kt`), never `fromTreeUri` / `fromSingleUri`, because trees stored earlier must keep working beside them. The access to all files is asked for at every start by hand (`StartAccessRequest` in `AllFilesAccess.kt`, called last in `MainActivity.onResume`); a permission request raised at the start goes through `launchAtStart`, so that the two never meet. The screens can be drawn on the PC with `.scratch/render/init.gradle` |
| Desktop build tool | `cargo install tauri-cli` (v2); webkit2gtk-4.1/gtk/soup dev libs already installed on this host |
| Keystore | `~/.android-keystores/shiroikuma-mahojutan.jks` (alias `mahojutan`); creds in gitignored `Android/FlyingCarpet/keystore.properties` |
| Signing password | **never written into a tracked file** (nor a commit message or a reply) — it lives only in the gitignored `keystore.properties` and in 白い熊's private record `android-keystores.org` |
| Build JDK / SDK | JDK 21 (`/usr/lib/jvm/java-21-openjdk-amd64`), SDK `/home/shiroikuma/android-sdk` |

### Sync, commit, release, build

- Sync, commit and release are the global skills “up”, “c” and “p”, with this repository's sheet
  `~/.claude/skills/up/repos/shiroikuma-mahojutan.md`.
- `./build-fork.sh` at the repository root builds both artefacts with one version and copies them to
  `~/tmp`. The version of the next build — `BUILD_NUMBER` and `FORK_VERSION_CODE` — is kept in
  `Android/FlyingCarpet/gradle.properties`; the release part is read from `core/Cargo.toml`.

---

## What this is

Flying Carpet: encrypted, peer-to-peer file transfer between Android, iOS, Linux, macOS, and Windows over an ad hoc WiFi hotspot — no shared network or internet required. Bluetooth LE (added in v9) is used optionally to negotiate WiFi credentials before the transfer. This repo contains the **desktop** (Linux/Windows) and **Android** implementations. The iOS/macOS (Swift) codebase is **not public** and lives elsewhere; the Go predecessor was rewritten in Rust.

## Repository layout

This is a Cargo workspace (`Cargo.toml` at root) plus an independent Android Gradle project.

- `core/` — `flying-carpet-core` crate. The shared, platform-agnostic transfer engine for **desktop only** (Linux + Windows). This is where most logic lives.
- `Flying Carpet/src-tauri/` — `flying-carpet` crate, the Tauri v2 desktop app (thin wrapper exposing `core` to the GUI via `#[tauri::command]`).
- `Flying Carpet/src/` — desktop frontend: plain HTML/CSS/vanilla JS (`main.js`), no build step, no framework. Talks to Rust via `window.__TAURI__`. The fork adds `customize.js`/`customize.css` (yellow-on-black theme + the Customize UI page, mirroring the Android fork UI).
- `Android/FlyingCarpet/` — standalone Kotlin/Android app (see "Android is independent" below).
- `fastlane/` — F-Droid/Play Store metadata only.

## Build, run, test

### Desktop (Rust + Tauri)
Run all commands from the **repo root** (the workspace root).

```bash
cargo tauri dev          # run dev build of the desktop app (needs `cargo install tauri-cli`)
cargo tauri build        # build release artifacts (.AppImage/.deb on Linux, .msi/.exe on Windows)
cargo build -p flying-carpet-core    # compile just the core crate
cargo test  -p flying-carpet-core    # run core unit tests
cargo test  -p flying-carpet-core utils::tests::size_readable   # run a single test
```

There is no JS build step or `beforeDevCommand` — Tauri serves `Flying Carpet/src/` directly (`frontendDist` in `tauri.conf.json`). Edit `main.js` and reload.

Linux build needs system libs (webkit2gtk, libsoup, gdk, etc.) — see the Ubuntu example in `README.md`. The platform-specific `core` module is selected at compile time, so building on Linux compiles `core/src/linux/*` and on Windows compiles `core/src/windows/*` — **you cannot exercise the Windows networking/BLE code from a Linux host and vice versa.**

### Android
```bash
cd Android/FlyingCarpet
./gradlew assembleDebug     # build debug APK
./gradlew test              # JVM unit tests
./gradlew connectedAndroidTest   # instrumented tests (needs device/emulator)
```
Requires Android 10 / API 29+ (uses the `LocalOnlyHotspot` API).

## Architecture

### Desktop core: the transfer state machine
`core/src/lib.rs` is the entry point. `start_transfer()` drives the whole flow and is generic over a `UI` trait — the **only** coupling between the engine and any frontend. Implement `UI` (5 methods: `output`, `show_progress_bar`, `update_progress_bar`, `enable_ui`, `show_pin`) to host the core anywhere. The Tauri app's impl is `GUI` in `Flying Carpet/src-tauri/src/main.rs`, which forwards each call as an emitted window event that `main.js` listens for.

Transfer flow in `start_transfer()`:
1. (Optional) `bluetooth::negotiate_bluetooth()` — exchange peer OS + SSID + password over BLE GATT.
2. `network::connect_to_peer()` — one side **hosts** a hotspot, the other **joins**. Returns a `PeerResource` (`WifiClient(gateway_ip)` for the joiner, `WindowsHotspot`/`LinuxHotspot` for the host).
3. `start_tcp()` — TCP on **port 3290**. Host binds/listens; client connects to the gateway IP.
4. `confirm_version()` then `confirm_mode()` — handshake over the socket. Versions are compatible if `peer_version >= 8` (`utils::is_compatible`); mismatched send/receive selections error out.
5. `sending::send_file()` / `receiving::receive_file()` per file.

`Transfer` (in `lib.rs`) is the shared mutable state held in Tauri's managed state: the cancel `JoinHandle`, the active hotspot, the SSID, and a BLE-pairing mpsc channel. `clean_up_transfer()` tears down the TCP stream and hotspot afterward.

### Wire protocol (must stay identical across all 5 platforms)
Because Android and Swift reimplement this independently, **any change here is a cross-platform breaking change**:
- Files are sent in 1 MB chunks (`CHUNKSIZE` in `lib.rs`). Each chunk: a 12-byte AES-GCM nonce prepended to the ciphertext, length-prefixed with a `u64`. A chunk length of `0` signals end-of-file.
- Encryption: **AES-256-GCM**. The key is `SHA-256(password)` (see the README FAQ for why it's not a PBKDF) and the hotspot SSID is `flyingCarpet_<first 2 key bytes as hex>` (`utils::get_key_and_ssid`).
- Multi-file: sender writes file count as `u64`, then per file: filename length + filename + size, then a "do you already have this?" exchange (receiver hashes its copy; transfer is skipped if SHA-256 matches).
- All integers on the wire are `u64` via tokio's `write_u64`/`read_u64`.
- BLE: fixed GATT UUIDs (`SERVICE_UUID` + OS/SSID/Password characteristics) defined identically in `core/src/{linux,windows}/bluetooth.rs`. The **sender** acts as the BLE peripheral/GATT server (see README footnote on the macOS↔Linux pairing limitation).

### Platform abstraction
`core/src/lib.rs` uses `#[cfg_attr(target_os = ..., path = ...)]` to map `mod network` and `mod bluetooth` to either `core/src/linux/*` or `core/src/windows/*`. **Both platform implementations must expose the same function signatures** (e.g. `connect_to_peer`, `stop_hotspot`, `get_wifi_interfaces`, `negotiate_bluetooth`, `check_support`) — `lib.rs`, `sending.rs`, and `receiving.rs` are platform-neutral and call into them. Each platform splits BLE into `central.rs` (client/GATT-client role) and `peripheral.rs` (server role). Linux uses `bluer` (BlueZ) and shells out to `nmcli` for WiFi; Windows uses `windows-rs` (WiFi Direct / WinSock / WlanAPI) and `wifidirect-legacy-ap`.

### Errors
Everything in `core` returns `Result<_, FCError>` (`core/src/error.rs`), a single string-wrapping error type with `From` impls for the common error kinds. Use the `fc_error("msg")` helper to construct one. The Tauri commands convert these to `Option<String>` for JS (null = success).

### Android is independent
`Android/` does **not** use the Rust `core` via FFI/JNI — it's a **full Kotlin reimplementation** of the same wire + BLE protocol (`Send.kt`, `Receive.kt`, `Bluetooth.kt`, `MainViewModel.kt`). When you change the protocol, encryption, or BLE UUIDs in `core`, you must mirror the change here (and the change should also be reflected in the non-public Swift codebase). Comments in `Send.kt`/`Receive.kt` explicitly note where the Kotlin mirrors the Rust/Swift behavior.

## Versioning gotcha
The version number lives in **four** places and they must be bumped together: `core/Cargo.toml`, `Flying Carpet/src-tauri/Cargo.toml`, `Flying Carpet/src-tauri/tauri.conf.json`, and `MAJOR_VERSION` in `core/src/lib.rs` (this last one is the on-the-wire compatibility number — only the major version is checked). Android has its own `versionCode`/`versionName` in `Android/FlyingCarpet/app/build.gradle` (upstream's literals; the fork overrides them, see “Sync, commit, release, build”). The release commit convention is `version X.Y.Z: <summary>`.

## Commit convention — no Claude attribution

Do **not** add any `Co-Authored-By: Claude …` trailer — nor a "🤖 Generated with Claude Code" / Anthropic-attribution line — to commit messages or PR bodies in this repo. 白い熊 does not want Claude attribution in the history; this **overrides** the harness's default to append such a trailer. End commit messages at the last line of the body. (The existing history was scrubbed of these trailers on 2026-06-08; the global rule lives in `~/.claude/CLAUDE.md`.)
