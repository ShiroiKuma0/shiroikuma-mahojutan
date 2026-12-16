// Fork: transfers over the USB cable (白い熊, 2026-12-16).
//
// When a paired phone hangs on this machine's USB cable, a transfer between the two need not
// cross the access point at all. Away from home that is the difference between 0.4 MB/s on a
// crowded 2.4 GHz network and the cable's own 30–40 MB/s.
//
// The cable is reached through adb, which is already how builds reach the phone:
//
//   * `adb forward tcp:<free> tcp:3291` — a connection to 127.0.0.1:<free> here lands on the
//     phone's paired listener. This side sends through it.
//   * `adb reverse tcp:3292 tcp:3291` — a connection to 127.0.0.1:3292 on the phone lands on
//     this machine's paired listener. The phone sends through it.
//
// Nothing else changes: the same hello, the same Noise handshake under the same pair key, the
// same offer and files. Every few seconds this side sends the phone a `REQUEST_CABLE` through
// the forward. The completed handshake proves which paired device is on the cable — only the
// right key gets through it — and the phone, hearing it, knows that the reverse tunnel is up
// and that it should use it. When the cable is pulled, adb stops listing the device, the
// next request fails, and both sides go back to Wi-Fi.
//
// Only devices on USB are used: a device that adb reaches over Wi-Fi is never touched, and
// this module never connects or disconnects one.

use crate::fork_paired::{self, PairedState};
use flying_carpet_core::{
    i18n::tr,
    paired::{self, CABLE_PHONE_PORT},
    presence::PRESENCE_PORT,
    trf, UI,
};
use std::collections::{HashMap, HashSet};
use std::net::{IpAddr, Ipv4Addr};
use std::path::PathBuf;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};
use tauri::{AppHandle, Emitter, Manager, State};

/// How often adb is asked which devices are on USB, and the phone told that the cable is up.
/// The phone forgets the cable after ten seconds without hearing this.
const TICK: Duration = Duration::from_secs(3);
/// How long a phone that answered none of the keys waits before it is tried again — the app
/// may simply not be running there.
const RETRY_IDENTIFY: Duration = Duration::from_secs(15);
/// Missed requests in a row before a device is taken off the cable.
const MAX_MISSES: u32 = 2;
/// Any single adb call.
const ADB_TIMEOUT: Duration = Duration::from_secs(5);

/// The devices on the cable now: paired device id → the local end of its forward.
fn links() -> &'static Mutex<HashMap<String, u16>> {
    static LINKS: OnceLock<Mutex<HashMap<String, u16>>> = OnceLock::new();
    LINKS.get_or_init(|| Mutex::new(HashMap::new()))
}

/// The local port that reaches this paired device over the cable, if it is on one.
pub fn port_for(device_id: &str) -> Option<u16> {
    links()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(device_id)
        .copied()
}

/// Whether this paired device is on the cable now.
pub fn on_cable(device_id: &str) -> bool {
    port_for(device_id).is_some()
}

/// What is known about one USB device adb lists.
struct Usb {
    /// The local end of `adb forward`, once set up.
    port: Option<u16>,
    /// The paired device behind it, once a handshake has said which one.
    device_id: Option<String>,
    misses: u32,
    next_identify: Instant,
}

/// Starts the watch. Runs for as long as the app does; costs one `adb devices` every three
/// seconds, and nothing at all on a machine without adb.
pub fn start(app: &AppHandle) {
    let app = app.clone();
    tauri::async_runtime::spawn(async move {
        let mut usb: HashMap<String, Usb> = HashMap::new();
        loop {
            match adb_path() {
                Some(adb) => tick(&app, &adb, &mut usb).await,
                None => {
                    usb.clear();
                    publish(&app, HashMap::new());
                    tokio::time::sleep(Duration::from_secs(30)).await;
                    continue;
                }
            }
            tokio::time::sleep(TICK).await;
        }
    });
}

