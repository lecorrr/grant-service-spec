-- From the first of March 2027 on an application may be about several buildings, each with equipment of its own. So a
-- building becomes a row, and every application until now has one. The old columns go in the same step: there is one copy
-- of the service, and it is stopped while this runs, so nobody reads them any more.
create table application_buildings (
    application_id uuid not null,
    version integer not null,
    -- The place in the list of the applicant.
    position integer not null,
    -- Absent when the community has not entered the building yet.
    identifier text,
    address text not null,
    floors integer not null,
    apartments integer not null,
    lifts integer not null,
    constraint application_buildings_identity primary key (application_id, version, position),
    constraint application_buildings_of_a_version foreign key (application_id, version)
        references application_versions (application_id, version) on delete restrict,
    constraint application_buildings_counted_from_one check (position > 0),
    constraint application_buildings_named_once unique (application_id, version, identifier),
    constraint application_buildings_identifier_of_32_digits check (identifier ~ '^\d{32}$'),
    constraint application_buildings_of_a_real_size check (floors > 0 and apartments > 0 and lifts >= 0)
);

insert into application_buildings (application_id, version, position, identifier, address, floors, apartments, lifts)
select application_id, version, 1, building_identifier, address, floors, apartments, lifts from application_versions;

-- Finds the other applications for the same building.
create index application_buildings_by_identifier on application_buildings (identifier) where identifier is not null;

alter table equipment_items add column building integer not null default 1;
alter table equipment_items
    alter column building drop default,
    drop constraint equipment_items_identity,
    add constraint equipment_items_identity primary key (application_id, version, building, position),
    drop constraint equipment_items_of_a_version,
    add constraint equipment_items_of_a_building foreign key (application_id, version, building)
        references application_buildings (application_id, version, position) on delete restrict;

alter table application_versions
    drop column building_identifier,
    drop column address,
    drop column floors,
    drop column apartments,
    drop column lifts;

grant select, insert on application_buildings to grants_app;
