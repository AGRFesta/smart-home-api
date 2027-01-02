# Heating API

## Evaluation after a change

The heating evaluation reads the temperatures and the targets, then commands the heaters. A heater is
turned on when at least one of the areas it serves requires heating, otherwise it is turned off. The
evaluation runs every 15 minutes. A successful call to one of these endpoints also requests an evaluation
at once:

- `PUT /heating/enabled`, when it enables heating
- `PUT /heating/profiles/{profileId}`
- `PUT` and `DELETE /areas/{areaId}/heating-profile`
- `PUT` and `DELETE /areas/{areaId}/sensors/{deviceId}`
- `PUT` and `DELETE /areas/{areaId}/actuators/{deviceId}`
- `DELETE /areas/{id}`

The response does not wait for the evaluation, and a failure of the evaluation does not change the
response. The evaluation waits for any evaluation in progress, then reads the new values. Each call
requests its own evaluation.

An area **requires heating** according to its current temperature, its target and the state of the heater:

| Current temperature                  | The area requires heating                                         |
|--------------------------------------|-------------------------------------------------------------------|
| More than 1 °C below the target      | Yes                                                               |
| Within 1 °C of the target, inclusive | Only if the heater is already on. When the state of the heater is unknown, only if the temperature is not above the target. |
| More than 1 °C above the target      | No                                                                |
| Current temperature or target missing | No                                                               |

## PUT /heating/enabled

Switches heating on or off by saving the `heating.enabled` flag. The `heating.enabled` flag decides
whether the heating evaluation drives the heaters. While the flag is `false`, the evaluation commands
no heater.