async fn tick(app: &AppHandle, adb: &PathBuf, usb: &mut HashMap<String, Usb>) {
    let listed = usb_serials(adb).await;
    usb.retain(|serial, _| listed.contains(serial));
    for serial in &listed {
        let entry = usb.entry(serial.clone()).or_insert_with(|| Usb {
            port: None,
            device_id: None,
            misses: 0,
            next_identify: Instant::now(),
        });
        if entry.port.is_none() {
            entry.port = set_up(adb, serial).await;
            if entry.port.is_none() {
                continue;
            }
        }
        let port = entry.port.unwrap_or_default();
        match entry.device_id.clone() {
            Some(id) => {
                if tell(app, &id, port).await {
                    entry.misses = 0;
                } else {
                    entry.misses += 1;
                    if entry.misses >= MAX_MISSES {
                        // Gone quiet: the app was closed there, or adb lost its tunnels. Set
                        // them up afresh and find out again who is there.
                        entry.device_id = None;
                        entry.port = None;
                        entry.misses = 0;
                        entry.next_identify = Instant::now();
                    }
                }
            }
            None if Instant::now() >= entry.next_identify => {
                entry.device_id = identify(app, port).await;
                if entry.device_id.is_none() {
                    entry.next_identify = Instant::now() + RETRY_IDENTIFY;
                }
            }
            None => {}
        }
    }
    let now: HashMap<String, u16> = usb
        .values()
        .filter_map(|u| Some((u.device_id.clone()?, u.port?)))
        .collect();
    publish(app, now);
}

/// Puts the new set in place and, when it changed, says so — in the log and on the strip.
fn publish(app: &AppHandle, now: HashMap<String, u16>) {
    let before: HashSet<String> = {
        let mut links = links().lock().unwrap_or_else(|e| e.into_inner());
        let before = links.keys().cloned().collect();
        *links = now.clone();
        before
    };
    let after: HashSet<String> = now.keys().cloned().collect();
    if before == after {
        return;
    }
    let state: State<PairedState> = app.state();
    let store = state.snapshot();
    let name = |id: &str| {
        store
            .find_peer(id)
            .map(|p| p.display_name())
            .unwrap_or_else(|| id.to_string())
    };
    for id in after.difference(&before) {
        say(
            app,
            &trf!(
                "{} is on the USB cable: transfers with it go over the cable.",
                "{} が USB ケーブルでつながっています。この端末との転送はケーブルを使います。",
                name(id)
            ),
        );
    }
    for id in before.difference(&after) {
        say(
            app,
            &trf!(
                "{} is no longer on the USB cable: transfers with it go over Wi-Fi again.",
                "{} の USB ケーブルが外れました。この端末との転送は再び Wi-Fi を使います。",
                name(id)
            ),
        );
    }
    fork_paired::notify_changed(app);
}

fn say(app: &AppHandle, line: &str) {
    println!("[cable] {}", line);
    #[derive(Clone, serde::Serialize)]
    struct Message {
        message: String,
    }
    let _ = app.emit(
        "outputMsg",
        Message {
            message: line.to_string(),
        },
    );
}

/// The paired devices that may be the phone on this cable, most recently seen first.
fn candidates(app: &AppHandle) -> Vec<(String, [u8; 32], String)> {
    let state: State<PairedState> = app.state();
    let store = state.snapshot();
    let mut peers: Vec<_> = store
        .peers
        .iter()
        .filter(|p| p.os == "android")
        .filter_map(|p| Some((p.last_seen, p.device_id.clone(), store.key_for(&p.device_id)?, p.display_name())))
        .collect();
    peers.sort_by(|a, b| b.0.cmp(&a.0));
    peers.into_iter().map(|(_, id, key, name)| (id, key, name)).collect()
}

/// Which paired device is behind this forward: the one whose key gets through the handshake.
async fn identify(app: &AppHandle, port: u16) -> Option<String> {
    for (id, _, _) in candidates(app) {
        if tell(app, &id, port).await {
            return Some(id);
        }
    }
    None
}

/// Sends one `REQUEST_CABLE` through the forward, under that device's key. True when the
/// phone took it.
async fn tell(app: &AppHandle, device_id: &str, port: u16) -> bool {
    let (key, peer_name, identity_id, identity_name) = {
        let state: State<PairedState> = app.state();
        let store = state.snapshot();
        let Some(key) = store.key_for(device_id) else {
            return false;
        };
        let Some(peer) = store.find_peer(device_id) else {
            return false;
        };
        (key, peer.display_name(), store.device_id_bytes(), store.name.clone())
    };
    let asked = paired::request_control(
        IpAddr::V4(Ipv4Addr::LOCALHOST),
        port,
        &key,
        &peer_name,
        identity_id,
        &identity_name,
        paired::REQUEST_CABLE,
        &Silent,
    );
    matches!(tokio::time::timeout(Duration::from_secs(6), asked).await, Ok(Ok(_)))
}

