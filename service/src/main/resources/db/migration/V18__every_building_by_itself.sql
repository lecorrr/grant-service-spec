-- The register is asked about every building of an application, and each is compared and counted by itself. Until now
-- there was one, so whatever is known belongs to the first.
alter table building_checks add column building integer not null default 1;
alter table building_checks
    alter column building drop default,
    drop constraint building_checks_of_a_version,
    add constraint building_checks_about_a_building foreign key (application_id, version, building)
        references application_buildings (application_id, version, position) on delete restrict;

drop index building_checks_by_version;
create index building_checks_by_building on building_checks (application_id, version, building, asked_at);

-- What does not match between a building and its register. The findings about the association stay where they are.
create table building_findings (
    application_id uuid not null,
    version integer not null,
    building integer not null,
    code text not null,
    constraint building_findings_once_per_building primary key (application_id, version, building, code),
    constraint building_findings_about_a_building foreign key (application_id, version, building)
        references application_buildings (application_id, version, position) on delete restrict,
    constraint building_findings_known_code check (
        code in ('FLOORS_NOT_CONFIRMED', 'OTHER_FLOORS', 'BUILDING_NOT_FOUND', 'BUILDING_CANCELLED'))
);

with moved as (
    delete from registry_findings
    where code in ('FLOORS_NOT_CONFIRMED', 'OTHER_FLOORS', 'BUILDING_NOT_FOUND', 'BUILDING_CANCELLED')
    returning check_id, code)
insert into building_findings (application_id, version, building, code)
select c.application_id, c.version, 1, m.code from moved m join registry_checks c on c.id = m.check_id;

alter table registry_findings
    drop constraint registry_findings_known_code,
    add constraint registry_findings_known_code check (
        code in ('NOT_FOUND', 'NOT_ACTIVE', 'OTHER_LEGAL_FORM', 'OTHER_HEAD'));

-- A version is checked until the registers have answered, and then it is counted once.
alter table calculations
    add column application_id uuid,
    add column version integer,
    add column building integer not null default 1;
update calculations n
set application_id = c.application_id, version = c.version
from registry_checks c where c.id = n.check_id;
alter table calculations
    alter column application_id set not null,
    alter column version set not null,
    alter column building drop default,
    drop column check_id,
    add constraint calculations_one_per_building primary key (application_id, version, building),
    add constraint calculations_about_a_building foreign key (application_id, version, building)
        references application_buildings (application_id, version, position) on delete restrict;

grant select, insert on building_findings to grants_app;
