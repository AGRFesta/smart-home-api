# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed
- Turn on a heater when at least one of the areas it serves requires heating, for every installation: `ECONOMY`, the default until now, no longer applies. (#338)

### Removed
- Remove `PUT` and `DELETE /areas/{areaId}/heating-schedule`, and delete the stored schedules of the areas without converting them: the target temperature of an area comes only from the heating profile it follows. An area without a profile is not heated, not even against frost: before the update, assign a profile to every heated area and back up the database, because the deletion cannot be undone. Heating profiles exist from 1.6.0: update an older installation to 1.6.0 first, and assign the profiles there. (#337)
- Remove `PUT /heating/strategy`, `globalState.strategy` from `GET /home` and `GET /home/stream`, and the settings `heating.default-strategy` and `heating.params.economy-areas-percentage`. To save energy, give the less important areas a lower target, for example through a heating profile. A version of the smart-home-ui app older than 1.5.0 cannot read `GET /home` without the field: update the app first. (#338)

## [1.6.0] - 2026-12-28

### Added
- Serve the web dashboard under `/admin` on the domain of the API; every other path still reaches the backend. (#325)
- Add `POST /heating/profiles` and `GET /heating/profiles` to create and list heating profiles: schedules with a unique name. (#330)
- Add `GET`, `PUT` and `DELETE /areas/{areaId}/heating-profile` to make an area follow a heating profile, whose schedule then replaces the area's own in the heating evaluation, in `GET /home` and in `GET /areas/{areaId}/heating-schedule`. (#331)
- Add `PUT /heating/profiles/{profileId}` to replace the name and the schedule of a heating profile, with immediate effect on every area that follows it. (#333)
- Add `DELETE /heating/profiles/{profileId}` to delete a heating profile; a profile that an area follows is rejected with `409`, and the message contains the names of those areas. (#334)
- Add `heaterOn` to each area of `GET /home` and `GET /home/stream`: whether at least one heater of the area is on, according to the last command it executed. The stream sends an update after every command that a heater executes. (#335)

### Changed
- Reject with `400` a `PUT /areas/{areaId}/heating-schedule` whose default temperature, or the temperature of any interval, is outside 5 to 30 °C. (#60)
- Bump Spring Boot 4.2.0 → 4.2.1 (Tomcat `RewriteValve` CVE). (#dependabot)

### Fixed
- Fix a client of `GET /home/stream` that stops reading, or a stream update that throws, delaying or interrupting the operation that changed the home state, such as the OFF commands of `PUT /heating/enabled`; the stream now sends its updates and keep-alives on its own thread. (#175)
- Fix `GET /home/stream` sending an older dashboard after a newer one when two changes are close together, and missing a change that occurs while a client connects. (#175)

## [1.5.0] - 2026-12-11

### Added
- Add `PUT /heating/enabled` to switch heating on or off; only a JSON boolean `enabled` is accepted. (#261)
- Add `PUT /heating/strategy` to set the shared heating strategy; only `ECONOMY` or `COMFORT` is accepted, ignoring case and surrounding spaces. (#264)

### Changed
- Make each interval of `PUT`/`GET /areas/{areaId}/heating-schedule` apply only on the days it lists in the required `intervals[].days`; an interval without days, with no day or with an unknown day is rejected with `400`, two intervals active at the same moment of the week with `422`, and a schedule saved before this change holds every day. (#269)
- Evaluate heating right after a successful change that affects it, instead of up to 15 minutes later: enabling heating, the strategy, a heating schedule, a sensor or actuator assignment, or the deletion of an area. (#267)
- Turn every registered heater off when `PUT /heating/enabled` disables heating, after any heating evaluation in progress; the response lists the heaters whose OFF failed in `failedHeaters`. (#263)

### Removed
- Remove `GET /properties/{key}`, `PUT /properties/{key}` and `POST /properties/batch`: they exposed the provider refresh tokens to any API key. `PUT /heating/enabled` and `PUT /heating/strategy` replace them for the heating settings. (#265)

### Fixed
- Fix `PUT /areas/{areaId}/heating-schedule` deleting the area's previous schedule when storing the new one fails; the failed replacement now leaves the previous schedule intact. (#317)
- Fix `POST /devices/synchronizations` listing in `updatedDevices` or `detachedDevices` a device whose update failed to be stored; such a device is now left out of the response and its failure is logged. (#310)
- Fix `GET /home` and `GET /home/stream` reporting a `heating.targetTemperature` for an area without a heater; it is now `null` there, and `heating` and `humidity` are documented as always present. (#307)
- Fix `GET /home` reporting `globalState.strategy` as `null` when the saved strategy name has surrounding spaces; it now reads the name the same way the heating evaluation does. (#264)
- Fix heaters staying on while heating is enabled: every evaluation commands every registered heater, turns OFF a heater with no heatable area, and commands each heater of an area with several heaters instead of only the first. (#262)
- Fix one unreachable Netatmo Smarther stopping the whole heating evaluation: a 5xx, a timeout, a refused connection, a non-JSON error body or a home status without rooms is now the failed outcome of that Smarther, and every other heater still receives its command. (#272)
- Fix one unreachable provider stopping `POST /devices/synchronizations`: a Netatmo 5xx, timeout, refused connection or non-JSON response, or any exception a provider throws, now marks only that provider's devices `DETACHED`, and the other providers are still synchronized. (#274)
- Fix `GET /home` and `GET /home/stream` reporting `targetTemperature` as `null` when heating is disabled or the `heating.enabled` flag cannot be read; it now returns the scheduled target whatever the flag, and `null` only means that the area has no temperature setting. (#268)
- Fix `PUT /areas/{areaId}/heating-schedule` accepting an interval that starts and ends at the same time, and returning `422` or `200` for the same intervals depending on their order; such an interval is now rejected with `400`. (#303)

### Security
- Bump Spring Boot 3.5.15 → 4.2.0 and Spring Framework 6.2 → 7.1 (Jackson, Netty, Tomcat, PostgreSQL driver, Log4j API and `spring-webmvc` CVEs); the REST contract and its JSON format are unchanged. (#266)

## [1.4.6] - 2026-07-20

### Added
- Add `GET /devices/{uuid}/air-conditioner` returning the AC control state — power, mode, target temperature, fan speed — realtime from the provider. (#252)
- Add `PATCH /devices/{uuid}/air-conditioner` driving the AC with a partial update (power, mode, target temperature, fan speed); catalog rejections map to 400 with the reason. (#252)
- Expose the hOn AC raw cloud state through `GET /devices/{uuid}/diagnostics`: the AC driver is now inspectable per device, like the SwitchBot and Netatmo drivers. (#251)
- hOn AC devices now expose the `ACTUATOR` feature in device responses. (#251)

## [1.4.5] - 2026-07-18

### Added
- Add hOn provider to the device sync: appliances are discovered as devices; the known AC models are registered in the catalog (roles arrive with the readings/commands issues). (#249)

## [1.4.4] - 2026-07-18

### Added
- Add SwitchBot (`devices`) and Netatmo (`home-status`) probes to `GET /providers/{provider}/diagnostics`. (#254)

## [1.4.3] - 2026-07-17

### Fixed
- Follow the href on the Salesforce ProgressiveLogin interstitial to reach the hOn token page;
  the flow re-fetched the interstitial itself and failed the login with "incomplete OAuth
  tokens (missing: access_token, refresh_token, id_token)". (#248)

## [1.4.2] - 2026-07-17

### Fixed
- Capture the last field of the hOn OAuth redirect fragment: the parser required a trailing
  `&`, so a done-URL ending with `id_token` failed the login with "incomplete OAuth tokens";
  the failure reason now also pinpoints which tokens are missing. (#248)

## [1.4.1] - 2026-07-17

### Fixed
- Replay Salesforce cookies whose value Ktor cannot re-encode in RAW form (spaces, commas,
  quotes) using the RFC 6265 quoted form or URL-encoding, instead of breaking the hOn login
  with an unhandled `IllegalArgumentException` (surfaced as a misleading 403). (#248)
- Return the standard `500` error body for unhandled exceptions: the container ERROR dispatch
  to `/error` was blocked by security and every unhandled failure surfaced as an empty `403`. (#248)

## [1.4.0] - 2026-07-17

### Added
- Add hOn (Haier) provider transport: Salesforce OAuth login + authenticated API client,
  behind `providers.hon.enabled`. (#247)
- Add `GET /providers/{provider}/diagnostics` endpoint running named read-only probes against the
  provider's cloud with raw passthrough (diagnostic contract, no schema guarantee); hOn probes:
  `appliance-list`, `context`, `commands`, `appliance-model`. (#248)

## [1.3.4] - 2026-07-11

### Added
- Emit `OPENED`/`REMINDER`/`RESOLVED` notifications on alert transitions: one on open, one on resolve,
  and periodic reminders while the alert stays open, at a configurable cadence
  (`alerts.notifications.reminder-interval`, default daily). Notifications are persisted and pruned
  after a configurable retention window (`alerts.notifications.retention`, default 90 days). (#194)
- Add `GET /notifications` paginated endpoint to inspect the emitted notifications. (#194)
- Open and resolve `BATTERY_LOW` alerts automatically on the polling cycle, driven by global hysteresis
  thresholds (`alerts.battery-low.trigger`/`clear`); low-battery devices now surface in `GET /alerts`
  without manual intervention. (#193)

### Changed
- Return `intervals` sorted by `startTime` ascending on `GET /areas/{areaId}/heating-schedule`,
  matching the PUT response; ordering was previously unspecified. (#232)
- Return a typed failure or a per-heater outcome report from the heating evaluation instead of
  swallowing every error in logs; the heating scheduler now logs an error when the evaluation fails. (#201)
- Surface per-area active alert types in the home dashboard as an additive `activeAlerts` field
  (`FieldResult<AlertType[]>`), on both `GET /home` and the SSE stream. (#196)
- Expose the device's open alert types as an additive `activeAlerts` field in `GET /devices/{uuid}`;
  `null` means the alert lookup failed, `[]` means no open alerts. (#196)

### Fixed
- Persist the `isIndoor` flag on `POST /areas`; the INSERT omitted the column, so every created area
  was stored as indoor regardless of the request value. (#233)

## [1.3.3] - 2026-07-03

### Changed
- Derive the `features` array on `GET /devices*` from the device `model` via the catalog; an unknown
  model yields empty `features`. Wire shape unchanged. (#222)

## [1.3.2] - 2026-07-02

## [1.3.1] - 2026-07-01

## [1.3.0] - 2026-06-30

### Added
- Add `GET /alerts` endpoint listing alerts, defaulting to the currently `OPEN` ones and filterable by
  `status`. Alerts are a stateful, idempotent, DB-persisted aggregate (at most one `OPEN` per
  type+target); no automatic evaluation or concrete rules yet. (#192)

### Changed
- ECONOMY heating now computes the demand ratio over decidable areas only (those with both a current and a
  target temperature); areas with a missing reading or target no longer dilute the ratio, and the heater
  stays OFF when no area is decidable. (#211)
- Expose `batteryLevel` (latest known battery percentage, from cache) in the `GET /devices/{uuid}` response;
  `null` when not battery-powered, not yet collected, or expired. (#191)

### Fixed
- Compare the ECONOMY demand ratio against the threshold exactly, removing the lossy scale-2 `HALF_UP`
  rounding that could turn the shared heater ON just below the threshold (e.g. 5/8 areas with
  `threshold = 0.63`). (#210)
- Report SwitchBot hub devices with the `SWITCHBOT` provider instead of `NETATMO`. (#203)

## [1.2.0] - 2026-06-14

### Added
- Add `GET /devices/{uuid}/diagnostics` endpoint returning the provider's realtime raw payload for a device
  (passthrough, no persistence): `404` unknown uuid, `502` provider failure (message surfaced), `501` when the
  device's provider has no diagnostics implementation. (#187)
- Add `GET /devices/{uuid}` endpoint returning the per-device aggregate: base fields, `createdOn`/`updatedOn`
  and current area `assignments` (role-scoped `SENSOR`/`ACTUATOR`); `404` when the device is unknown. (#186)
- Add `GET /devices` endpoint to list/search managed devices, filterable by `provider`, `status` and
  `feature` (combinable, AND semantics). (#185)
- Add public Actuator health and readiness/liveness probes (status only; component details require
  authentication) and an authenticated `GET /actuator/info` exposing the build version. (#176)

### Security
- Bump Spring Boot 3.5.14 → 3.5.15 (Tomcat, Netty, PostgreSQL driver CVEs). (#dependabot)

## [1.1.0] - 2026-06-01

### Added
- Add `GET /home/stream` SSE endpoint that pushes the full home dashboard to connected clients on every
  polling cycle or heating configuration change, replacing client-side polling on the Android home screen. (#173)

## [1.0.0] - 2026-04-16

### Added
- Introduce `docker-compose.yml` for local development. (#19)

### Security
- Bump Spring Boot 3.5.13 → 3.5.14 (Tomcat, Security, Netty, PostgreSQL driver CVEs). (#cb0f612)
