// Fork: the desktop half of paired devices.
//
// Kept in its own module rather than in main.rs, because main.rs is upstream's file and
// every line added there is a line an upstream rebase can collide with. Only the command
// names in `generate_handler!` and one line in `setup` reach across.
//
// The desktop is the easy end of this feature: nothing freezes it, nothing puts it to
// sleep, and it has no battery. So it simply serves whenever it is running, and the whole
// "stay reachable" question that shapes the Android side does not arise here.

use flying_carpet_core::{
    linkstate, network,
    paired::{self, Caller, PairedOffer, Refusal, Verdict},
    pairing::{self, KeyRing, PairKey, PairedPeer, PairingStore},
    presence::{self, DiscoveredPeer, LocalIdentity, PeerOs, PRESENCE_PORT},
    FileConflictAnswer, PairedHotspot, SendFile, Transfer, WiFiInterface, UI,
};
use crate::fork_lanes::{self, Incoming, LaneUi};
// fork: the messages this app shows, in the chosen language (see core/src/i18n.rs)
use flying_carpet_core::{i18n::tr, trf};
use std::net::{IpAddr, Ipv4Addr};
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tauri::{AppHandle, Emitter, Manager, State};
use tokio::sync::mpsc;

/// How long a scan listens. Long enough for a subnet sweep of a /21 to finish shouting
/// (~320 ms of chunk delays) and for the replies to come back, short enough that the button
/// does not feel broken.
const SCAN_WINDOW: Duration = Duration::from_millis(1500);

/// A UI sink for work that has no window in front of it. Everything is best-effort: unlike
/// the transfer's `GUI`, this must never `.expect()` on an emit, because it outlives the
/// window it is emitting into — a serve loop that panics when someone closes the window
/// would take the receiver down with it.
///
/// It serves the standing listener and the presence responder only. Transfers speak through
/// their lane (`fork_lanes::LaneUi`), so nothing here ever touches the window's controls.
#[derive(Clone)]
pub struct BackgroundUi {
    app: AppHandle,
}

#[derive(Clone, serde::Serialize)]
struct Message {
    message: String,
}

#[derive(Clone, serde::Serialize)]
struct Value {
    value: u8,
}

#[derive(Clone, serde::Serialize)]
struct DetailsPayload {
    current: String,
    total: String,
}

impl UI for BackgroundUi {
    fn output(&self, msg: &str) {
        println!("[paired] {}", msg);
        let _ = self.app.emit(
            "outputMsg",
            Message {
                message: msg.to_string(),
            },
        );
    }
    fn show_progress_bar(&self) {
        let _ = self.app.emit("showProgressBar", Value { value: 0 });
    }
    fn update_progress_bar(&self, percent: u8) {
        let _ = self.app.emit("updateProgressBar", Value { value: percent });
    }
    fn update_total_progress_bar(&self, percent: u8) {
        let _ = self
            .app
            .emit("updateTotalProgressBar", Value { value: percent });
    }
    fn update_progress_details(&self, current: &str, total: &str) {
        let _ = self.app.emit(
            "updateProgressDetails",
            DetailsPayload {
                current: current.to_string(),
                total: total.to_string(),
            },
        );
    }
    fn enable_ui(&self) {
        // Nothing to re-enable: the listener never disabled anything, and the window may be
        // in the middle of a transfer of its own.
    }
    fn show_pin(&self, pin: &str) {
        let _ = self.app.emit(
            "showPin",
            Message {
                message: pin.to_string(),
            },
        );
    }
    fn ask_file_conflict(&self, _: &str, _: u64, _: u64, _: bool, _: bool) {
        // Only ever asked on the sending side, and a paired send always has a window.
    }
}

pub struct PairedState {
    pub store: Mutex<PairingStore>,
    serve_cancel: Mutex<Option<Arc<AtomicBool>>>,
}

impl PairedState {
    pub fn load() -> Self {
        let store = pairing::load().unwrap_or_else(|e| {
            println!("[paired] {}", e);
            PairingStore::fresh(pairing::default_device_name())
        });
        PairedState {
            store: Mutex::new(store),
            serve_cancel: Mutex::new(None),
        }
    }

    /// What a paired hotspot transfer with one device needs, for the one caller outside
    /// this module: start_async.
    pub fn hotspot_with(&self, device_id: &str) -> Option<PairedHotspot> {
        let store = self.snapshot();
        let peer = store.find_peer(device_id)?;
        Some(PairedHotspot {
            key: store.key_for(device_id)?,
            local_id: store.device_id_bytes(),
            peer_name: peer.display_name(),
        })
    }

