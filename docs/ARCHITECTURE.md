# BattAlert architecture

BattAlert tells you, on the phone you are holding, when another of your phones starts charging or reaches its charge threshold. It works offline: the phones talk directly over a shared Wi-Fi network or a phone's hotspot. There is no cloud, account or push service.

## Layers and packages

A single Gradle module (`:app`) with strict package boundaries. The app is small, so more modules would add build cost without a real benefit. The packages split cleanly into modules later if needed.

| Package | Responsibility | Depends on |
|---|---|---|
| `common` | Pure Kotlin helpers shared by every layer: `stateInWhileSubscribed` (standard UI-state sharing), `tickerFlow` | nothing |
| `domain` | Pure Kotlin rules and models: charging session tracker, routing and fallback policy, alert decision, LWW/HLC replication rules, retry policy, repository interfaces | nothing Android |
| `data` | Repositories, Room/DataStore, protocol, outbox sync, pairing, replication merge, LAN node orchestration | domain, platform |
| `platform` | Android data sources: battery receivers, NSD, sockets/TLS, Keystore identity, notifications, permissions, wake locks | domain models |
| `service` | `MonitoringService` (foreground service) and its controller | data, platform |
| `feature/*` | Compose screens and ViewModels (UDF: immutable `StateFlow` out, events in) | domain interfaces |
| `designsystem`, `navigation`, `di` | Theme and shared components (`LargeTitleScaffold`, `GroupedSection`, `BackButton`, `CenteredProgress`, `rememberUrlOpener`), Navigation 3 back stack, Hilt modules | |

Identifier formats (`DeviceIdentifiers`) and text limits for peer input (`FieldLimits`) live in `domain.model`, so every entry point validates the same way. ViewModels never touch Room, sockets or `Context`. Platform state they need (permissions) comes through small injected providers.

## Battery monitoring

* `BatteryMonitorDataSource` wraps the sticky `ACTION_BATTERY_CHANGED` broadcast in a `callbackFlow`. The receiver is registered only while the flow is collected, so no polling is involved.
* `PowerConnectionReceiver` is a manifest receiver for `ACTION_POWER_CONNECTED/DISCONNECTED`. These broadcasts are still delivered to manifest receivers, so plug and unplug events are caught even when the process is dead. It uses `goAsync()` with a 7-second budget and never does network I/O.
* `ChargingSessionTracker` (domain, pure) turns snapshots into events. It is fully unit-tested:
  * A session is defined by "a charger is connected", not by "the battery is charging". Phones with charge limiting report NOT_CHARGING while plugged in.
  * CHARGING_STARTED fires once per session. A reconnect within 90 s resumes the same session (loose cable).
  * Each threshold fires once per session. A jump past several thresholds fires once, for the highest. FULL at 99% counts as 100.
  * Out-of-order or older snapshots are ignored.
* `ChargingEventRecorder` runs the tracker, stores the events, updates this phone's snapshot, applies the routing plan and enqueues outbox rows, all in one Room transaction. A crash can therefore neither duplicate nor lose an event.

## Why there is a foreground service

Without a push service, nothing can wake a stopped process when another phone sends a LAN message. `ACTION_BATTERY_CHANGED` (needed to see the battery reach a threshold) also reaches only a running process. `MonitoringService` therefore:

* Is type `connectedDevice`, because it talks to the user's other phones over the network. Its prerequisite permission is `CHANGE_WIFI_MULTICAST_STATE`. Android 15 allows starting this type from `BOOT_COMPLETED`.
* Shows a minimum-importance, silent notification on its own channel, which the user can hide.
* Holds no permanent wake lock. Timed locks of at most 20 s wrap single network exchanges.
* Can be turned off in Settings. Plug and unplug are still recorded by the manifest receiver and delivered by WorkManager. Thresholds and incoming alerts then work only while the app is open.

## LAN communication

* **Discovery:** NsdManager advertises `_battalert._tcp` with TXT records `id` (a random UUID) and `v` (protocol version), plus the port. No names or hardware details are advertised. Discovery runs in bounded 15 s windows (on network change, on failed delivery, or when a screen opens), holding a `MulticastLock` only during the window. Android 14+ resolves with `registerServiceInfoCallback`; older versions use serialized `resolveService`.
* **Endpoints:** IP addresses are reachability hints only, never identity. They are learned from mDNS, from QR codes, and from every authenticated inbound connection. That keeps delivery working on networks that block multicast, once the phones have talked. The server prefers port 48231 so cached endpoints survive restarts.
* **Routing over unvalidated Wi-Fi:** when Wi-Fi has no internet, Android keeps cellular as the default network. Client sockets therefore bind to the network whose directly connected route covers the peer. A phone that hosts a hotspot uses the default factory, since its tether routes are in the local routing table.
* **Transport:** TCP with TLS 1.3 and mutual authentication. Frames are length-prefixed JSON, capped at 64 KB. One session carries a batch of request/ACK pairs. At most 8 inbound connections are handled concurrently.
* **Identity:** each install has a non-exportable EC P-256 key in Android Keystore. Trust is pinning of the key's SHA-256 fingerprint. The client pins the server, and the server authorizes the client's fingerprint at the application layer, which is what makes pairing possible. A message whose `sourceDeviceId` does not match the paired device owning that key is rejected.

## Pairing (QR)

