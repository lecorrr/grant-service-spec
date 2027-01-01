-- One decision gives money to every building of an application, and no building gets it twice. What the decision gives
-- altogether is the sum of its rows and stands nowhere else.
alter table decisions add constraint decisions_with_their_outcome unique (application_id, outcome);

create table funded_buildings (
    application_id uuid not null,
    version integer not null,
    building integer not null,
    -- As in the application. A rule about two applications needs it here.
    identifier text,
    amount_kopecks bigint not null,
    -- The same word in every row, so that the reference below leads to an approval and never to a refusal.
    outcome text not null default 'APPROVED',
    constraint funded_buildings_once_per_decision primary key (application_id, building),
    constraint funded_buildings_only_once unique (identifier),
    constraint funded_buildings_identifier_of_32_digits check (identifier ~ '^\d{32}$'),
    constraint funded_buildings_not_below_zero check (amount_kopecks >= 0),
    constraint funded_buildings_of_an_application foreign key (application_id, version, building)
        references application_buildings (application_id, version, position) on delete restrict,
    constraint funded_buildings_approved check (outcome = 'APPROVED'),
    constraint funded_buildings_by_a_decision foreign key (application_id, outcome)
        references decisions (application_id, outcome) on delete restrict
);

-- Until now every application had one building.
insert into funded_buildings (application_id, version, building, identifier, amount_kopecks)
select d.application_id, v.version, 1, d.building_identifier, d.amount_kopecks
from decisions d
join (select application_id, max(version) as version from application_versions group by application_id) v
    on v.application_id = d.application_id
where d.outcome = 'APPROVED';

-- The rules about both go with them.
alter table decisions
    drop column amount_kopecks,
    drop column building_identifier;

grant select, insert on funded_buildings to grants_app;