    /// The ring as it stands right now — asked for per packet and per connection by the
    /// listeners, so a code shown or claimed a moment ago is already in effect.
    fn key_ring(&self) -> KeyRing {
        self.snapshot().key_ring()
    }

    pub(crate) fn snapshot(&self) -> PairingStore {
        self.store.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }

    /// Every mutation goes through here, so nothing can change the store without also
    /// persisting it and telling the page.
    fn update<F: FnOnce(&mut PairingStore)>(&self, app: &AppHandle, f: F) -> Result<(), String> {
        let snapshot = {
            let mut store = self.store.lock().unwrap_or_else(|e| e.into_inner());
            f(&mut store);
            store.clone()
        };
        pairing::save(&snapshot).map_err(|e| e.to_string())?;
        let _ = app.emit("pairedChanged", status_of(&snapshot));
        Ok(())
    }
}

#[derive(Clone, serde::Serialize)]
pub struct PeerView {
    pub device_id: String,
    pub name: String,
    /// The name set here, if any — see `PairedPeer::alias`.
    pub alias: Option<String>,
    /// Where files from this device land, when it has a directory of its own.
    pub receive_dir: Option<String>,
    pub os: String,
    pub last_ip: Option<String>,
    pub last_seen: u64,
    pub auto_accept: bool,
    /// Answered by the last scan, rather than merely remembered from an earlier one.
    pub reachable: bool,
    /// On this machine's USB cable now, so transfers with it go over the cable
    /// (fork_cable.rs).
    pub cable: bool,
}

#[derive(Clone, serde::Serialize)]
pub struct PairedStatus {
    pub paired: bool,
    pub device_id: String,
    pub name: String,
    pub receive_dir: Option<String>,
    pub peers: Vec<PeerView>,
    pub serving: bool,
    pub port: u16,
}

/// Tells the page that something it shows changed without the store changing — the cable
/// coming or going.
pub fn notify_changed(app: &AppHandle) {
    let state: State<PairedState> = app.state();
    let _ = app.emit("pairedChanged", status_of(&state.snapshot()));
}

fn status_of(store: &PairingStore) -> PairedStatus {
    PairedStatus {
        paired: store.is_paired(),
        device_id: store.device_id.clone(),
        name: store.name.clone(),
        receive_dir: store.receive_dir.clone(),
        peers: store
            .peers
            .iter()
            .map(|p| PeerView {
                device_id: p.device_id.clone(),
                name: p.name.clone(),
                alias: p.alias.clone(),
                receive_dir: p.receive_dir.clone(),
                os: p.os.clone(),
                last_ip: p.last_ip.clone(),
                last_seen: p.last_seen,
                auto_accept: p.auto_accept,
                reachable: false,
                cable: crate::fork_cable::on_cable(&p.device_id),
            })
            .collect(),
        serving: store.should_serve(),
        port: PRESENCE_PORT,
    }
}

fn identity_of(store: &PairingStore) -> LocalIdentity {
    LocalIdentity {
        device_id: store.device_id_bytes(),
        name: store.name.clone(),
        os: PeerOs::this_device(),
        // The desktop serves whenever it is running, so it always advertises that a
        // transfer will land without anyone touching it.
        unattended: store.should_serve(),
    }
}

/// Records a device that has just proved it holds one of our keys — by answering
/// presence, or by completing a handshake — as the peer that key belongs to. If the key
/// was a code this device showed, the code is spent here.
fn claim(app: &AppHandle, state: &State<PairedState>, key: &[u8; 32], peer: PairedPeer) {
    let _ = state.update(app, |store| store.claim(key, peer));
}

/// The interface presence and paired transfers ride on: the default-route one, which
/// `get_connected_interfaces` already lists first. Ethernet counts — a paired transfer has
/// no reason to insist on Wi-Fi the way the hotspot path does.
fn local_endpoint() -> Result<(WiFiInterface, Ipv4Addr, u8), String> {
    let interfaces = network::get_connected_interfaces().map_err(|e| e.to_string())?;
    let first = interfaces
        .into_iter()
        .next()
        .ok_or_else(|| tr("No connected network interface.", "接続しているネットワークインターフェースがありません。").to_string())?;
    let interface = WiFiInterface(first.name.clone(), first.guid.clone());
    let ip = network::get_local_ip(&interface).map_err(|e| e.to_string())?;
    let prefix = network::get_prefix_length(&interface).map_err(|e| e.to_string())?;
    Ok((interface, ip, prefix))
}