1. Phone A creates an invitation: a 256-bit single-use token valid for 5 minutes, held in memory as a hash. Five wrong tokens invalidate it.
2. The QR code carries A's id, name, key fingerprint, local IPv4 addresses, port, token and expiry. It contains no secret beyond the short-lived token.
3. B scans and connects over TLS, pinning A's fingerprint, so a MITM on the LAN fails. B presents its own key.
4. A checks the token and expiry, and that B's claimed fingerprint equals the TLS key B proved. A stores B, introduces B to its existing members, and replies with its members, group settings and per-device settings.
5. If B already had peers, the two groups merge and each side is introduced to the other.

Trust is transitive inside the group: a paired phone may introduce or remove members. Removal is propagated and recorded as a tombstone, and the removed phone is told to forget the group. A re-pair with a newer membership version wins over an old tombstone.

## Event protocol (v1)

Envelope fields: `v`, `messageId`, `sourceDeviceId`, `destinationDeviceId`, `sentAtMs`, `body`. Body types:

| `type` | Purpose |
|---|---|
| `BATTERY_EVENT` | CHARGING_STARTED, CHARGING_STOPPED, BATTERY_THRESHOLD_REACHED, BATTERY_FULLY_CHARGED, with session id, percentage, threshold, `occurredAtMs` and per-destination `notify` |
| `DEVICE_STATUS_UPDATED` | Battery snapshot plus anti-entropy (group state, settings, members, tombstones, listen port). Also sent as DEVICE_ONLINE when the network comes up |
| `DEVICE_ACTIVE_CHANGED` | Group state (active device + versions) |
| `SETTINGS_UPDATED` | Per-device alert settings |
| `MEMBERS_UPDATED` | Added and removed members |
| `DEVICE_OFFLINE` | Best-effort goodbye when the service stops |
| `PAIR_REQUEST` / `PAIR_RESPONSE` | Pairing |

Every request gets an `ACK` (ACCEPTED / DUPLICATE / REJECTED). For alerts the ACK also says whether a notification is actually visible, which keeps delivery separate from display.

## Routing, fallback, ordering

* Every peer receives every event (for history). Only the active/on-hand device gets `notify=true`. If the active device is this phone, it alerts locally. If no valid active device is known, every phone alerts, so an event is never dropped.
* **Fallback** (configurable, default on, 2 min): if the active device has not acknowledged an alert in time, or acknowledged it but could not show it, the other phones are asked to alert. Online phones are preferred, and the charging phone is excluded.
* **Ordering and staleness:** snapshots apply only if newer, by source clock. Event age is `sentAt − occurredAt`, both from the sender's clock, so clock skew between phones does not matter. Alerts older than their TTL (15 min for started, 60 min for thresholds), or contradicted by a newer "unplugged" snapshot, are stored but not shown.
* **Replicated settings** (active device, default threshold, fallback, per-device settings, names) use last-writer-wins with a hybrid logical clock. Ties break by writer id, so concurrent active-device changes converge to the same winner on every phone.
* **Dedup:** the event id is the primary key of the event table, and notifications are keyed by event and serialized. A retransmission is ACKed as DUPLICATE and never shown twice. One notification per source phone means "fully charged" replaces "charging started".

## Outbox and retries

* Room table `outbox`, one row per (message, destination). Status messages are coalesced into one row per destination.
* Backoff is 5 s × 2ⁿ with ±20% jitter, capped at 15 min, with at most 40 attempts and a TTL (events 24 h, control messages 7 days). The backoff resets on a network change and whenever the peer contacts us.
* Delivery updates are conditional on the payload that was sent, so a coalesced status or a fallback upgrade is never overwritten by an older in-flight ACK.
* There are two runners. The service's event-driven loop sleeps until something is due, or indefinitely when nothing is pending. A unique delayed WorkManager job is the backup when the service isn't running. It has no network constraint, because WorkManager's CONNECTED check can fail on Wi-Fi without internet.

## Persistence

* Room tables: `devices` (including self and tombstones), `device_settings`, `group_state`, `battery_events`, `outbox`, `tracker_state`. The schema is exported to `app/schemas`.
* DataStore holds local-only preferences: installation id, theme, background service toggle.
* The Keystore holds the identity key. Backups are disabled (`allowBackup=false`), because a restored database without its Keystore key would be unusable.

## Key decisions

| Decision | Alternatives considered | Reason |
|---|---|---|
| LAN only, no cloud | Firebase/FCM | Requirement: must work without internet |
| `connectedDevice` FGS | No service; `dataSync` | No other way to receive LAN messages or see thresholds in the background. `dataSync` has a 6 h limit on Android 15 and can't start at boot |
| Short-lived TLS sessions | Persistent sockets/WebSocket | Fewer idle radio wakeups, simpler recovery from IP changes. Presence is inferred from recent exchanges |
| Key pinning via QR | PKI, PIN/SAS codes | No CA exists on a LAN. The QR carries the pin, which blocks MITM without the user typing anything |
| Mesh with LWW replication | Elected coordinator | No single point of failure, and any phone can change the active device |
| `ACCESS_LOCAL_NETWORK` runtime permission | NSD picker (no permission) | The picker covers only outgoing connections to a chosen service. BattAlert must accept inbound connections |
| Single module | Multi-module | Small app; packages keep the boundaries clear |
