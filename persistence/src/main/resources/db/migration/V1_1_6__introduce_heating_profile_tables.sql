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