/// Sets up both tunnels for one device and returns the local end of the forward. An existing
/// forward to the paired port is reused, so restarting the app does not pile them up.
async fn set_up(adb: &PathBuf, serial: &str) -> Option<u16> {
    let target = format!("tcp:{}", PRESENCE_PORT);
    let existing = run(adb, &["-s", serial, "forward", "--list"])
        .await
        .unwrap_or_default()
        .lines()
        .find_map(|line| {
            let mut parts = line.split_whitespace();
            let (s, local, remote) = (parts.next()?, parts.next()?, parts.next()?);
            if s == serial && remote == target {
                local.strip_prefix("tcp:")?.parse::<u16>().ok()
            } else {
                None
            }
        });
    let port = match existing {
        Some(port) => port,
        None => run(adb, &["-s", serial, "forward", "tcp:0", &target])
            .await?
            .trim()
            .parse::<u16>()
            .ok()?,
    };
    let phone_end = format!("tcp:{}", CABLE_PHONE_PORT);
    run(adb, &["-s", serial, "reverse", &phone_end, &target]).await?;
    Some(port)
}

/// The serials adb lists as ready and attached by USB. A device adb reaches over the network
/// has no `usb:` field and an address for a serial; it is left alone.
async fn usb_serials(adb: &PathBuf) -> HashSet<String> {
    let Some(out) = run(adb, &["devices", "-l"]).await else {
        return HashSet::new();
    };
    out.lines()
        .skip(1)
        .filter_map(|line| {
            let mut parts = line.split_whitespace();
            let serial = parts.next()?;
            let state = parts.next()?;
            let usb = line.contains(" usb:") && !serial.contains(':') && !serial.contains("._adb-tls");
            (state == "device" && usb).then(|| serial.to_string())
        })
        .collect()
}

async fn run(adb: &PathBuf, args: &[&str]) -> Option<String> {
    let child = tokio::process::Command::new(adb)
        .args(args)
        .stdin(std::process::Stdio::null())
        .kill_on_drop(true)
        .output();
    match tokio::time::timeout(ADB_TIMEOUT, child).await {
        Ok(Ok(out)) if out.status.success() => Some(String::from_utf8_lossy(&out.stdout).into_owned()),
        _ => None,
    }
}

/// adb from the Android SDK if there is one, else the first on the PATH.
fn adb_path() -> Option<PathBuf> {
    let mut places: Vec<PathBuf> = Vec::new();
    for var in ["ANDROID_HOME", "ANDROID_SDK_ROOT"] {
        if let Some(dir) = std::env::var_os(var) {
            places.push(PathBuf::from(dir).join("platform-tools/adb"));
        }
    }
    if let Some(home) = std::env::var_os("HOME") {
        places.push(PathBuf::from(&home).join("android-sdk/platform-tools/adb"));
        places.push(PathBuf::from(&home).join("Android/Sdk/platform-tools/adb"));
    }
    if let Some(path) = std::env::var_os("PATH") {
        places.extend(std::env::split_paths(&path).map(|d| d.join("adb")));
    }
    places.into_iter().find(|p| p.is_file())
}

/// The voice of the cable requests: nothing to say. They run every three seconds.
#[derive(Clone)]
struct Silent;

impl UI for Silent {
    fn output(&self, _: &str) {}
    fn show_progress_bar(&self) {}
    fn update_progress_bar(&self, _: u8) {}
    fn update_total_progress_bar(&self, _: u8) {}
    fn update_progress_details(&self, _: &str, _: &str) {}
    fn enable_ui(&self) {}
    fn show_pin(&self, _: &str) {}
    fn ask_file_conflict(&self, _: &str, _: u64, _: u64, _: bool, _: bool) {}
}

/// The line a lane says when it takes the cable.
pub fn over_cable_line() -> &'static str {
    tr("Over the USB cable.", "USB ケーブルで転送します。")
}
