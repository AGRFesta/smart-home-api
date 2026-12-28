# Heating Profile Domain Model

## Overview

A **heating profile** (`HeatingProfile`) is a heating schedule with a name: one default temperature and
a set of weekly intervals. It belongs to no area and has no effect on the heating.

[`HEATING_SCHEDULE.md`](HEATING_SCHEDULE.md) owns the rules of the schedule: the days, the overlaps and
the limits of the temperatures. [`api/heating.md`](../api/heating.md#post-heatingprofiles) owns the REST
contract. This file owns the decisions that concern the profile alone.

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
