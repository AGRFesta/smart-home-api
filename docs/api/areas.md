# Resource: Areas

## POST /areas

Creates a new area.

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Request Body

```json
{ "name": "Living Room", "isIndoor": true }
```

| Field      | Type      | Required | Notes                              |
|------------|-----------|----------|------------------------------------|
| `name`     | `string`  | Yes      | Must be unique                     |
| `isIndoor` | `boolean` | No       | Defaults to `true` when omitted    |

### Response: `201 Created`

```json
{ "message": "Area 'Living Room' successfully created!", "resourceId": "<uuid>" }
```

### Response: `400 Bad Request` — name already exists

```json
{ "message": "An Area 'Living Room' already exists!" }
```

### Response: `500 Internal Server Error`

```json
{ "message": "Unable to create Area 'Living Room'!" }
```

### HTTP Status Codes

| Status | Condition                               |
|--------|-----------------------------------------|
| `201`  | Area created; body contains the new id |
| `400`  | An area with the same name exists       |
| `401`  | Missing, empty, or invalid Bearer token |
| `500`  | Persistence failure                     |

---

## GET /areas

Returns all persisted areas.

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Response: `200 OK`

```json
[
  { "uuid": "<uuid>", "name": "Living Room", "isIndoor": true },
  { "uuid": "<uuid>", "name": "Garden",      "isIndoor": false }
]
```

### Response: `500 Internal Server Error`

```json
{ "message": "Unable to retrieve areas!" }
```

### HTTP Status Codes

| Status | Condition                               |
|--------|-----------------------------------------|
| `200`  | List returned (may be empty)            |
| `401`  | Missing, empty, or invalid Bearer token |
| `500`  | Persistence failure                     |

---

## GET /areas/{id}

Returns a single area by its unique identifier.

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter | Type   | Description        |
|-----------|--------|--------------------|
| `id`      | `UUID` | The area's id      |

### Response: `200 OK`

```json
{ "uuid": "<uuid>", "name": "Living Room", "isIndoor": true }
```

### Response: `404 Not Found` — area does not exist

No response body.

### Response: `500 Internal Server Error`

```json
{ "message": "Unable to retrieve area '<id>'!" }
```

### HTTP Status Codes

| Status | Condition                               |
|--------|-----------------------------------------|
| `200`  | Area returned                           |
| `401`  | Missing, empty, or invalid Bearer token |
| `404`  | Area not found                          |
| `500`  | Persistence failure                     |

---

## PUT /areas/{id}

Updates an existing area's name and indoor flag.

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter | Type   | Description        |
|-----------|--------|--------------------|
| `id`      | `UUID` | The area's id      |

### Request Body

```json
{ "name": "Kitchen", "isIndoor": true }
```

| Field      | Type      | Required | Notes          |
|------------|-----------|----------|----------------|
| `name`     | `string`  | Yes      | Must be unique |
| `isIndoor` | `boolean` | Yes      |                |

### Response: `200 OK`

```json
{ "uuid": "<uuid>", "name": "Kitchen", "isIndoor": true }
```

### Response: `400 Bad Request` — name already taken

```json
{ "message": "An Area 'Kitchen' already exists!" }
```

### Response: `404 Not Found` — area does not exist

No response body.

### Response: `500 Internal Server Error`

```json
{ "message": "Unable to update area '<id>'!" }
```

### HTTP Status Codes

| Status | Condition                               |
|--------|-----------------------------------------|
| `200`  | Area updated; body contains updated resource |
| `400`  | Another area with the same name exists  |
| `401`  | Missing, empty, or invalid Bearer token |
| `404`  | Area not found                          |
| `500`  | Persistence failure                     |

---

## DELETE /areas/{id}

