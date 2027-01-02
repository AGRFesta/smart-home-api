# Heating Profile Domain Model

## Overview

A **heating profile** (`HeatingProfile`) is a heating schedule with a name: one default temperature and
a set of weekly intervals. An area can **follow** one profile: the schedule of the profile then decides
the target temperature of the area. An area that follows no profile has no target temperature. A profile
that no area follows has no effect on the heating.

[`HEATING_SCHEDULE.md`](HEATING_SCHEDULE.md) owns the rules of the schedule: the days, the overlaps and
the limits of the temperatures. [`api/heating.md`](../api/heating.md#post-heatingprofiles) owns the REST
contract of the profiles, and [`api/areas.md`](../api/areas.md#put-areasareaidheating-profile) the one of
the profile that an area follows. This file owns the decisions on the profile and on the areas that
follow it.

---

## Decisions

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

### An update replaces the whole profile, for every area that follows it

The areas follow the profile itself, not a copy of its schedule, so one update changes the target of all of
them at once. An update that is rejected leaves the profile as it was. Every successful update requests a
heating evaluation, even when no area follows the profile. In that case no target changes, and the
evaluation is only an early run of the scheduled one. A check of the areas would be one more read that can
fail.

### A profile that an area follows cannot be deleted

The rejection names the areas that follow the profile, so the person knows which ones to change first. The
alternative, to delete the profile and leave its areas without one, was rejected: it would turn off the
heating of those areas as a side effect. Deleting the last area that follows a profile frees it.

A deletion requests no heating evaluation and sends no update to the dashboard, because no area uses the
deleted profile.

### The profile is the only source of the target

An area has no schedule outside the profile it follows. The alternative, a schedule that belongs to one
area, was rejected: it would be a second source of the same target temperature. An area that needs a
schedule of its own follows a profile that no other area follows.

`AreaHeatingScheduleFinder` reads the schedule for the heating evaluation, for `GET /home` and for
`GET /areas/{areaId}/heating-schedule`, so the three use the same one.

### An area without a profile does not require heating

The heaters that serve only areas without a profile receive OFF at every evaluation, also when the home
is close to freezing. Frost protection needs a profile with a low default temperature, which the area
follows.

`GET /areas/{areaId}/heating-schedule` returns for such an area a
[default structure](../api/areas.md#get-areasareaidheating-schedule) that the heating evaluation does not
apply.

### An unreadable profile is an error, not a missing one

When the profile of an area cannot be read, the read of its schedule returns an error. The alternative,
to treat the area as one without a profile, was rejected: `GET /home` would show an area with no target,
and nothing would show the problem.

---

## Persistence

A unique index on `lower(name)` applies the uniqueness, so two concurrent requests cannot store the same
name. The alternative, a lookup before the insert, was rejected because both requests can pass it.

The insert uses `ON CONFLICT DO NOTHING` and reads the number of inserted rows. A unique violation
would abort the transaction, and the commit after a returned `HeatingProfileNameConflict` could fail.

The update has no `ON CONFLICT` clause to use, so a name conflict is a unique violation that aborts the
transaction. The update runs in a nested transaction: the rollback returns to its savepoint, and the
transaction of a caller stays usable.

The profile and its intervals are stored in one transaction, on creation and on update: a failure leaves
no partial profile, and an update that fails leaves the previous one.

A read takes the profile and its intervals with two queries. A read during an update can combine the
default temperature of one version with the intervals of the other. The evaluation that the update requests
starts after the save, so it reads the new version.

A read during a deletion can return the deleted profile without its intervals, in the list or as the profile
of an area. The read of the profile of an area first takes the id of the profile. When the area then stops
following that profile, and the profile is deleted before it is read, the area appears to follow no profile,
and the evaluation sees no target for it. The evaluation that the change of the area requests starts after
the change, so it reads the current profile.

The database has no constraint on the temperatures or on equal start and end times. One stored profile
that violates a rule of the domain makes the whole list return a repository error. The alternative, to
leave that profile out of the list, was rejected because it would hide the problem.

`area_heating_profile` holds one row for each area that follows a profile. The area is the primary key,
which applies the limit of one profile. Deleting an area deletes its row.

The foreign key on the profile rejects the deletion of a profile that an area follows. The names of the
areas are read after the rejection. The alternative, a lookup before the deletion, was rejected because an
area can start to follow the profile between the two. An area can also stop following the profile between
the rejection and the read: the rejection then contains no name, and a new request can succeed.

The assignment is one insert that updates the row on conflict, and the foreign keys detect a missing area
or a missing profile. The alternative, a lookup before the insert, was rejected because the area or the
profile can be deleted between the two.
