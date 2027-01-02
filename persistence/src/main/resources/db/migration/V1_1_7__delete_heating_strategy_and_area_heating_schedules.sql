DELETE FROM smart_home.property WHERE key = 'heating.strategy';

-- The schedules of the areas are deleted, not converted to heating profiles. The intervals reference the settings.
DROP TABLE smart_home.temperature_interval;
DROP TABLE smart_home.temperature_setting;
