-- What the state register of buildings was asked about an application and what it said.

-- One question is one message, so the identifier of the check is the one that both sides keep in their logs. It is
-- written down before the message goes out. A check without an end was cut off: the service stopped, or the day was over.
create table building_checks (
    id uuid not null,
    application_id uuid not null,
    version integer not null,
    asked_at timestamptz not null,
    finished_at timestamptz,
    outcome text,
    -- Why the answer was of no use.
    failure text,
    status text,
    address text,
    -- Above the ground. Absent where the community has not entered them.
    floors integer,
    constraint building_checks_identity primary key (id),
    constraint building_checks_of_a_version foreign key (application_id, version)
        references application_versions (application_id, version) on delete restrict,
    constraint building_checks_known_outcome check (outcome in ('FOUND', 'NOT_FOUND', 'UNAVAILABLE')),
    constraint building_checks_end_with_an_outcome check ((finished_at is null) = (outcome is null)),
    constraint building_checks_failure_of_no_answer check (
        (failure is not null) = (outcome is not distinct from 'UNAVAILABLE')),
    constraint building_checks_details_of_what_was_found check (
        num_nonnulls(status, address) = case when outcome = 'FOUND' then 2 else 0 end),
    constraint building_checks_floors_of_what_was_found check (floors is null or outcome = 'FOUND'),
    constraint building_checks_known_status check (status in ('ACTIVE', 'CANCELLED')),
    constraint building_checks_of_a_building check (floors > 0)
);

create index building_checks_by_version on building_checks (application_id, version, asked_at);

grant select, insert on building_checks to grants_app;
grant update (finished_at, outcome, failure, status, address, floors) on building_checks to grants_app;

-- The findings of both registers belong to one round of checks, and the one that began it is that of ЄДР.
alter table registry_findings
    drop constraint registry_findings_known_code,
    add constraint registry_findings_known_code check (code in (
        'NOT_FOUND', 'NOT_ACTIVE', 'OTHER_LEGAL_FORM', 'OTHER_HEAD',
        'FLOORS_NOT_CONFIRMED', 'OTHER_FLOORS', 'BUILDING_NOT_FOUND', 'BUILDING_CANCELLED'));