// ---------------------------------------------------------------------------------------
// Commands
// ---------------------------------------------------------------------------------------

#[tauri::command]
pub fn paired_status(state: State<PairedState>) -> PairedStatus {
    status_of(&state.snapshot())
}

/// A fresh code to show: the QR, and — printed underneath it — what to type on a device
/// with no camera. The key is kept as pending until a device claims it, and the listeners
/// are (re)started so the claim can land the moment the other device has scanned.
#[tauri::command]
pub fn paired_show_code(app: AppHandle, state: State<PairedState>) -> Result<String, String> {
    let mut uri = String::new();
    state.update(&app, |store| {
        uri = store.new_code();
    })?;
    restart_serving(&app);
    Ok(uri)
}

/// The typed form of a code, grouped for reading.
#[tauri::command]
pub fn paired_typed_code(uri: String) -> String {
    pairing::typed_code(&uri)
}

/// Pairs with the device whose code was scanned or typed. That device becomes a peer here
/// at once; it learns about this one when this one introduces itself, which the scan the
/// page runs next does.
#[tauri::command]
pub fn paired_add_from_code(
    app: AppHandle,
    state: State<PairedState>,
    text: String,
) -> Result<String, String> {
    let code = pairing::parse_pair_uri(&text).map_err(|e| e.to_string())?;
    if code.device_id == state.snapshot().device_id_bytes() {
        return Err(tr("That is this device's own code.", "それはこの端末自身のコードです。").to_string());
    }
    state.update(&app, |store| store.add_peer_from_code(&code))?;
    restart_serving(&app);
    Ok(pairing::base32_encode(&code.device_id))
}

#[tauri::command]
pub fn paired_set_name(
    app: AppHandle,
    state: State<PairedState>,
    name: String,
) -> Result<(), String> {
    state.update(&app, |store| {
        store.name = pairing::clamp_name(&name);
    })
}

#[tauri::command]
pub fn paired_set_receive_dir(
    app: AppHandle,
    state: State<PairedState>,
    dir: Option<String>,
) -> Result<(), String> {
    state.update(&app, |store| {
        store.receive_dir = dir.filter(|d| !d.is_empty());
    })
}

/// The name this device goes by here. Empty or `None` goes back to the one it announces.
#[tauri::command]
pub fn paired_set_alias(
    app: AppHandle,
    state: State<PairedState>,
    device_id: String,
    alias: Option<String>,
) -> Result<(), String> {
    state.update(&app, |store| store.set_alias(&device_id, alias.as_deref()))
}

/// Where files from one device land. `None` goes back to the directory set for all of them.
#[tauri::command]
pub fn paired_set_peer_receive_dir(
    app: AppHandle,
    state: State<PairedState>,
    device_id: String,
    dir: Option<String>,
) -> Result<(), String> {
    state.update(&app, |store| store.set_peer_receive_dir(&device_id, dir.as_deref()))
}

#[tauri::command]
pub fn paired_forget(
    app: AppHandle,
    state: State<PairedState>,
    device_id: String,
) -> Result<(), String> {
    state.update(&app, |store| store.forget_peer(&device_id))
}

/// Saves the order the strip on the main page was dragged into. The store's array order
/// is the order everything lists peers in, so this is all a reorder amounts to.
#[tauri::command]
pub fn paired_reorder(
    app: AppHandle,
    state: State<PairedState>,
    order: Vec<String>,
) -> Result<(), String> {
    state.update(&app, |store| store.reorder(&order))
}

#[tauri::command]
pub fn paired_set_auto_accept(
    app: AppHandle,
    state: State<PairedState>,
    device_id: String,
    allow: bool,
) -> Result<(), String> {
    state.update(&app, |store| {
        if let Some(peer) = store.peers.iter_mut().find(|p| p.device_id == device_id) {
            peer.auto_accept = allow;
        }
    })
}

