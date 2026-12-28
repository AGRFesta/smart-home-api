# Heating Profile Domain Model

## Overview

A **heating profile** (`HeatingProfile`) is a heating schedule with a name: one default temperature and
a set of weekly intervals. An area can **follow** one profile: the schedule of the profile then decides
the target temperature of the area. A profile that no area follows has no effect on the heating.

[`HEATING_SCHEDULE.md`](HEATING_SCHEDULE.md) owns the rules of the schedule: the days, the overlaps and
the limits of the temperatures. [`api/heating.md`](../api/heating.md#post-heatingprofiles) owns the REST
contract of the profiles, and [`api/areas.md`](../api/areas.md#put-areasareaidheating-profile) the one of
the profile that an area follows. This file owns the decisions on the profile and on the areas that
follow it.

---

## Decisions

### A profile follows the same rules as the schedule of an area

A profile reuses `TemperatureInterval`, the overlap check and the temperature limits. A second set of
rules would let a profile hold a schedule that an area rejects.

### The name is unique, ignoring case

A person chooses a profile by its name, and cannot tell "Antigelo" from "antigelo" in a list. The name
keeps the case the person wrote, and loses its surrounding spaces. `HeatingProfileName` rejects a blank
name.

### The name has at most 100 characters and no control characters

PostgreSQL rejects a NUL character, and a name too long for the unique index. Without the two rules, a
wrong name would return a repository error instead of an error the person can correct.

### The list is sorted by name, ignoring case

The order compares the letters without the rules of a language: a name that starts with an accented
letter comes after the names that start with `Z`.

### An area follows at most one profile

Assigning a profile replaces the one the area follows, so its target is never ambiguous. The previous
profile is not remembered. Several areas can follow the same profile.

### The profile prevails over the area's own schedule

An area that follows a profile uses only the schedule of the profile, default temperature included. Its
own schedule stays stored, so removing the profile brings it back into use. An area with neither has no
target. `AreaHeatingScheduleFinder` applies this rule for the heating evaluation, for `GET /home` and for
`GET /areas/{areaId}/heating-schedule`, so the three use the same schedule.

An area with neither is the exception: `GET /areas/{areaId}/heating-schedule` returns a
[default structure](../api/areas.md#get-areasareaidheating-schedule) that the heating evaluation does not
apply.

### An unreadable profile never falls back to the own schedule

When the profile of an area cannot be read, the read of its schedule returns an error. The alternative,
to use the own schedule, was rejected: the area would heat to a target that the person replaced, and
nothing would show the problem.

---

## Persistence

A unique index on `lower(name)` applies the uniqueness, so two concurrent requests cannot store the same
name. The alternative, a lookup before the insert, was rejected because both requests can pass it.

The insert uses `ON CONFLICT DO NOTHING` and reads the number of inserted rows. A unique violation
would abort the transaction, and the commit after a returned `HeatingProfileNameConflict` could fail.

The profile and its intervals are stored in one transaction: a failure leaves no partial profile.

The database has no constraint on the temperatures or on equal start and end times. One stored profile
that violates a rule of the domain makes the whole list return a repository error. The alternative, to
leave that profile out of the list, was rejected because it would hide the problem.

`area_heating_profile` holds one row for each area that follows a profile. The area is the primary key,
which applies the limit of one profile. Deleting an area deletes its row. The database rejects the
deletion of a profile that an area follows, because that area would lose its target without a warning.

The assignment is one insert that updates the row on conflict, and the foreign keys detect a missing area
or a missing profile. The alternative, a lookup before the insert, was rejected because the area or the
profile can be deleted between the two.
