-- How many floors the money was counted by, and who named them. Until now that was the applicant.

alter table calculations
    add column floors integer,
    add column floors_source text;

update calculations c
set floors = v.floors, floors_source = 'APPLICATION'
from registry_checks k
join application_versions v on v.application_id = k.application_id and v.version = k.version
where k.id = c.check_id;

alter table calculations
    alter column floors set not null,
    alter column floors_source set not null,
    add constraint calculations_known_floors_source check (floors_source in ('REGISTER', 'APPLICATION')),
    add constraint calculations_of_a_building check (floors > 0);