Deletes an area by its unique identifier. A successful call requests a
[heating evaluation](heating.md#evaluation-after-a-change).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter | Type   | Description        |
|-----------|--------|--------------------|
| `id`      | `UUID` | The area's id      |

### Response: `204 No Content`

Area deleted successfully. No response body.

### Response: `404 Not Found` — area does not exist

No response body.

### Response: `500 Internal Server Error`

```json
{ "message": "Unable to delete area '<id>'!" }
```

### HTTP Status Codes

| Status | Condition                               |
|--------|-----------------------------------------|
| `204`  | Area deleted successfully               |
| `401`  | Missing, empty, or invalid Bearer token |
| `404`  | Area not found                          |
| `500`  | Persistence failure                     |

---

## PUT /areas/{areaId}/sensors/{deviceId}

Assigns a device as a sensor to the given area. A successful call requests a
[heating evaluation](heating.md#evaluation-after-a-change).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter  | Type   | Description              |
|------------|--------|--------------------------|
| `areaId`   | `UUID` | The target area's id     |
| `deviceId` | `UUID` | The device to assign     |

### Response: `204 No Content`

Sensor assigned successfully (or already assigned to the same area — idempotent). No response body.

### Response: `400 Bad Request` — device is not a sensor

```json
{ "message": "Device with id '<deviceId>' is not a sensor!" }
```

### Response: `400 Bad Request` — sensor already assigned to another area

```json
{ "message": "Device with id '<deviceId>' is already assigned to another area!" }
```

### Response: `404 Not Found` — area does not exist

```json
{ "message": "Area with id '<areaId>' is missing!" }
```

### Response: `404 Not Found` — device does not exist

```json
{ "message": "Device with id '<deviceId>' is missing!" }
```

### HTTP Status Codes

| Status | Condition                                                              |
|--------|------------------------------------------------------------------------|
| `204`  | Sensor assigned (or already assigned to the same area — idempotent)   |
| `400`  | Device is not a sensor, or already assigned to a different area        |
| `401`  | Missing, empty, or invalid Bearer token                                |
| `404`  | Area or device not found                                               |
| `500`  | Persistence failure                                                    |

---

## PUT /areas/{areaId}/actuators/{deviceId}

Assigns a device as an actuator to the given area. A successful call requests a
[heating evaluation](heating.md#evaluation-after-a-change).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter  | Type   | Description              |
|------------|--------|--------------------------|
| `areaId`   | `UUID` | The target area's id     |
| `deviceId` | `UUID` | The device to assign     |

### Response: `204 No Content`

Actuator assigned successfully (or already assigned to the same area — idempotent). No response body.

### Response: `400 Bad Request` — device is not an actuator

```json
{ "message": "Device with id '<deviceId>' is not an actuator!" }
```

### Response: `404 Not Found` — area does not exist

```json
{ "message": "Area with id '<areaId>' is missing!" }
```

### Response: `404 Not Found` — device does not exist

```json
{ "message": "Device with id '<deviceId>' is missing!" }
```

### HTTP Status Codes

| Status | Condition                                                                 |
|--------|---------------------------------------------------------------------------|
| `204`  | Actuator assigned (or already assigned to the same area — idempotent)    |
| `400`  | Device is not an actuator                                                 |
| `401`  | Missing, empty, or invalid Bearer token                                   |
| `404`  | Area or device not found                                                  |
| `500`  | Persistence failure                                                       |

---

## DELETE /areas/{areaId}/sensors/{deviceId}

Unassigns a sensor from the given area (soft delete — sets `disconnectedOn` on the active assignment row).
A successful call requests a [heating evaluation](heating.md#evaluation-after-a-change).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter  | Type   | Description                      |
|------------|--------|----------------------------------|
| `areaId`   | `UUID` | The target area's id             |
| `deviceId` | `UUID` | The sensor device to unassign    |

### Response: `204 No Content`

Sensor unassigned successfully. No response body.

### Response: `404 Not Found` — area does not exist

```json
{ "message": "Area with id '<areaId>' is missing!" }
```

### Response: `404 Not Found` — device does not exist

```json
{ "message": "Device with id '<deviceId>' is missing!" }
```

### Response: `404 Not Found` — sensor has no active assignment to this area

```json
{ "message": "Sensor with id '<deviceId>' is not assigned to area '<areaId>'!" }
```

### Response: `500 Internal Server Error`

```json
{ "message": "Unable to unassign sensor '<deviceId>' from area '<areaId>'!" }
```

### HTTP Status Codes

| Status | Condition                                                |
|--------|----------------------------------------------------------|
| `204`  | Sensor unassigned successfully                           |
| `401`  | Missing, empty, or invalid Bearer token                  |
| `404`  | Area or device not found, or no active assignment exists |
| `500`  | Persistence failure                                      |

---

## DELETE /areas/{areaId}/actuators/{deviceId}

Unassigns an actuator from the given area (hard delete — removes the assignment row).
A successful call requests a [heating evaluation](heating.md#evaluation-after-a-change).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter  | Type   | Description                       |
|------------|--------|-----------------------------------|
| `areaId`   | `UUID` | The target area's id              |
| `deviceId` | `UUID` | The actuator device to unassign   |

### Response: `204 No Content`

Actuator unassigned successfully. No response body.

### Response: `404 Not Found` — area does not exist

```json
{ "message": "Area with id '<areaId>' is missing!" }
```

### Response: `404 Not Found` — device does not exist

```json
{ "message": "Device with id '<deviceId>' is missing!" }
```

### Response: `404 Not Found` — actuator has no assignment to this area

```json
{ "message": "Actuator with id '<deviceId>' is not assigned to area '<areaId>'!" }
```

### Response: `500 Internal Server Error`

```json
{ "message": "Unable to unassign actuator '<deviceId>' from area '<areaId>'!" }
```

### HTTP Status Codes

| Status | Condition                                          |
|--------|----------------------------------------------------|
| `204`  | Actuator unassigned successfully                   |
| `401`  | Missing, empty, or invalid Bearer token            |
| `404`  | Area or device not found, or no assignment exists  |
| `500`  | Persistence failure                                |

---

## GET /areas/{areaId}/heating-schedule

Returns the heating schedule for the given area. If the area has no schedule configured, returns a default empty structure.

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter | Type   | Description          |
|-----------|--------|----------------------|
| `areaId`  | `UUID` | The target area's id |

### Response: `200 OK` — schedule exists

`intervals` are always sorted by their first day of the week, then by `startTime` ascending. The
`days` of each interval are listed from `MONDAY` to `SUNDAY`.

```json
{
  "defaultTemperature": 21.5,
  "intervals": [
    {
      "temperature": 18.0,
      "startTime": "23:00",
      "endTime": "06:30",
      "days": ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"]
    }
  ]
}
```

### Response: `200 OK` — no schedule configured

```json
{
  "defaultTemperature": 20.0,
  "intervals": []
}
```

### Response: `404 Not Found` — area does not exist

```json
{ "message": "Area with id '<areaId>' is missing!" }
```

### Response: `500 Internal Server Error`

```json
{ "message": "Internal server error while retrieving heating schedule." }
```

### HTTP Status Codes

| Status | Condition                                                       |
|--------|-----------------------------------------------------------------|
| `200`  | Schedule returned (or default empty structure if none exists)   |
| `401`  | Missing, empty, or invalid Bearer token                         |
| `404`  | Area not found                                                  |
| `500`  | Persistence failure                                             |

---

## PUT /areas/{areaId}/heating-schedule

Creates or entirely replaces the heating schedule for the given area. A successful call requests a
[heating evaluation](heating.md#evaluation-after-a-change).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter | Type   | Description          |
|-----------|--------|----------------------|
| `areaId`  | `UUID` | The target area's id |

### Request Body

```json
{
  "defaultTemperature": 19.0,
  "intervals": [
    {
      "temperature": 21.0,
      "startTime": "07:00",
      "endTime": "09:00",
      "days": ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"]
    },
    {
      "temperature": 21.0,
      "startTime": "08:30",
      "endTime": "11:00",
      "days": ["SATURDAY", "SUNDAY"]
    }
  ]
}
```

| Field                     | Type       | Notes                                                                                                           |
|---------------------------|------------|-----------------------------------------------------------------------------------------------------------------|
| `defaultTemperature`      | `number`   | Celsius, from 5 to 30 included; used every day when no interval is active                                       |
| `intervals`               | `array`    | May be empty                                                                                                    |
| `intervals[].temperature` | `number`   | Celsius, from 5 to 30 included                                                                                  |
| `intervals[].startTime`   | `string`   | `HH:mm` format; included                                                                                        |
| `intervals[].endTime`     | `string`   | `HH:mm` format; excluded; may cross midnight; must not equal `startTime`                                        |
| `intervals[].days`        | `string[]` | Required; at least one of `MONDAY` … `SUNDAY`, in any case and with any surrounding spaces; repeats are ignored |

Every temperature is rounded to two decimals before the check on its limits, so `30.004` is accepted
and saved as `30`.

An interval is active only on the days it declares, in the local time zone of the home. It belongs
to the day it starts on: when `endTime` precedes `startTime` it continues into the morning after,
and an `endTime` of `00:00` ends it at midnight. Two intervals must not be active at the same moment
of the week, including across midnight and from Sunday into Monday. An interval that holds every day
lists all seven days.

### Response: `200 OK`

Returns the saved schedule, ordered as `GET` orders it: `intervals` by their first day of the week,
then by `startTime`; the `days` of each interval from `MONDAY` to `SUNDAY`, each once.

```json
{
  "defaultTemperature": 19.0,
  "intervals": [
    {
      "temperature": 21.0,
      "startTime": "07:00",
      "endTime": "09:00",
      "days": ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"]
    },
    {
      "temperature": 21.0,
      "startTime": "08:30",
      "endTime": "11:00",
      "days": ["SATURDAY", "SUNDAY"]
    }
  ]
}
```

| Field                       | Type       | Notes                              |
|-----------------------------|------------|------------------------------------|
| `defaultTemperature`        | `number`   | Celsius                            |
| `intervals[].temperature`   | `number`   | Celsius                            |
| `intervals[].startTime`     | `string`   | `HH:mm`                            |
| `intervals[].endTime`       | `string`   | `HH:mm`                            |
| `intervals[].days`          | `string[]` | From `MONDAY` to `SUNDAY`          |

### Response: `400 Bad Request` — invalid temperature or interval

The request returns `400` when at least one of these conditions holds:

- `defaultTemperature` or an `intervals[].temperature` is outside 5 to 30;
- an interval has no `days`, or its `days` is empty;
- the `days` of an interval contain `null` or a name that is not a day;
- a `startTime` or an `endTime` is not in `HH:mm` format;
- the `endTime` of an interval is equal to its `startTime`.

The schedule stays unchanged. These errors are reported before overlapping intervals and before a
missing area.

```json
{ "message": "Invalid schedule temperature 200, expected from 5 to 30 °C" }
```

```json
{ "message": "Invalid day 'FUNDAY', expected one of [MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY]" }
```

```json
{ "message": "An interval starts and ends at the same time." }
```

### Response: `422 Unprocessable Entity` — overlapping intervals

```json
{
  "type": "about:blank",
  "title": "Overlapping Intervals",
  "status": 422,
  "detail": "The provided heating intervals overlap."
}
```

### Response: `404 Not Found` — area does not exist

```json
{ "message": "Area with id '<areaId>' is missing!" }
```

### Response: `500 Internal Server Error`

```json
{ "message": "Internal server error while saving heating schedule." }
```

### HTTP Status Codes

| Status | Condition                                         |
|--------|---------------------------------------------------|
| `200`  | Schedule saved; body contains the updated resource |
| `400`  | A temperature is outside 5 to 30, or an interval has missing, empty or invalid `days`, an invalid time, or the same start and end time |
| `401`  | Missing, empty, or invalid Bearer token           |
| `404`  | Area not found                                    |
| `422`  | Two intervals are active at the same moment of the week |
| `500`  | Persistence failure                               |

---

## DELETE /areas/{areaId}/heating-schedule

Deletes the heating schedule for the given area. A successful call requests a
[heating evaluation](heating.md#evaluation-after-a-change).

### Authentication

Bearer token required. Returns `401 Unauthorized` if the token is missing or invalid.

### Path Parameters

| Parameter | Type   | Description          |
|-----------|--------|----------------------|
| `areaId`  | `UUID` | The target area's id |

### Response: `204 No Content`

Schedule deleted successfully. No response body.

### Response: `404 Not Found` — area does not exist

```json
{ "message": "Area with id '<areaId>' is missing!" }
```

### Response: `500 Internal Server Error`

```json
{ "message": "Internal server error while deleting heating schedule." }
```

### HTTP Status Codes

| Status | Condition                               |
|--------|-----------------------------------------|
| `204`  | Schedule deleted successfully           |
| `401`  | Missing, empty, or invalid Bearer token |
| `404`  | Area not found                          |
| `500`  | Persistence failure                     |

---

# Design notes

**`PUT /areas/{areaId}/heating-schedule` returns `400` for an out-of-range temperature or an interval
with the same start and end time, and `422` for overlapping intervals.** The two codes separate two
kinds of error. A `400` means that one value or one interval is invalid by itself, whatever the rest of
the request contains: a temperature outside the limits, no day, a malformed time, a start equal to its
end. A `422` means that every value is valid by itself, but the set of intervals breaks a rule of the
schedule. The decisions behind the temperature limits and the rule on start and end time are in
[HEATING_SCHEDULE.md](../domain/HEATING_SCHEDULE.md).