/// Asks who is there. This is the only thing on the desktop that ever shouts, and it only
/// happens while someone is looking at the device list.
///
/// A first pass goes out on multicast and the subnet broadcast address; if nothing answers,
/// a second walks the subnet host by host — which is what rescues 白い熊's own /21, where
/// the network drops multicast between clients.
#[tauri::command]
pub async fn paired_scan(
    app: AppHandle,
    state: State<'_, PairedState>,
) -> Result<Vec<PeerView>, String> {
    let store = state.snapshot();
    if !store.is_paired() {
        return Err(tr("This device is not paired with anything yet.", "この端末はまだどの端末ともペアリングされていません。").to_string());
    }
    let keys = presence_keys(&store);
    let identity = identity_of(&store);
    let (_interface, ip, prefix) = local_endpoint()?;

    let mut found = presence::probe(&keys, &identity, ip, prefix, SCAN_WINDOW, false)
        .await
        .map_err(|e| e.to_string())?;
    if found.len() < keys.len() {
        found = presence::probe(&keys, &identity, ip, prefix, SCAN_WINDOW, true)
            .await
            .map_err(|e| e.to_string())?;
    }

    remember(&app, &state, &found)?;

    let store = state.snapshot();
    Ok(store
        .peers
        .iter()
        .map(|p| {
            let live = found
                .iter()
                .find(|f| pairing::base32_encode(&f.device_id) == p.device_id);
            PeerView {
                device_id: p.device_id.clone(),
                name: live.map(|f| f.name.clone()).unwrap_or_else(|| p.name.clone()),
                alias: p.alias.clone(),
                receive_dir: p.receive_dir.clone(),
                os: p.os.clone(),
                last_ip: live
                    .map(|f| f.ip.to_string())
                    .or_else(|| p.last_ip.clone()),
                last_seen: p.last_seen,
                auto_accept: p.auto_accept,
                reachable: live.is_some(),
                cable: crate::fork_cable::on_cable(&p.device_id),
            }
        })
        .collect())
}

/// Presence goes out under every key bound to a peer — one probe each, since a peer can
/// only read the one signed with its own key. Under each key the presence key is derived,
/// never the pair key itself.
fn presence_keys(store: &PairingStore) -> Vec<PairKey> {
    store
        .peer_keys()
        .into_iter()
        .map(|k| PairKey {
            key: flying_carpet_core::noise::derive_presence_key(&k.key),
            key_id: k.key_id,
            device_id: k.device_id,
        })
        .collect()
}

/// The pair key a presence exchange under `presence_key` proves: the ring entry whose
/// derived presence key it is.
fn pair_key_behind(store: &PairingStore, presence_key: &[u8; 32]) -> Option<[u8; 32]> {
    store
        .key_ring()
        .keys
        .into_iter()
        .map(|k| k.key)
        .find(|k| &flying_carpet_core::noise::derive_presence_key(k) == presence_key)
}

fn remember(
    app: &AppHandle,
    state: &State<PairedState>,
    found: &[DiscoveredPeer],
) -> Result<(), String> {
    let store = state.snapshot();
    for peer in found {
        let Some(key) = pair_key_behind(&store, &peer.key) else {
            continue;
        };
        claim(
            app,
            state,
            &key,
            PairedPeer {
                device_id: pairing::base32_encode(&peer.device_id),
                key: String::new(),
                name: peer.name.clone(),
                os: peer.os.as_str().to_string(),
                last_ip: Some(peer.ip.to_string()),
                last_seen: pairing::now_secs(),
                // A peer we have never seen before starts trusted: it already proved it
                // holds the key, which is the only credential this feature has, and an
                // unattended receive the user has to go and switch on for each device is
                // not the feature they asked for. Revocable per peer.
                auto_accept: true,
                receive_dir: None,
                alias: None,
            },
        );
    }
    Ok(())
}

/// Sends to a paired device in one call: no mode, no password, no interface picker.
///
/// Returns as soon as the send has a lane or a place in the queue (fork_lanes.rs). The
/// transfer itself runs on that lane's task and reports through it, so the window is never
/// held: another selection can go to another device while this one is still moving.
#[tauri::command]
pub fn paired_send(
    app: AppHandle,
    device_id: String,
    file_list: Vec<SendFile>,
) -> Result<(), String> {
    if file_list.is_empty() {
        return Err(tr("Nothing selected to send.", "送信するものが選ばれていません。").to_string());
    }
    let state: State<PairedState> = app.state();
    let store = state.snapshot();
    let peer = store
        .find_peer(&device_id)
        .cloned()
        .ok_or_else(|| tr("That device is not in the paired list.", "その端末はペアリング済みの一覧にありません。").to_string())?;
    if store.key_for(&device_id).is_none() {
        return Err(tr("No key is stored for that device; pair it again.", "その端末の鍵が保存されていません。ペアリングし直してください。").to_string());
    }
    fork_lanes::request_send(&app, device_id, peer.display_name(), file_list)
}

