# Home Stream (Real-Time Dashboard)

## Overview

The home stream pushes the current home dashboard to connected clients over
[Server-Sent Events](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events) (`GET /home/stream`),
so the app's home screen always shows fresh data without client-side polling.

The pushed payload is **exactly** the `HomeDashboardResponse` returned by `GET /home` — the stream reuses
`GetHomeDashboardUseCase` and the same response mapping. The one-shot `GET /home` endpoint remains available for
clients where a persistent connection is not suitable (widgets, Wear OS, one-off queries).

---

## Data Flow

```
                         ┌──────────────────────────── core ────────────────────────────┐
 polling cycle           │                                                               │
 (every minute) ───► FetchSensorReadingsService ──onRight──┐                             │
                         │                                  │                             │
 config change           │                                  ▼                             │
 (PUT /heating/…)        │                       HomeStateRefreshPublisher  (outbound port)
            ───► Set / Replace / Delete ──onRight──►        │                             │
                         │   *Service                       │                             │
                         │                                  │                             │
 heater command          │                                  │                             │
 (ON / OFF) ───► HeaterCommander ──state stored──►          │                             │
                         └──────────────────────────────────┼─────────────────────────────┘
                                                            │ publish()
                                                            ▼
                                        SpringHomeStateRefreshPublisher  (outbound adapter, app)
                                                            │ publishEvent
                                                            ▼
                                              HomeStateRefreshEvent  (in-process ApplicationEvent)
                                                            │ @EventListener
                                                            ▼
                                            HomeStreamBroadcaster  (inbound adapter, app)
                                                            │ queued for the home-stream thread
                                                            ▼
                                              GetHomeDashboardUseCase.execute()
                                                            │ broadcast
                                                            ▼
                                          all registered SseEmitter → connected clients
```

On connection, `HomeController.getHomeStream()` calls `HomeStreamBroadcaster.register()`, which registers a new
`SseEmitter` and **immediately** sends the current dashboard as the initial event.

---

## Trigger Sources

| Trigger | Published by | Frequency |
|---|---|---|
| Device polling cycle | `FetchSensorReadingsService` (on a successful `Right`) | Inherited from `DevicesDataFetchScheduler` (every minute) |
| Heating target / schedule change | `ReplaceHeatingScheduleService`, `DeleteHeatingScheduleService` | Immediately on successful save |
| Change of the heating profile an area follows | `AssignHeatingProfileToAreaService`, `RemoveHeatingProfileFromAreaService` | Immediately on successful save |
| Update of a heating profile | `UpdateHeatingProfileService` | Immediately on successful save |
| Shared strategy / heating-enabled change | `SetHeatingStrategyService`, `SetHeatingEnabledService` | Immediately on successful upsert |
| ON or OFF command executed by a heater | `HeaterCommander`, for the heating evaluation and the heating disable | Immediately, once the new state of the heater is stored; also when the command does not change the state |

A trigger only fires on the **success** path of the originating operation. If a polling cycle fails, no event is
published and clients retain their last received state.

On the polling cycle, alert evaluation runs **before** the publish (see [ALERTS.md](ALERTS.md)): the snapshot
pushed by a cycle already reflects the alert transitions that cycle produced, so polling-driven alert changes
need no dedicated trigger — they ride the existing one.

---

## Update Frequency

Stream cadence is governed entirely by the existing polling interval — **no separate timer is introduced**.
Configuration changes bypass that interval and push immediately, because a user-initiated change (e.g. raising the
heating target) must be reflected at once rather than after up to a minute. The commands to the heaters bypass it too:
the heating evaluation sends one to every heater at least every 15 minutes while heating is enabled.

A comment-only keep-alive (`: ping`) is emitted on a fixed interval (`home.stream.keep-alive-ms`, default 30 s) so
idle connections survive proxies and load balancers.

---

## Key Design Decisions

| Decision | Rationale |
|---|---|
| **Spring `ApplicationEvent` (in-process)** | Single server instance — no message broker needed. The publisher sits behind the outbound port `HomeStateRefreshPublisher`, so the delivery mechanism can be swapped (e.g. Redis Pub/Sub) if the deployment model ever changes, without touching the core. |
| **Trigger lives in the core use cases, not the scheduler** | "Readings updated ⇒ home state changed" is application logic; it belongs in `FetchSensorReadingsService`, which publishes on its own success path. The `DevicesDataFetchScheduler` stays a thin driving adapter (`cron → execute()`). This keeps a single publish path driven only by the core, and naturally satisfies "polling failure ⇒ no event". |
| **Push always, no diff** | Comparing current vs previous payload adds complexity for negligible benefit at a one-minute cadence. Clients handle idempotent updates naturally. |
| **Full payload on every event** | Stateless and simple — the client replaces its state and never merges deltas. Payload size is acceptable for a domestic home. |
| **Updates and keep-alives run on a dedicated thread** | A send blocks when a client stays connected but stops reading. On the publishing thread, that client would delay the OFF commands of a heating disable, and every operation of the single scheduler thread. The listener and the keep-alive therefore only queue a task for the `home-stream` thread of `HomeStreamBroadcaster`. |
| **One thread, not a pool** | The thread reads the dashboard and sends it before it takes the next task, so its updates reach a client in the order they were read. The initial event is the exception: the request thread reads it, so a client that connects during an update can receive an older dashboard after the initial one. The next update corrects it. The cost of one thread: a blocked client delays the updates and keep-alives of the other clients until its send fails. |
| **Private executor, not `@Async`** | ❗️ Enabling `@EnableAsync` would activate the `@Async` annotations of the schedulers, and two runs of the same operation could overlap. |
| **A client is registered before its initial dashboard is read** | A change that occurs during the read is then broadcast to that client too. The broadcast waits on the lock of the emitter, so the client receives the initial event first. |
| **Thread-safe emitter registry** | `HomeStreamBroadcaster` holds a `CopyOnWriteArrayList<SseEmitter>` because the `home-stream` thread and HTTP request threads access it concurrently; iteration during broadcast tolerates concurrent removal of dropped emitters. |
| **`GET /home` retained** | The one-shot snapshot stays for clients where a persistent connection is unsuitable. |

---

## Failure Handling

- **Dashboard fetch fails** (`GetHomeDashboardUseCase` returns `Left`): nothing is sent for that event; clients keep
  their last state.
- **Dashboard fetch throws**: the exception is logged and nothing is sent for that event. The operation that published
  the event is not affected, and the next event is processed as usual.
- **Application stops**: the queued updates live in memory and are lost. An update published during the stop is
  discarded without an exception. A client that reconnects receives the current dashboard.
- **Client disconnected / emitter timed out**: the failing `send` is caught and that emitter is removed from the
  registry; the broadcast continues to the remaining clients.
- **Emitter timeout**: configurable via `home.stream.emitter-timeout-ms` (default one hour).

---

## Configuration

| Property | Default | Meaning |
|---|---|---|
| `home.stream.emitter-timeout-ms` | `3600000` (1 h) | Server-side lifetime of an idle `SseEmitter` |
| `home.stream.keep-alive-ms` | `30000` (30 s) | Interval between keep-alive comment events |

---

## Out of Scope

- WebSocket or any bidirectional channel
- Delta/patch events (full payload only)
- Multi-instance deployment / Redis Pub/Sub (single-server assumption)
- Background push notifications (tracked separately)
