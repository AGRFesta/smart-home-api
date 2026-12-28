# Resource: Home

## GET /home

Returns the full dashboard for the BFF frontend. Aggregates global heating state and per-area
measurements. Individual fields that cannot be fetched are reported as **field failures** rather
than failing the entire request (see [FieldResult](#fieldresult)).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Response: `200 OK`

```json
{
  "globalState": {
    "heatingActive": { "type": "success", "value": true },
    "strategy":      { "type": "success", "value": "COMFORT" }
  },
  "areas": [
    {
      "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
      "name": "Living Room",
      "measurements": {
        "heating": {
          "currentTemperature": { "type": "success", "value": 21.5 },
          "targetTemperature":  { "type": "success", "value": 22.0 },
          "heaterOn":           { "type": "success", "value": true }
        },
        "humidity": {
          "relative": { "type": "success", "value": 45.5 }
        }
      },
      "activeAlerts": { "type": "success", "value": ["BATTERY_LOW"] }
    }
  ]
}
```

#### Schema

| Field | Type | Notes |
|---|---|---|
| `globalState.heatingActive` | `FieldResult<boolean>` | Whether heating is enabled: the `heating.enabled` flag, set by [`PUT /heating/enabled`](heating.md#put-heatingenabled). It does not say whether a heater is on, which `heaterOn` reports for each area; a missing flag reads as `false` |
| `globalState.strategy` | `FieldResult<"ECONOMY" \| "COMFORT" \| null>` | Shared heating strategy: the `heating.strategy` property, set by [`PUT /heating/strategy`](heating.md#put-heatingstrategy); `null` if none configured |
| `areas[].id` | `UUID` | Area identifier |
| `areas[].name` | `string` | Area display name |
| `areas[].measurements.heating` | `HeatingMeasurements` | Always present |
| `areas[].measurements.heating.currentTemperature` | `FieldResult<number \| null>` | Celsius, 2 decimal places; `null` if no reading available |
| `areas[].measurements.heating.targetTemperature` | `FieldResult<number \| null>` | Celsius, 2 decimal places. `null` if no heater is assigned to the area. Otherwise the target that the area's heating schedule gives for the current day and time in the local time zone of the home, whatever the value of `heating.enabled`: the temperature of the schedule interval active at that moment of the week, otherwise the default temperature of the schedule. The schedule is the one of the [heating profile](areas.md#put-areasareaidheating-profile) that the area follows, otherwise the area's own; `null` if the area has neither |
| `areas[].measurements.heating.heaterOn` | `FieldResult<boolean \| null>` | Whether at least one heater of the area is on: the last command it executed is ON. `null` if no heater is assigned to the area. A field failure if no heater of the area is on and the state of at least one is unknown, because it has never executed a command, or if the states cannot be read. The state is not read from the device: see [Whether a heater is on](../domain/DEVICES.md#whether-a-heater-is-on) |
| `areas[].measurements.humidity` | `HumidityMeasurements` | Always present |
| `areas[].measurements.humidity.relative` | `FieldResult<number \| null>` | Relative humidity %; `null` if no reading available |
| `areas[].activeAlerts` | `FieldResult<AlertType[]>` | Types of the `OPEN` alerts targeting the area's devices (e.g. `BATTERY_LOW`); empty array when none. A minimal projection of the [alert store](alerts.md) — for the full detail follow `GET /alerts` |

### Response: `500 Internal Server Error`

Returned only for catastrophic failures where the dashboard cannot be assembled at all
(e.g. the area list is unavailable).

```json
{ "message": "Unable to fetch home dashboard!" }
```

### HTTP Status Codes

| Status | Condition |
|--------|-----------|
| `200`  | Dashboard assembled (field failures may be present inside the payload) |
| `401`  | Missing, empty, or invalid Bearer token |
| `500`  | Catastrophic failure — dashboard could not be assembled |

---

## GET /home/stream

Opens a long-lived [Server-Sent Events](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events)
connection that pushes the **same `HomeDashboardResponse` payload** as `GET /home` whenever the home state
changes, so the client never has to poll. See [HOME_STREAM.md](../domain/HOME_STREAM.md) for the data flow and
design decisions.

`GET /home` is **not** replaced — it remains the one-shot endpoint for clients where a persistent connection is
not suitable (widgets, Wear OS, one-off queries).

### Authentication

Bearer token required, same as `GET /home`. Returns `401 Unauthorized` if the token is missing or invalid.

### Response: `200 OK`

`Content-Type: text/event-stream`. The connection stays open. Each message is a standard SSE `data:` event whose
body is a `HomeDashboardResponse` (identical schema to `GET /home`).

1. **Initial event** — sent immediately on connection, carrying the current dashboard. The client does not wait
   for the first change.
2. **Update events** — one full payload is pushed after every completed device-polling cycle and immediately
   after any heating configuration change (target temperature, heating schedule, heating profile of an area,
   content of a heating profile, shared strategy, heating enabled flag) and after every ON or OFF command that a
   heater executes.
3. **Keep-alive** — a comment-only line (`: ping`) is emitted periodically so idle connections are not closed by
   proxies or load balancers. Clients ignore comment lines automatically.

```
data:{"globalState":{...},"areas":[...]}

: ping

data:{"globalState":{...},"areas":[...]}

```

The payload is always the **full** dashboard — there are no delta/patch events. Clients replace their current
state on each event (updates are idempotent).

### HTTP Status Codes

| Status | Condition |
|--------|-----------|
| `200`  | Stream opened; initial event delivered (`text/event-stream`) |
| `401`  | Missing, empty, or invalid Bearer token |

> If a polling cycle fails, **no event is published** and connected clients simply retain their last received
> state. Emitters whose client has disconnected are dropped from the server registry automatically.

---

## FieldResult

Every failable field uses a **discriminated union** with a `type` property.

**Success**
```json
{ "type": "success", "value": <T> }
```

**Failure** — the field could not be fetched; the frontend should display a degraded state
(e.g. a warning icon) rather than treating the whole page as broken.
```json
{ "type": "failure", "error": "<reason>" }
```

Nullable values (`T | null`) inside a `FieldSuccess` carry the usual meaning:
`null` means "not configured" or "no reading yet", not a fetch error.
