CREATE TABLE smart_home.heating_profile (
    uuid UUID PRIMARY KEY,
    name TEXT NOT NULL,
    default_temperature NUMERIC(4, 2) NOT NULL
);

CREATE UNIQUE INDEX uq_heating_profile_name ON smart_home.heating_profile (lower(name));

CREATE TABLE smart_home.heating_profile_interval (
    uuid UUID PRIMARY KEY,
    profile_uuid UUID NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    temperature NUMERIC(4, 2) NOT NULL,
    days TEXT[] NOT NULL,

    CONSTRAINT fk_heating_profile_interval_profile
        FOREIGN KEY (profile_uuid) REFERENCES smart_home.heating_profile (uuid)
        ON DELETE CASCADE,
    CONSTRAINT chk_heating_profile_interval_days CHECK (
        cardinality(days) > 0
        AND days <@ ARRAY['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
    )
);

CREATE INDEX idx_heating_profile_interval_profile ON smart_home.heating_profile_interval (profile_uuid);

COMMENT ON TABLE smart_home.heating_profile IS
    'Heating schedules with a name. A profile belongs to no area.';
COMMENT ON COLUMN smart_home.heating_profile.name IS
    'Name of the profile, unique ignoring case. The application stores it without surrounding spaces.';
COMMENT ON COLUMN smart_home.heating_profile.default_temperature IS
    'Target in °C when no interval of the profile is active. The application enforces its limits.';
COMMENT ON COLUMN smart_home.heating_profile_interval.start_time IS
    'Start of the interval, included, in the local time of the home.';
COMMENT ON COLUMN smart_home.heating_profile_interval.end_time IS
    'End of the interval, excluded, in the local time of the home. The application enforces that it '
    'differs from start_time.';
COMMENT ON COLUMN smart_home.heating_profile_interval.temperature IS
    'Target in °C while the interval is active. The application enforces its limits.';
COMMENT ON COLUMN smart_home.heating_profile_interval.days IS
    'Days of the week on which the interval starts, by English name in upper case; at least one. '
    'An interval whose end_time precedes its start_time continues into the morning after each of these days.';

CREATE TABLE smart_home.area_heating_profile (
    area_uuid UUID PRIMARY KEY,
    profile_uuid UUID NOT NULL,

    CONSTRAINT fk_area_heating_profile_area
        FOREIGN KEY (area_uuid) REFERENCES smart_home.area (uuid)
        ON DELETE CASCADE,
    CONSTRAINT fk_area_heating_profile_profile
        FOREIGN KEY (profile_uuid) REFERENCES smart_home.heating_profile (uuid)
);

CREATE INDEX idx_area_heating_profile_profile ON smart_home.area_heating_profile (profile_uuid);

COMMENT ON TABLE smart_home.area_heating_profile IS
    'The heating profile that each area follows. An area without a row follows no profile.';
COMMENT ON COLUMN smart_home.area_heating_profile.profile_uuid IS
    'Profile the area follows. Several areas can follow the same profile.';

CREATE TABLE smart_home.heater_state (
    device_uuid UUID PRIMARY KEY,
    is_on BOOLEAN NOT NULL,

    CONSTRAINT fk_heater_state_device
        FOREIGN KEY (device_uuid) REFERENCES smart_home.device (uuid)
        ON DELETE CASCADE
);

COMMENT ON TABLE smart_home.heater_state IS
    'Whether each heater is on. A heater without a row has never executed a command, so its state is unknown.';
COMMENT ON COLUMN smart_home.heater_state.device_uuid IS
    'The heater. The application stores a row only for a device that is a heater.';
COMMENT ON COLUMN smart_home.heater_state.is_on IS
    'True when the last command that succeeded was ON, false when it was OFF. It is not read from the device.';