/// One lane's send, start to finish. The store is read here rather than when the send was
/// asked for: a queued send may start long after, and the peer's address — or its key — may
/// have changed while it waited.
///
/// The cached address is tried first and the scan is the fallback, not the other way
/// round — a unicast packet reaches a device whose Wi-Fi driver is filtering broadcast,
/// which is exactly the state a phone sitting on a desk is in.
pub async fn run_send(
    app: &AppHandle,
    ui: &LaneUi,
    device_id: &str,
    file_list: &[SendFile],
    conflict_rx: &mut mpsc::Receiver<FileConflictAnswer>,
) -> Result<(), String> {
    let state: State<PairedState> = app.state();
    let store = state.snapshot();
    let peer = store
        .find_peer(device_id)
        .cloned()
        .ok_or_else(|| tr("That device is no longer in the paired list.", "その端末はもうペアリング済みの一覧にありません。").to_string())?;
    let key = store
        .key_for(device_id)
        .ok_or_else(|| tr("No key is stored for that device; pair it again.", "その端末の鍵が保存されていません。ペアリングし直してください。").to_string())?;
    let identity_id = store.device_id_bytes();
    let identity_name = store.name.clone();
    let peer_name = peer.display_name();

    // The cable first, when the device hangs on it: no access point in the way. A cable
    // pulled mid-transfer, or a tunnel adb has dropped, falls through to Wi-Fi below, and
    // the files the other device already has whole are skipped there as usual.
    if let Some(port) = crate::fork_cable::port_for(device_id) {
        ui.output(crate::fork_cable::over_cable_line());
        ui.mark_cable();
        match paired::send_to_peer(
            IpAddr::V4(Ipv4Addr::LOCALHOST),
            port,
            &key,
            &peer_name,
            identity_id,
            &identity_name,
            file_list,
            ui,
            conflict_rx,
        )
        .await
        {
            Ok(()) => return Ok(()),
            Err(e) => ui.output(&trf!(
                "The cable did not carry it: {} Trying over Wi-Fi...",
                "ケーブルでは送れませんでした: {} Wi-Fi で試します…",
                e
            )),
        }
    }

    let mut address: Option<IpAddr> = peer
        .last_ip
        .as_deref()
        .and_then(|ip| ip.parse::<IpAddr>().ok());
    if address.is_none() {
        ui.output(tr("No remembered address for that device; searching...", "その端末のアドレスを覚えていないので、探しています…"));
        address = find_now(app, &state, device_id).await?;
    }
    let Some(address) = address else {
        return Err(trf!(
            "Could not find {} on this network. Open the app on it, or check both devices are on the same network.",
            "このネットワークで {} が見つかりませんでした。その端末でアプリを開くか、両方の端末が同じネットワークにあるか確かめてください。",
            peer_name
        ));
    };

    let first = match paired::send_to_peer(
        address,
        PRESENCE_PORT,
        &key,
        &peer_name,
        identity_id,
        &identity_name,
        file_list,
        ui,
        conflict_rx,
    )
    .await
    {
        Ok(()) => {
            let _ = state.update(app, |store| {
                store.note_seen(device_id, &address.to_string())
            });
            return Ok(());
        }
        Err(e) => e,
    };
    // A remembered address goes stale every time DHCP moves the peer, and the failure
    // looks identical to the device being off. So a failed direct connect is a reason to
    // look again, not to give up: this is the retry that makes the cached-address shortcut
    // safe to rely on.
    ui.output(&trf!("{} Looking for a new address...", "{} 新しいアドレスを探しています…", first));
    match find_now(app, &state, device_id).await? {
        Some(new_address) if new_address != address => {
            paired::send_to_peer(
                new_address,
                PRESENCE_PORT,
                &key,
                &peer_name,
                identity_id,
                &identity_name,
                file_list,
                ui,
                conflict_rx,
            )
            .await
            .map_err(|e| e.to_string())?;
            let _ = state.update(app, |store| {
                store.note_seen(device_id, &new_address.to_string())
            });
            Ok(())
        }
        _ => Err(first.to_string()),
    }
}

