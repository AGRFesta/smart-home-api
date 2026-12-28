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
