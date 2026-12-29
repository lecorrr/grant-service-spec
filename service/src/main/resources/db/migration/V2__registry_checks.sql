-- What the state register was asked about an application and what it said.

-- A check is written down before the first question goes out. One without an end was cut off: the service stopped.
create table registry_checks (
    id uuid not null default uuidv7(),
    application_id uuid not null,
    version integer not null,
    started_at timestamptz not null,
    finished_at timestamptz,
    outcome text,
    name text,
    state integer,
    state_text text,
    legal_form_code text,
    legal_form_name text,
    constraint registry_checks_identity primary key (id),
    constraint registry_checks_of_a_version foreign key (application_id, version)
        references application_versions (application_id, version) on delete restrict,
    constraint registry_checks_known_outcome check (outcome in ('FOUND', 'NOT_FOUND', 'UNAVAILABLE')),
    constraint registry_checks_end_with_an_outcome check ((finished_at is null) = (outcome is null)),
    constraint registry_checks_details_of_what_was_found check (
        num_nonnulls(name, state, state_text, legal_form_code, legal_form_name)
            = case when outcome = 'FOUND' then 5 else 0 end)
);

create index registry_checks_by_application on registry_checks (application_id, id);

-- Every message, by the identifier that both sides keep in their logs.
create table registry_requests (
    id uuid not null,
    check_id uuid not null,
    operation text not null,
    asked_at timestamptz not null,
    finished_at timestamptz,
    -- Why the answer was of no use.
    failure text,
    constraint registry_requests_identity primary key (id),
    constraint registry_requests_of_a_check foreign key (check_id)
        references registry_checks (id) on delete restrict,
    constraint registry_requests_known_operation check (operation in ('SearchSubjects', 'SubjectDetail')),
    constraint registry_requests_fail_at_a_time check (failure is null or finished_at is not null)
);

create index registry_requests_by_check on registry_requests (check_id);

create table registry_heads (
    check_id uuid not null,
    position integer not null,
    last_name text not null,
    first_middle_name text not null,
    constraint registry_heads_identity primary key (check_id, position),
    constraint registry_heads_of_a_check foreign key (check_id)
        references registry_checks (id) on delete restrict
);

create table registry_findings (
    check_id uuid not null,
    code text not null,
    constraint registry_findings_once_per_check primary key (check_id, code),
    constraint registry_findings_of_a_check foreign key (check_id)
        references registry_checks (id) on delete restrict,
    constraint registry_findings_known_code check (
        code in ('NOT_FOUND', 'NOT_ACTIVE', 'OTHER_LEGAL_FORM', 'OTHER_HEAD'))
);

create table calculations (
    check_id uuid not null,
    price_kopecks bigint not null,
    share_percent integer not null,
    cap_kopecks bigint not null,
    amount_kopecks bigint not null,
    constraint calculations_one_per_check primary key (check_id),
    constraint calculations_of_a_check foreign key (check_id)
        references registry_checks (id) on delete restrict,
    constraint calculations_share_of_a_whole check (share_percent between 1 and 100),
    constraint calculations_never_above_cap_or_price check (
        amount_kopecks between 0 and least(cap_kopecks, price_kopecks)),
    constraint calculations_in_whole_hryvnias check (amount_kopecks % 100 = 0)
);

grant select, insert on registry_checks, registry_requests, registry_heads, registry_findings, calculations to grants_app;
grant update (finished_at, outcome, name, state, state_text, legal_form_code, legal_form_name)
    on registry_checks to grants_app;
grant update (finished_at, failure) on registry_requests to grants_app;