/// One targeted scan for a single device, used when the cached address did not work.
async fn find_now(
    app: &AppHandle,
    state: &State<'_, PairedState>,
    device_id: &str,
) -> Result<Option<IpAddr>, String> {
    let store = state.snapshot();
    let Ok(wanted) = presence::parse_device_id(device_id) else {
        return Ok(None);
    };
    // Only that device's key: a targeted look need not wake every other peer.
    let keys: Vec<PairKey> = presence_keys(&store)
        .into_iter()
        .filter(|k| k.device_id == Some(wanted))
        .collect();
    if keys.is_empty() {
        return Ok(None);
    }
    let identity = identity_of(&store);
    let (_interface, ip, prefix) = local_endpoint()?;
    let mut found = presence::probe(&keys, &identity, ip, prefix, SCAN_WINDOW, false)
        .await
        .map_err(|e| e.to_string())?;
    if !found.iter().any(|f| pairing::base32_encode(&f.device_id) == device_id) {
        found = presence::probe(&keys, &identity, ip, prefix, SCAN_WINDOW, true)
            .await
            .map_err(|e| e.to_string())?;
    }
    remember(app, state, &found)?;
    Ok(found
        .iter()
        .find(|f| pairing::base32_encode(&f.device_id) == device_id)
        .map(|f| IpAddr::V4(f.ip)))
}

// ---------------------------------------------------------------------------------------
// Serving
// ---------------------------------------------------------------------------------------

/// Decides one offer, entirely from what is already stored. Deliberately synchronous and
/// deliberately unable to ask: phase one has no "somebody is knocking" dialog, and an offer
/// that cannot be auto-accepted is refused with a reason the sender can act on rather than
/// left hanging on a prompt nobody is in front of.
fn decide(app: &AppHandle, offer: &PairedOffer, incoming: &Incoming) -> Verdict {
    // A hotspot or password-mode transfer has the network to itself. Asked first, so the
    // sender hears "busy" rather than a complaint about a setting it could not act on now.
    {
        let transfer: State<Transfer> = app.state();
        let task = transfer.task.lock().unwrap_or_else(|e| e.into_inner());
        if task.is_running() || task.cancelling {
            return Verdict::Refuse(Refusal::Busy);
        }
    }
    let state: State<PairedState> = app.state();
    let store = state.snapshot();
    let id = pairing::base32_encode(&offer.device_id);
    let peer_name = match store.find_peer(&id) {
        Some(peer) if peer.auto_accept => peer.display_name(),
        // Holding the key is necessary but not sufficient: the user gets the last word on
        // which of their own devices may write here unattended.
        _ => return Verdict::Refuse(Refusal::NotAllowed),
    };
    let Some(dir) = store.receive_dir_for(&id) else {
        return Verdict::Refuse(Refusal::NoDestination);
    };
    // Last, so a lane is only ever opened for a transfer that is going to happen. Refused
    // when every lane is running — or when a primary transfer started in the moment since
    // the check above, which the admission decides again under the lock.
    match fork_lanes::admit_receive(app, incoming, &id, &peer_name) {
        Ok(()) => Verdict::Accept(PathBuf::from(dir)),
        Err(_) => Verdict::Refuse(Refusal::Busy),
    }
}

/// Serves one connection the listener accepted. Runs on the connection's own task
/// (fork_lanes::spawn_receive); it becomes a lane at the moment `decide` accepts its offer.
pub async fn serve_connection(
    app: &AppHandle,
    tcp: tokio::net::TcpStream,
    ui: &LaneUi,
    incoming: Arc<Incoming>,
) -> Result<(), String> {
    // The ring as it stands when the call arrives: a code shown a moment ago must already
    // be claimable, and one just claimed must not be claimable again.
    let ring = {
        let state: State<PairedState> = app.state();
        state.key_ring()
    };
    let decider_app = app.clone();
    let claim_app = app.clone();
    let control_app = app.clone();
    paired::serve_one_with_control(
        tcp,
        &ring,
        ui,
        &move |offer: &PairedOffer| decide(&decider_app, offer, &incoming),
        &move |caller: &Caller, name: &str| {
            let state: State<PairedState> = claim_app.state();
            claim(
                &claim_app,
                &state,
                &caller.key.key,
                PairedPeer {
                    device_id: pairing::base32_encode(&caller.device_id),
                    key: String::new(),
                    name: name.to_string(),
                    os: caller.os.as_str().to_string(),
                    last_ip: None,
                    last_seen: pairing::now_secs(),
                    auto_accept: true,
                    receive_dir: None,
                    alias: None,
                },
            );
        },
        &move |offer: &PairedOffer, local_ip: IpAddr| control(&control_app, offer, local_ip),
    )
    .await
    .map_err(|e| e.to_string())
}

