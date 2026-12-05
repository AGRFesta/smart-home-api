ALTER TABLE smart_home.temperature_interval
    ADD COLUMN days TEXT[] NOT NULL
        DEFAULT ARRAY['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
        CONSTRAINT chk_temperature_interval_days CHECK (
            cardinality(days) > 0
            AND days <@ ARRAY['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
        );

COMMENT ON COLUMN smart_home.temperature_interval.days IS
    'Days of the week on which the interval starts, by English name in upper case; at least one. '
    'An interval whose end_time precedes its start_time continues into the morning after each of these days. '
    'A row written without days holds every day of the week.';
