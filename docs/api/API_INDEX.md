# API Index

All endpoints require authentication via Bearer token, **except** the public health probes noted
below. See [SECURITY.md](../SECURITY.md).

**A request body may carry fields the endpoint does not know: they are ignored.** Validation applies
to the fields the endpoint declares; an unknown field never causes a `400`.

| Method | Path     | Resource | Description                        |
|--------|----------|----------|------------------------------------|
| `GET`    | `/actuator/health` | [health](health.md#get-actuatorhealth) | Public health status (details when authenticated) |
| `GET`    | `/actuator/health/liveness` | [health](health.md#get-actuatorhealthliveness) | Public liveness probe (process alive) |
| `GET`    | `/actuator/health/readiness` | [health](health.md#get-actuatorhealthreadiness) | Public readiness probe (app + DB; Redis excluded) |
| `GET`    | `/actuator/info` | [health](health.md#get-actuatorinfo) | Build version (authenticated) |
| `GET`    | `/devices` | [devices](devices.md#get-devices) | List/search managed devices, filterable by provider/status/feature |
| `GET`    | `/devices/{uuid}` | [devices](devices.md#get-devicesuuid) | Per-device aggregate — base fields + current area assignments + cached battery level + open alert types |
| `GET`    | `/devices/{uuid}/diagnostics` | [devices](devices.md#get-devicesuuiddiagnostics) | Provider's realtime raw payload (passthrough, no persistence) |
| `GET`    | `/devices/{uuid}/air-conditioner` | [devices](devices.md#get-devicesuuidair-conditioner) | AC control state — power, mode, target temperature, fan speed (realtime from the provider) |
| `PATCH`  | `/devices/{uuid}/air-conditioner` | [devices](devices.md#patch-devicesuuidair-conditioner) | Drive the AC with a partial update (only provided fields change) |
| `POST`   | `/devices/synchronizations` | [devices](devices.md#post-devicessynchronizations) | Synchronise persisted devices with provider snapshot |
| `GET`    | `/providers/{provider}/diagnostics` | [providers](providers.md#get-providersproviderdiagnostics) | Run a named read-only probe against the provider's cloud, raw passthrough (diagnostic contract, no schema guarantee) |
| `GET`    | `/alerts` | [alerts](alerts.md#get-alerts) | List alerts, defaulting to currently OPEN, filterable by status |
| `GET`    | `/notifications` | [notifications](notifications.md#get-notifications) | Paginated list of the emitted alert notifications, most recent first |
| `GET`    | `/home`  | [home](home.md#get-home) | BFF dashboard — global state + areas |
| `GET`    | `/home/stream` | [home](home.md#get-homestream) | SSE stream — pushes the dashboard on every home-state change |
| `PUT`    | `/heating/enabled` | [heating](heating.md#put-heatingenabled) | Switch heating on or off (the `heating.enabled` flag); disabling turns every heater off |
| `PUT`    | `/heating/strategy` | [heating](heating.md#put-heatingstrategy) | Set the shared heating strategy (the `heating.strategy` property) |
| `POST`   | `/heating/profiles` | [heating](heating.md#post-heatingprofiles) | Create a heating profile: a schedule with a name, which areas can follow |
| `PUT`    | `/heating/profiles/{profileId}` | [heating](heating.md#put-heatingprofilesprofileid) | Replace the name and the schedule of a heating profile, for every area that follows it |
| `DELETE` | `/heating/profiles/{profileId}` | [heating](heating.md#delete-heatingprofilesprofileid) | Delete a heating profile that no area follows |
| `GET`    | `/heating/profiles` | [heating](heating.md#get-heatingprofiles) | List the heating profiles, sorted by name |
| `POST`   | `/areas` | [areas](areas.md#post-areas) | Create a new area |
| `GET`    | `/areas` | [areas](areas.md#get-areas) | List all areas |
| `GET`    | `/areas/{id}` | [areas](areas.md#get-areasid) | Get a single area by id |
| `PUT`    | `/areas/{id}` | [areas](areas.md#put-areasid) | Update an area |
| `DELETE` | `/areas/{id}` | [areas](areas.md#delete-areasid) | Delete an area |
| `PUT`    | `/areas/{areaId}/sensors/{deviceId}` | [areas](areas.md#put-areasareaidsensorsdeviceid) | Assign a device as sensor to an area |
| `DELETE` | `/areas/{areaId}/sensors/{deviceId}` | [areas](areas.md#delete-areasareaidsensorsdeviceid) | Unassign a sensor from an area |
| `PUT`    | `/areas/{areaId}/actuators/{deviceId}` | [areas](areas.md#put-areasareaidactuatorsdeviceid) | Assign a device as actuator to an area |
| `DELETE` | `/areas/{areaId}/actuators/{deviceId}` | [areas](areas.md#delete-areasareaidactuatorsdeviceid) | Unassign an actuator from an area |
| `GET`    | `/areas/{areaId}/heating-schedule` | [areas](areas.md#get-areasareaidheating-schedule) | Get the heating schedule that an area uses: the one of the profile it follows, otherwise its own |
| `PUT`    | `/areas/{areaId}/heating-schedule` | [areas](areas.md#put-areasareaidheating-schedule) | Create or replace the own heating schedule of an area |
| `DELETE` | `/areas/{areaId}/heating-schedule` | [areas](areas.md#delete-areasareaidheating-schedule) | Delete the own heating schedule of an area |
| `GET`    | `/areas/{areaId}/heating-profile` | [areas](areas.md#get-areasareaidheating-profile) | Get the id of the heating profile that an area follows |
| `PUT`    | `/areas/{areaId}/heating-profile` | [areas](areas.md#put-areasareaidheating-profile) | Make an area follow a heating profile |
| `DELETE` | `/areas/{areaId}/heating-profile` | [areas](areas.md#delete-areasareaidheating-profile) | Make an area follow no heating profile |

---

# Design notes

**Unknown request fields are ignored.** A client built against a later version of the API may send
a field that this version does not know yet. Rejecting it would break that client for no gain: the
endpoint has no use for the field. A misspelt required field is still rejected, because the field it
was meant to be is missing.