/// A way to see the narrow-channel dialog without waiting for an access point to misbehave:
/// started with `SHIROIKUMA_PRETEND_NARROW=1`, this device reports its downlink as the 20 MHz
/// one of 2026-11-21 until its Wi-Fi has been reconnected once. Everything else — the
/// reconnect itself included — is real.
fn pretend_narrow() -> &'static AtomicBool {
    static PRETEND: std::sync::OnceLock<AtomicBool> = std::sync::OnceLock::new();
    PRETEND.get_or_init(|| {
        AtomicBool::new(std::env::var("SHIROIKUMA_PRETEND_NARROW").is_ok_and(|v| v == "1"))
    })
}

/// Answers the requests that move no files (paired::is_control): how this device's Wi-Fi link
/// looks, reconnect it, send again what was cut. All three come from the phone's
/// narrow-channel dialog (LinkDoctor.kt), under a pair key the handshake has just proved.
///
/// The reply is `key=value` lines; `ok=0` comes with an `error=` a person can read, because
/// it is shown to one.
fn control(app: &AppHandle, offer: &PairedOffer, local_ip: IpAddr) -> Option<String> {
    let id = pairing::base32_encode(&offer.device_id);
    let peer_name = {
        let state: State<PairedState> = app.state();
        state.snapshot().find_peer(&id).map(|p| p.display_name())?
    };
    let refuse = |why: &str| Some(format!("ok=0\nerror={}\n", why));
    match offer.request {
        paired::REQUEST_LINK_STATUS => {
            let mut state = linkstate::read(local_ip);
            if pretend_narrow().load(Ordering::SeqCst) && state.wifi {
                state.rx = linkstate::Rate { mbps: 172.0, mhz: 20 };
            }
            Some(state.to_wire())
        }
        paired::REQUEST_REASSOCIATE => {
            {
                let transfer: State<Transfer> = app.state();
                let task = transfer.task.lock().unwrap_or_else(|e| e.into_inner());
                if task.is_running() || task.cancelling {
                    return refuse("A hotspot or password transfer is running on it; reconnecting its Wi-Fi would cut that.");
                }
            }
            if fork_lanes::others_active(app, &id) {
                return refuse("It has transfers running with other devices; reconnecting its Wi-Fi would cut them.");
            }
            let before = linkstate::read(local_ip);
            if !before.wifi {
                return refuse("It is not connected over Wi-Fi.");
            }
            let ui = BackgroundUi { app: app.clone() };
            ui.output(&trf!(
                "{} asked this device to reconnect its Wi-Fi: the link is narrow ({}). Reconnecting...",
                "{} がこの端末に Wi-Fi の再接続を求めました。接続の帯域が狭くなっています（{}）。再接続しています…",
                peer_name,
                before.describe()
            ));
            let iface = before.iface.clone();
            // On a thread of its own, and after a pause: the reply has to leave over the
            // very link this is about to take down.
            std::thread::spawn(move || {
                std::thread::sleep(Duration::from_millis(700));
                match linkstate::reassociate(&iface) {
                    Ok(()) => {
                        pretend_narrow().store(false, Ordering::SeqCst);
                        std::thread::sleep(Duration::from_secs(2));
                        ui.output(&trf!(
                            "Wi-Fi reconnected ({}).",
                            "Wi-Fi を再接続しました（{}）。",
                            linkstate::read(local_ip).describe()
                        ));
                    }
                    Err(e) => ui.output(&trf!("Could not reconnect the Wi-Fi: {}", "Wi-Fi を再接続できませんでした: {}", e)),
                }
            });
            Some("ok=1\n".to_string())
        }
        paired::REQUEST_RESEND => match fork_lanes::resend(app, &id, &peer_name) {
            Ok(count) => Some(format!("ok=1\nfiles={}\n", count)),
            Err(e) => refuse(&e),
        },
        _ => None,
    }
}

