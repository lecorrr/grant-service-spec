-- Which building an application is about, by the number that the state register of buildings gave it.

alter table application_versions
    -- Absent when the community has not entered the building yet.
    add column building_identifier text,
    add constraint application_versions_building_identifier_of_32_digits check (building_identifier ~ '^\d{32}$');
