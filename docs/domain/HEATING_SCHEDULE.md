# Heating Schedule Domain Model

## Overview

An area's heating schedule (`AreaTemperatureSetting`) holds one **default temperature** and a set of
**intervals** (`TemperatureInterval`). Each interval has a start time, an end time, a temperature and
the **days of the week** on which it starts. The target temperature of an area at a given moment is
the temperature of the interval active at that moment of the week, otherwise the default temperature.

An area that follows a heating profile uses the schedule of the profile in place of its own.
[`HEATING_PROFILE.md`](HEATING_PROFILE.md) owns that rule.

The heating evaluation and `GET /home` ask for the target at the current day and time.
[`api/areas.md`](../api/areas.md#put-areasareaidheating-schedule) owns the REST contract of the
schedule; this file owns the decisions behind the model.

---

## Decisions

### An interval belongs to the day it starts on

An interval with `endTime` before `startTime` continues into the morning after each of its days:
`23:00 – 07:00` on Friday is active from Friday 23:00 to Saturday 07:00, and not on Friday morning.
An `endTime` of `00:00` ends the interval at midnight, so `22:00 – 00:00` on Friday ends at the start
of Saturday.

The alternative was to split a night at midnight into two intervals, one per day. It was rejected
because one night would then take two intervals with different days, and the person who writes the
schedule thinks of "Friday night" as one span.

### One default temperature holds the whole week

The default temperature applies whenever no interval is active, on every day. The differences
between days are expressed by the intervals alone. The alternative, a default per day, was not taken:
seven defaults would make every schedule longer to write, while one interval with the right days
expresses the same difference.

### Two intervals must not be active at the same moment of the week

The overlap check maps every interval onto the timeline of the week, in minutes from Monday 00:00,
one span per declared day. A span that passes Sunday midnight continues from Monday 00:00. Two spans
overlap when one starts before the other ends; the end is excluded, so `23:00 – 07:00` on Friday and
`07:00 – 09:00` on Saturday do not overlap.

The alternative was to compare the times of two intervals only when they share a day. It was rejected
because it misses a night that runs into the next day: `23:00 – 07:00` on Friday and `06:00 – 09:00`
on Saturday share no day, yet both are active on Saturday at 06:30.

A schedule with an overlap is rejected as a whole, so the target at any moment is never ambiguous.

### Every interval declares its days

`days` is a non-empty set of `java.time.DayOfWeek`, and the domain rejects an interval without one. An
interval that holds every day lists all seven days. The alternative, reading an interval without days
as "every day", was rejected: a request that forgets the field would silently heat every day of the
week.

### An interval that starts and ends at the same time is rejected

An interval such as `07:00 – 07:00` covers no minute, because its end is excluded, so it is never
active. A schedule that contains one is rejected as a whole, before the overlap check. The
alternative, to ignore such an interval in the overlap check, was rejected: an interval that covers
no minute is almost certainly a mistake of the person who writes the schedule. `07:00 – 07:00` does
not mean "the whole day"; the default temperature, or two intervals, express a whole day.

The constructor of `TemperatureInterval` applies this rule, as it applies the rule on days, so such an
interval cannot exist in the domain. The database has no constraint on the two times: a row inserted
by hand with the same start and end time makes every read of that schedule return a repository error,
the heating evaluation included.

### Every temperature of a schedule is from 5 to 30 °C

The limits, both included, apply to the default temperature and to the temperature of each interval. A
schedule with one temperature outside them is rejected as a whole. The rule catches a typing error: with
`200` in place of `20.0` the area never reaches its target, and with `2` in place of `20` the home stays
cold.

- **5 °C** still allows frost protection in an empty home. A lower limit was rejected as unsafe: the
  hysteresis of 1 °C lets heating start only more than one degree below the target, and the pipes can be
  colder than the air the sensor measures.
- **30 °C** is already above the normal use of a home.

The minimum does not follow the 7 °C that the Smarther thermostat uses as its setpoint when off, because
that value belongs to the device and not to the domain. The limits belong to the schedule and not to
`Temperature`, which also holds sensor readings and the target of an air conditioner.

The constructors of `AreaTemperatureSetting`, `TemperatureInterval` and `HeatingProfile`
([HEATING_PROFILE.md](HEATING_PROFILE.md)) apply this rule. The database has
no constraint on the temperatures: a stored row outside the limits, whatever wrote it, makes every read
of that schedule return a repository error, the heating evaluation included. Replacing or deleting the
schedule through the API removes such a row.

### The days are read in the local time zone of the home

The current day and time come from the `TimeProvider` outbound port, in the zone of the application
clock. A schedule therefore follows the wall clock of the home, including daylight saving time changes.

### The schedule is presented in week order

A read returns the intervals sorted by their first day of the week, then by start time, and the days
of each interval from Monday to Sunday. The order is the one a person reads a weekly plan in.

---

## Persistence

`temperature_interval.days` is a `TEXT[]` of day names, with a `CHECK` that allows only the seven
names and at least one of them. The column default is the whole week: a row inserted without days
holds every day.

The alternative storages were a bitmask and a child table of days. The array was chosen because a
reader of the table sees the day names directly, and one row still holds one interval.