/// Brings the serve loop up, or takes it down, to match the store.
///
/// **Does not rebind when it is already up.** The serve loop reads the key ring afresh for
/// every connection and the presence responder for every packet, so a new pairing takes
/// effect with nothing restarted — and rebinding the TCP listener while the old one is still
/// in its 250 ms-polled accept loop hits EADDRINUSE and leaves the port dead (白い熊,
/// 2026-09-12: pairing a second device killed the desktop's listener, so every send was
/// refused; the UDP responder uses SO_REUSEADDR and survived, which is why the PC still
/// answered presence but accepted nothing). So this only ever starts a loop that is not
/// running, or stops one that should no longer run.
pub fn restart_serving(app: &AppHandle) {
    let state: State<PairedState> = app.state();
    let store = state.snapshot();
    let already = state
        .serve_cancel
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .is_some();
    if !store.should_serve() {
        stop_serving(app);
        return;
    }
    if already {
        // A code shown or a device paired while already serving: the running loops pick it
        // up on their own. Rebinding would only race the old listener for the port.
        return;
    }

    let cancel = Arc::new(AtomicBool::new(false));
    {
        let mut slot = state.serve_cancel.lock().unwrap_or_else(|e| e.into_inner());
        *slot = Some(cancel.clone());
    }

    let identity = identity_of(&store);

    // The transfer half.
    {
        let app = app.clone();
        let cancel = cancel.clone();
        tokio::spawn(async move {
            let ui = BackgroundUi { app: app.clone() };
            // The loop only accepts. Each connection gets a task of its own, so a long
            // transfer from one device never keeps the next one waiting at the door.
            let lane_app = app.clone();
            let result = paired::serve(&ui, cancel, move |tcp, addr| {
                fork_lanes::spawn_receive(lane_app.clone(), tcp, addr)
            })
            .await;
            if let Err(e) = result {
                // Port already taken is the realistic case — a second copy of the app, or
                // the phone's own listener on a shared host. Say so instead of being
                // silently unreachable, which is the failure mode this whole feature is
                // supposed to remove.
                ui.output(&trf!(
                    "Cannot receive from paired devices: {}. Port {} may be in use by another program.",
                    "ペアリング済みの端末から受信できません: {}。ポート {} を別のプログラムが使っているのかもしれません。",
                    e, PRESENCE_PORT
                ));
            }
        });
    }

    // The presence half: hold the port and answer probes. It also learns addresses for
    // free — every probe it answers came from a device that has just told us where it is.
    {
        let app = app.clone();
        let cancel = cancel.clone();
        tokio::spawn(async move {
            let ui = BackgroundUi { app: app.clone() };
            let (_interface, ip, prefix) = match local_endpoint() {
                Ok(endpoint) => endpoint,
                Err(e) => {
                    println!("[paired] not announcing: {}", e);
                    return;
                }
            };
            // The ring the responder verifies against carries the *presence* keys, derived
            // per pair key, and is rebuilt on every packet from the store as it then stands.
            let ring_app = app.clone();
            let responder = presence::PresenceResponder::new(
                Arc::new(move || {
                    let state: State<PairedState> = ring_app.state();
                    let store = state.snapshot();
                    KeyRing {
                        keys: store
                            .key_ring()
                            .keys
                            .into_iter()
                            .map(|k| PairKey {
                                key: flying_carpet_core::noise::derive_presence_key(&k.key),
                                key_id: k.key_id,
                                device_id: k.device_id,
                            })
                            .collect(),
                    }
                }),
                identity,
            );
            let watcher = cancel.clone();
            let responder_cancel = responder.cancel_handle();
            tokio::spawn(async move {
                while !watcher.load(Ordering::SeqCst) {
                    tokio::time::sleep(Duration::from_millis(250)).await;
                }
                responder_cancel.store(true, Ordering::SeqCst);
            });
            let heard = app.clone();
            if let Err(e) = responder
                .run(ip, prefix, move |peer: DiscoveredPeer| {
                    let state: State<PairedState> = heard.state();
                    // Adds a device it has not heard of before, rather than only refreshing
                    // one it has: the device that showed the code only ever *answers*
                    // probes, and this is the moment it learns who scanned it. Completing a
                    // presence exchange means holding the key, which is the only credential
                    // here — so hearing a device is exactly as good a reason to list it as
                    // finding one, and for a pending code it is what claims it.
                    let store = state.snapshot();
                    let Some(key) = pair_key_behind(&store, &peer.key) else {
                        return;
                    };
                    claim(
                        &heard,
                        &state,
                        &key,
                        PairedPeer {
                            device_id: pairing::base32_encode(&peer.device_id),
                            key: String::new(),
                            name: peer.name.clone(),
                            os: peer.os.as_str().to_string(),
                            last_ip: Some(peer.ip.to_string()),
                            last_seen: pairing::now_secs(),
                            auto_accept: true,
                            receive_dir: None,
                            alias: None,
                        },
                    );
                })
                .await
            {
                ui.output(&trf!("Presence is not running: {}", "在席確認が動いていません: {}", e));
            }
        });
    }
}

pub fn stop_serving(app: &AppHandle) {
    let state: State<PairedState> = app.state();
    let mut slot = state.serve_cancel.lock().unwrap_or_else(|e| e.into_inner());
    if let Some(cancel) = slot.take() {
        cancel.store(true, Ordering::SeqCst);
    }
}
