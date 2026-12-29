-- What associations sent. The service signs in as grants_app, which may read and add rows, and may change only the few
-- columns named in a "grant update". These tables belong to grants_owner, who runs the migrations and nothing else.

grant usage on schema grants to grants_app;
grant select on flyway_schema_history to grants_app;

-- Numbers without gaps, as the records office needs them: a number is given back when its transaction fails.
create table numbers (
    kind text not null,
    year integer not null,
    last integer not null,
    constraint numbers_one_counter_per_kind_and_year primary key (kind, year),
    constraint numbers_known_kind check (kind in ('APPLICATION', 'DECISION')),
    constraint numbers_start_at_one check (last > 0)
);

create table applications (
    id uuid not null default uuidv7(),
    number text not null,
    association_code text not null,
    submission_key text not null,
    status text not null,
    registered_on date not null,
    decide_by date not null,
    -- Absent until whoever has the application now is reminded of the term.
    reminded_on date,
    constraint applications_identity primary key (id),
    constraint applications_unique_number unique (number),
    constraint applications_number_of_the_records check (number ~ '^ДЗ-\d{4}-\d{6}$'),
    constraint applications_association_code_of_eight_digits check (association_code ~ '^\d{8}$'),
    constraint applications_one_per_submission_key unique (association_code, submission_key),
    constraint applications_known_status check (status in (
        'REGISTERED', 'IN_REVIEW', 'SUSPENDED', 'HEARING', 'AWAITING_DECISION', 'APPROVED', 'REFUSED', 'CLOSED')),
    constraint applications_decided_after_registration check (decide_by > registered_on)
);

create unique index applications_one_live_per_association
    on applications (association_code) where status not in ('REFUSED', 'CLOSED');

create index applications_work_queue
    on applications (status, decide_by, id) where status in ('IN_REVIEW', 'AWAITING_DECISION');

-- An application is corrected by sending it anew. The earlier versions stay: a review was about one of them.
create table application_versions (
    application_id uuid not null,
    version integer not null,
    submitted_at timestamptz not null,
    head_last_name text not null,
    head_first_name text not null,
    -- Some people have none.
    head_middle_name text,
    email text not null,
    phone text not null,
    address text not null,
    floors integer not null,
    apartments integer not null,
    lifts integer not null,
    meeting_number text not null,
    meeting_held_on date not null,
    constraint application_versions_identity primary key (application_id, version),
    constraint application_versions_of_an_application foreign key (application_id)
        references applications (id) on delete restrict,
    constraint application_versions_counted_from_one check (version > 0),
    constraint application_versions_phone_in_ukraine check (phone ~ '^\+380\d{9}$'),
    constraint application_versions_of_a_building check (floors > 0 and apartments > 0 and lifts >= 0)
);

create table equipment_items (
    application_id uuid not null,
    version integer not null,
    position integer not null,
    kind text not null,
    name text not null,
    quantity integer not null,
    price_kopecks bigint not null,
    constraint equipment_items_identity primary key (application_id, version, position),
    constraint equipment_items_of_a_version foreign key (application_id, version)
        references application_versions (application_id, version) on delete restrict,
    constraint equipment_items_known_kind check (
        kind in ('INVERTER', 'BATTERY', 'GENERATOR', 'AUTOMATION', 'INSTALLATION')),
    constraint equipment_items_cost_something check (quantity > 0 and price_kopecks > 0)
);

grant select, insert on numbers, applications, application_versions, equipment_items to grants_app;
grant update (last) on numbers to grants_app;
grant update (status, decide_by, reminded_on) on applications to grants_app;
