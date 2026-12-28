# Device Domain Model

## Overview

A `Device` is a physical smart-home appliance registered through an external provider (e.g. SwitchBot, Netatmo).
It is identified within the system by a surrogate `uuid` generated at creation time, and uniquely identified
at the provider level by the composite natural key `(provider, deviceProviderId)`.

The DB enforces this natural key via a unique constraint on `(provider, provider_id)`.

### How a device comes into existence

A device is **never created manually**: there is no registration endpoint and no user-facing "add device"
action. Devices are **discovered automatically** from the providers. The only producer of devices is the
synchronization cycle (`RefreshDevicesService`): when a provider reports a device whose natural key
`(provider, deviceProviderId)` is not yet persisted, the system mints a surrogate `uuid` and inserts it with
status `PAIRED`. See [Synchronization Flow](#synchronization-flow).

Symmetrically, a device is **never deleted**. The persistence port (`DevicesRepository`) exposes only
`create` and `update` — there is no `delete`. A device that disappears from its provider is flipped to
`DETACHED`, not removed (see lifecycle below). ❗️ This means detached devices accumulate indefinitely; there
is currently no purge/retirement path. This is an open design point, not an oversight to rely on.

---

## Device Lifecycle

A device's life is driven **entirely by provider snapshots** observed during synchronization. The `uuid` and
the natural key are immutable for the device's whole life; the only mutable lifecycle attribute is
`DeviceStatus`, which reflects the device's **last known reachability** — a reversible snapshot, not a
permanent domain event.

```mermaid
stateDiagram-v2
    [*] --> PAIRED: first seen in a provider snapshot<br/>(sync inserts it, uuid minted)

    PAIRED --> PAIRED: still in snapshot<br/>(name refreshed)
    PAIRED --> DETACHED: absent from snapshot<br/>OR provider failed to respond

    DETACHED --> PAIRED: reappears in snapshot<br/>(auto re-pair)
    DETACHED --> DETACHED: still absent<br/>OR provider still failing

    note right of DETACHED
        No terminal state: a device is never
        deleted, only flipped back and forth.
    end note
```

| Status     | Meaning |
|------------|---------|
| `PAIRED`   | The provider included this device in its latest snapshot. The device is reachable. |
| `DETACHED` | The device was absent from the provider's latest snapshot, **or the provider itself failed to respond**. The device is temporarily unreachable. |

### Key design decision: provider failure → DETACHED

If a provider fails during synchronization, its devices are treated as unreachable and marked `DETACHED`.
A provider fails when it returns a failure or when it throws an exception: the synchronization treats both
the same way, and the other providers are still synchronized.

This is intentional: the system always reflects the last confirmed state. A transient provider outage
will resolve itself on the next successful sync cycle, at which point all re-appearing devices are
automatically re-paired (`DETACHED` → `PAIRED`).

This makes `DETACHED` semantically equivalent to **OFFLINE** — a temporary, reversible condition —
rather than a permanent "removed from provider registry" state.

---

## Synchronization Flow

Triggered by `POST /devices/synchronizations` (see [devices API](../api/devices.md)).

For each registered provider:
1. Fetch the current device snapshot (`DevicesProvider.getAllDevices()`).
2. If the provider fails, its devices become `DETACHED` (treated as unreachable).
3. Compare the snapshot against persisted devices using the natural key `(provider, deviceProviderId)`.

| Outcome       | Condition | Action |
|---------------|-----------|--------|
| **New**       | Device in snapshot, not in DB for that provider | Persist with status `PAIRED` and the provider-reported `model` |
| **Updated**   | Device in snapshot and in DB for that provider | Refresh `name`, `model` and status → `PAIRED` |
| **Detached**  | Device in DB for that provider, absent from snapshot | Update status → `DETACHED` (keeps last known `model`) |

The operation is **best-effort**: a failure on a single device (e.g. a DB insert error) does not abort
the synchronization. The remaining devices are processed independently. A device whose creation or
update fails is left out of the result, so the result lists only the devices that the repository
stored. A failed update is logged with the device uuid and the failure.

The persisted `model` is **always set** (`NOT NULL`): it is populated from the provider snapshot on
every sync, for every device the provider reports (new and updated alike). Detached devices retain
their last known `model`, since the provider no longer reports them.

### Netatmo: one Smarther per home

❗️ The Netatmo integration assumes one home with one thermostat. The device sync
(`NetatmoService.getAllDevices()`) registers every module of the first Netatmo home as a
`netatmo/Smarther`, and so as a heater. `NetatmoDevicesFactory` gives every Netatmo device the `homeId`
and `roomId` of `NetatmoConfiguration`, not a room of its own, so every Smarther commands the same room.

A second module would therefore command the room of the first one. The heating evaluation turns OFF
every heater without a heatable area, so a second module left outside the areas would turn off the
room that the first one heats.

---

## Whether a heater is on

A heater is **on** when the last command it executed successfully is ON, and **off** when it is OFF. A
failed command leaves the state as it was. `HeaterCommander` sends every ON and OFF, then stores the
state in `heater_state`, so the state survives a restart of the application.

The alternative was to ask the device. It was rejected because each provider reports the state in its own
way, or does not report it, and because the value would arrive only with the first reading after the
command. The heating evaluation still asks the device for its status, but only to decide the next command.

The state is stored in PostgreSQL and not in Redis. Redis holds values that the next reading from a provider
restores, such as temperatures. Nothing restores a lost heater state until the next command, and while heating
is disabled no evaluation sends one.

- **A heater that has never executed a command has an unknown state.** It has no row, and it is not read as
  off: the dashboard would otherwise state something that nobody verified.
- **The heating of an area is on when at least one of its heaters is on.** A heater shared by several
  areas is on for all of them, whichever area required the heating. When no heater of the area is on and
  the state of one is unknown, the state of the area is unknown too.
- **A state that cannot be stored does not change the outcome of the command.** The heater did execute it.
  The error is logged, and the stored state stays the previous one until the next successful command.

The stored state differs from the real one when somebody operates the heater by hand, when a command
fails with a timeout but takes effect, and when a Smarther returns to its own schedule an hour after the
last command (see the [design notes of the heating API](../api/heating.md#design-notes)). While heating is
enabled, the next evaluation sends a new command and realigns the two.

---

## Who uses a Device, and how

Synchronization is the only **producer**. Everything else is a **consumer** of persisted devices. A consumer
that needs to talk to the physical device does **not** use the `Device` record directly: it rebuilds a live
`DeviceDriver` via the matching `ProviderDevicesFactory` (keyed by `provider`, discriminating on `model`) and
then exercises the driver's *capabilities* (`Sensor`, `BatteryPowered`, `Inspectable`, …).

The persisted **`model`** is the single source of truth: a `DeviceModelCatalog` of `DevicePrototype`s maps
each `model` to its driver type and its **roles** (`SENSOR` / `ACTUATOR`). Consumers resolve the relevant
capability from the driver itself (`driver is Sensor`) or the role from the catalog
(`catalog.rolesOf(model)`). A consumer that must know whether a device is a heater, without contacting the
provider, asks the catalog whether the driver type implements `Heater` (`catalog.isHeater(model)`): the
`ACTUATOR` role alone does not tell a heater from an air conditioner. The `features` array in the API
responses is a presentation-only projection of those roles, computed via `catalog.rolesOf(model)`.

| Consumer | Trigger | Uses the device for |
|----------|---------|---------------------|
| `RefreshDevicesService` | `POST /devices/synchronizations` (manual) | **Producer** — create / update status |
| `FetchSensorReadingsService` | `DevicesDataFetchScheduler`, cron every minute | Builds a driver per device; for `Sensor` drivers reads measurements; for `BatteryPowered` drivers stores the battery level; then publishes a home-state refresh |
| `SnapshotSensorHistoryUseCase` | `DevicesDataHistoryScheduler`, cron every 15 min | Snapshots current sensor readings into history |
| `GetDevicesService` | `GET /devices` | Lean list, filterable by `provider` / `status` / `feature` |
| `GetDeviceService` | `GET /devices/{uuid}` | Full `DeviceView` read-model: base fields + area assignments + cached `batteryLevel` |
| `GetHomeDashboardService` | `GET /home`, `GET /home/stream` | Reports an area's target temperature, and whether its heating is on, only when one of its actuators is a heater (`catalog.isHeater(model)`) |
| `InspectDeviceService` | `GET /devices/{uuid}/diagnostics` | Realtime provider truth via the `Inspectable` capability (see below) |

### Relationships held by the read-model

The lean `Device` is just the device's own fields. The `DeviceView` read-model (returned by
`GET /devices/{uuid}`, in `core/application/readmodels/devices`) adds the relationships our model holds:

- **Area assignments** (`DeviceAreaAssignment`) — a device participates in an area under a `role`
  (`SENSOR` / `ACTUATOR`). This is how a device becomes usable by area-scoped features.
- **Battery level** — last value cached by the readings fetch cycle, not part of the device identity.

Future links (heating schedules, actuator state, richer sensor history) attach here as new view fields,
keeping the device list lean.

---

## Diagnostics Passthrough (provider's truth)

During synchronization the system **normalizes** provider data at the adapter boundary
(`DevicesProvider.getAllDevices()` → `ProviderDeviceData`) and discards everything it does not model.
The diagnostics passthrough exposes the opposite: the **provider's truth**, the full unfiltered payload a
provider holds about a single device, in realtime.

See [`GET /devices/{uuid}/diagnostics`](../api/devices.md#get-devicesuuiddiagnostics). It is the sibling
of `GET /devices/{uuid}` (our persisted *view*); diagnostics is realtime-only — **never persisted nor
cached** — and intentionally surfaces provider failures rather than masking them.

### Design

- **Diagnostics is a device capability, not a provider-wide port.** A device driver opts in by implementing
  the `Inspectable` capability (`inspect(): Either<DevicesProviderFailure, String>`), sitting next to
  `fetchReadings()` / `getActuatorStatus()` — "ask *this* device about itself, now". This is distinct (ISP)
  from the sync snapshot.
- **Routing reuses `ProviderDevicesFactory`.** `InspectDeviceService` resolves the persisted device, builds
  its driver via the matching factory, and calls `inspect()` when the driver is `Inspectable`. A driver that
  is not `Inspectable` (e.g. the SwitchBot hub) yields `501 Not Implemented` — support is per device type,
  not per provider.
- **Raw `String`, not a parsed tree.** The capability returns the literal provider body, keeping the core
  free of any JSON library and avoiding a parse → re-serialize round trip that could reorder keys or drop
  fields. The controller writes it through with `Content-Type: application/json`.
- **Per-provider source.** Each driver decides which provider call(s) expose the device's realtime truth:
  - **SwitchBot** (`SwitchBotMeter`) → `GET /devices/{id}/status`, body passed through byte-for-byte.
  - **Netatmo** (`NetatmoSmarther`) → home status, from which the driver extracts **its own room** (by
    `roomId`). The integration assumes one thermostat per home: see
    [Netatmo: one Smarther per home](#netatmo-one-smarther-per-home).