- **Enabling** requests an [evaluation after the change](#evaluation-after-a-change), which commands the
  heaters.
- **Disabling** saves the flag, then sends OFF once to every registered heater, assigned to an area or
  not. A registered heater is a persisted device whose driver is a heater. A failed OFF does not stop
  the others, and nothing retries it: the response lists it in `failedHeaters`, and the caller
  repeats the request. A repeated disable sends OFF again to every heater.
- **A disable during an evaluation** waits for the evaluation in progress to end, then sends its OFF
  commands. The heaters therefore end up off. The wait has no limit of its own: it ends when the
  provider calls of the evaluation end, each one bounded by its own timeout.

A save sends one update to the clients of [`GET /home/stream`](home.md#get-homestream), and each OFF that
succeeds sends another. [`GET /home`](home.md#get-home) reports the flag as `globalState.heatingActive`,
and whether the heaters of an area are on as `heaterOn`. A heater whose OFF failed keeps its previous state.

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Request

`Content-Type: application/json`

```json
{ "enabled": false }
```

| Field     | Description                                                     |
|-----------|-----------------------------------------------------------------|
| `enabled` | `true` enables heating, `false` disables it. A JSON boolean only. |

### Response `200 OK`

The flag is saved and, on a disable, every OFF is sent. The body repeats the saved value.

```json
{ "enabled": false }
```

When the OFF of some heaters fails, `failedHeaters` lists their uuids. The field is present only when
it is not empty.

```json
{ "enabled": false, "failedHeaters": ["3f1c9a52-6a1e-4c0b-9d7e-2b8f4e1a7c60"] }
```

| Field           | Description                                                         |
|-----------------|---------------------------------------------------------------------|
| `enabled`       | The saved value of the flag.                                        |
| `failedHeaters` | The uuids of the heaters whose OFF failed. Absent when none failed. |

### Response `400 Bad Request`

Returned when the body is not a JSON object whose `enabled` is a JSON boolean: `enabled` is missing,
`null`, a string (`"true"` included) or a number, or the body is missing, an array, or does not
begin with a JSON value. Only the first JSON value in the body is read; any text after it is
ignored. The flag keeps its previous value.

```json
{ "message": "The body must be a JSON object with a boolean 'enabled' field" }
```

### Response `415 Unsupported Media Type`

Returned when the `Content-Type` is not `application/json`.

### Response `500 Internal Server Error`

Returned when the flag cannot be saved. The flag keeps its previous value, no heater receives a
command, and the stream clients receive no update.

```json
{ "message": "Unable to save the heating.enabled flag" }
```

Returned on a disable when the flag is saved but the registered heaters cannot be read. The flag stays
`false`, the stream clients receive the update, and no heater receives OFF. Repeating the request is
safe.

```json
{ "message": "Heating disabled, but the heaters were not turned off: repeat the request" }
```

## POST /heating/profiles

Creates a heating profile: a heating schedule with a name. A profile has no effect on the heating until
an area follows it, through
[`PUT /areas/{areaId}/heating-profile`](areas.md#put-areasareaidheating-profile).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Request

`Content-Type: application/json`

```json
{
  "name": "Weekend",
  "defaultTemperature": 19.0,
  "intervals": [
    { "temperature": 21.0, "startTime": "08:00", "endTime": "23:00", "days": ["SATURDAY"] }
  ]
}
```

| Field                | Description                                                                                   |
|----------------------|-----------------------------------------------------------------------------------------------|
| `name`               | Required and not blank. Saved without surrounding spaces, then at most 100 characters, with no control characters such as a line break. Unique, ignoring case. |
| `defaultTemperature` | Celsius, from 5 to 30 included. Used every day when no interval is active.                    |
| `intervals`          | May be empty.                                                                                 |
| `intervals[].temperature` | Celsius, from 5 to 30 included.                                                          |
| `intervals[].startTime` | In `HH:mm` format, included in the interval.                                               |
| `intervals[].endTime` | In `HH:mm` format, excluded from the interval. Can cross midnight. Must not equal `startTime`. |
| `intervals[].days`   | Required. At least one of `MONDAY` … `SUNDAY`, in any case and with any surrounding spaces. Repeats are ignored. |

Every temperature is rounded to two decimals before the check on its limits, so `30.004` is accepted
and saved as `30`.

An interval is active only on the days it declares, in the local time zone of the home. It belongs
to the day it starts on: when `endTime` precedes `startTime` it continues into the morning after,
and an `endTime` of `00:00` ends it at midnight. Two intervals must not be active at the same moment
of the week, including across midnight and from Sunday into Monday. An interval that holds every day
lists all seven days.

### Response `201 Created`

The created profile. The `intervals` are sorted by their first day of the week, then by `startTime`. The
`days` of each interval are listed from `MONDAY` to `SUNDAY`, each once.

```json
{
  "id": "3f1c9a52-6a1e-4c0b-9d7e-2b8f4e1a7c60",
  "name": "Weekend",
  "defaultTemperature": 19.0,
  "intervals": [
    { "temperature": 21.0, "startTime": "08:00", "endTime": "23:00", "days": ["SATURDAY"] }
  ]
}
```

### Response `400 Bad Request`

Returned when at least one of these conditions holds:

- the name is missing or breaks a rule of the `name` field other than its uniqueness;
- `defaultTemperature` or an `intervals[].temperature` is outside 5 to 30;
- an interval has no `days`, or its `days` is empty;
- the `days` of an interval contain `null` or a name that is not a day;
- a `startTime` or an `endTime` is not in `HH:mm` format;
- the `endTime` of an interval is equal to its `startTime`.

No profile is saved. These errors are reported before overlapping intervals.

```json
{ "message": "The name of a heating profile must not be blank" }
```

```json
{ "message": "Invalid schedule temperature 200, expected from 5 to 30 °C" }
```

```json
{ "message": "Invalid day 'FUNDAY', expected one of [MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY]" }
```

```json
{ "message": "An interval starts and ends at the same time." }
```

A request without `defaultTemperature` or `intervals` also returns `400`, with the default error body of
the framework instead of a `message` written for the case.

### Response `409 Conflict`

Returned when a profile with the same name exists, ignoring case and surrounding spaces.

```json
{ "message": "A heating profile 'Antigelo' already exists!" }
```

### Response `422 Unprocessable Entity`

Returned when two intervals are active at the same moment of the week. No profile is saved.

```json
{
  "type": "about:blank",
  "title": "Overlapping Intervals",
  "status": 422,
  "detail": "The provided heating intervals overlap.",
  "instance": "/heating/profiles"
}
```

### Response `500 Internal Server Error`

Returned when the profile cannot be saved.

```json
{ "message": "Internal server error while saving the heating profile." }
```

## PUT /heating/profiles/{profileId}

Replaces the name and the schedule of a heating profile. The change applies to every area that follows
the profile. The response does not say which areas follow it.

A successful call requests an [evaluation after the change](#evaluation-after-a-change) and sends an
update to the clients of [`GET /home/stream`](home.md#get-homestream).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter   | Type   | Description                                                                              |
|-------------|--------|------------------------------------------------------------------------------------------|
| `profileId` | `UUID` | The id of a profile that [`GET /heating/profiles`](#get-heatingprofiles) lists |

### Request

`Content-Type: application/json`

The body of [`POST /heating/profiles`](#post-heatingprofiles), with every field: the request replaces the
whole profile. The name can be the one the profile already has, also with a different case.

```json
{
  "name": "Antigelo",
  "defaultTemperature": 8.0,
  "intervals": []
}
```

### Response `200 OK`

The updated profile, in the form that [`POST /heating/profiles`](#post-heatingprofiles) returns. The id
does not change.

```json
{
  "id": "8b0de0c5-52b5-4f0e-8d3c-0d9a4a3f7f11",
  "name": "Antigelo",
  "defaultTemperature": 8.0,
  "intervals": []
}
```

### Response `400 Bad Request`

Returned in the cases of [`POST /heating/profiles`](#post-heatingprofiles), and when `profileId` is not a
UUID. The profile does not change.

### Response `404 Not Found`

Returned when no profile has this id. A request that also breaks a rule of the body returns `400` or
`422` instead.

```json
{ "message": "Heating profile with id '8b0de0c5-52b5-4f0e-8d3c-0d9a4a3f7f11' is missing!" }
```

### Response `409 Conflict`

Returned when another profile has the same name, ignoring case and surrounding spaces. The profile does
not change.

```json
{ "message": "A heating profile 'Antigelo' already exists!" }
```

### Response `422 Unprocessable Entity`

Returned when two intervals are active at the same moment of the week. The profile does not change.

```json
{
  "type": "about:blank",
  "title": "Overlapping Intervals",
  "status": 422,
  "detail": "The provided heating intervals overlap.",
  "instance": "/heating/profiles/8b0de0c5-52b5-4f0e-8d3c-0d9a4a3f7f11"
}
```

### Response `500 Internal Server Error`

Returned when the profile cannot be saved. The profile does not change.

```json
{ "message": "Internal server error while saving the heating profile." }
```

## DELETE /heating/profiles/{profileId}

Deletes a heating profile that no area follows. The deletion changes no target temperature.

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter   | Type   | Description                                                                              |
|-------------|--------|------------------------------------------------------------------------------------------|
| `profileId` | `UUID` | The id of a profile that [`GET /heating/profiles`](#get-heatingprofiles) lists |

### Response `204 No Content`

The profile is deleted. No response body.

### Response `400 Bad Request`

Returned when `profileId` is not a UUID.

### Response `404 Not Found`

Returned when no profile has this id.

```json
{ "message": "Heating profile with id '8b0de0c5-52b5-4f0e-8d3c-0d9a4a3f7f11' is missing!" }
```

### Response `409 Conflict`

Returned when at least one area follows the profile. The profile is not deleted, and the areas keep
following it. The message contains the names of all these areas, sorted ignoring case.

```json
{ "message": "Heating profile with id '8b0de0c5-52b5-4f0e-8d3c-0d9a4a3f7f11' is in use by the areas: Camera, Soggiorno" }
```

The message contains no name when the last area stops following the profile during the request. The same
request can then succeed.

```json
{ "message": "Heating profile with id '8b0de0c5-52b5-4f0e-8d3c-0d9a4a3f7f11' was in use during the request, try again" }
```

### Response `500 Internal Server Error`

Returned when the profile cannot be deleted, or when the names of the areas that follow it cannot be read.
The profile is not deleted.

```json
{ "message": "Internal server error while deleting the heating profile." }
```

## GET /heating/profiles

Lists every heating profile, sorted by name ignoring case.

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Response `200 OK`

An array of profiles, each in the form that [`POST /heating/profiles`](#post-heatingprofiles) returns.
The array is empty when no profile exists.

```json
[
  {
    "id": "8b0de0c5-52b5-4f0e-8d3c-0d9a4a3f7f11",
    "name": "Antigelo",
    "defaultTemperature": 7.0,
    "intervals": []
  }
]
```

### Response `500 Internal Server Error`

Returned when the profiles cannot be read.

```json
{ "message": "Internal server error while retrieving the heating profiles." }
```

---

# Design notes

**A requested evaluation runs on its own thread.** The provider calls of an evaluation can take minutes,
and the caller of the endpoint does not need their outcome. The requests wait in memory, so a restart
loses them. The evaluation every 15 minutes then applies the change.

**Only a JSON boolean is accepted.** The shared JSON mapper converts `"true"` and `1` into a boolean.
A client that sends a string or a number has a bug, and converting its value would hide that bug.
The endpoint reads the raw JSON instead of relaxing the mapper, because the mapper serves every
other endpoint.

**A disable turns the heaters off at once.** The evaluation commands no heater while heating is
disabled. Without the OFF commands, a heater that was on would stay on until heating is enabled again.

**A disable waits for an evaluation in progress.** The evaluation and the disable take one lock. Without
it, an evaluation that read `enabled = true` could send ON after the OFF of the disable, and the heater
would stay on. The lock lives in memory, so it holds for one application instance only. When a provider
does not respond during an evaluation, the response to a disable can arrive after some minutes.

**A failed OFF is reported, not retried.** The caller sees `failedHeaters` and repeats the request.
Every request sends OFF to every heater, whatever its status, so a repeated request is safe.

**A Netatmo Smarther follows its own schedule an hour after the OFF.** Its OFF sets the room setpoint
for one hour. After that hour the Smarther returns to the schedule configured in Netatmo, outside this
system, and follows it while heating stays disabled. If that schedule heats, the Smarther heats.

**One area is enough to turn a shared heater on.** To save energy, the user lowers the target of the less
important areas, which then stop requiring heating. An area that never reaches its target, for example
because its sensor reports a temperature that is too low, keeps the heater on for every area that the
heater serves.

**A profile returns `400` for an out-of-range temperature or an interval with the same start and end time,
and `422` for overlapping intervals.** The two codes separate two kinds of error. A `400` means that one
value or one interval is invalid by itself, whatever the rest of the request contains: a temperature
outside the limits, no day, a malformed time, a start equal to its end. A `422` means that every value is
valid by itself, but the set of intervals breaks a rule of the schedule. The decisions behind the
temperature limits and the rule on start and end time are in
[HEATING_SCHEDULE.md](../domain/HEATING_SCHEDULE.md).

**The decisions on the heating profiles** are in [HEATING_PROFILE.md](../domain/HEATING_PROFILE.md).
