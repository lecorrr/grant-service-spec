-- What people concluded, and the decision. Nobody may confirm what they reviewed themselves; the last table makes sure.

create table reviews (
    id bigint generated always as identity,
    application_id uuid not null,
    reviewed_at timestamptz not null,
    -- The name to sign in with, and the person's name as it was on that day.
    reviewer text not null,
    reviewer_name text not null,
    outcome text not null,
    ground_code text,
    ground_text text,
    -- For the head of the department. The applicant never sees it.
    comment text,
    constraint reviews_identity primary key (id),
    constraint reviews_with_their_reviewer unique (id, reviewer),
    constraint reviews_of_an_application foreign key (application_id)
        references applications (id) on delete restrict,
    constraint reviews_known_outcome check (outcome in ('APPROVE', 'SUSPEND', 'REFUSE')),
    constraint reviews_known_ground check (ground_code in (
        'NOT_IN_REGISTRY', 'NOT_ACTIVE', 'NOT_AN_ASSOCIATION', 'FALSE_DATA', 'EQUIPMENT_NOT_ELIGIBLE')),
    constraint reviews_ground_of_a_refusal check (
        num_nonnulls(ground_code, ground_text) = case when outcome = 'REFUSE' then 2 else 0 end)
);

create index reviews_by_application on reviews (application_id, id);

create table defects (
    review_id bigint not null,
    code text not null,
    position integer not null,
    what text not null,
    requirement text not null,
    how_to_fix text not null,
    constraint defects_once_per_review primary key (review_id, code),
    constraint defects_of_a_review foreign key (review_id) references reviews (id) on delete restrict,
    constraint defects_known_code check (code in ('HEAD', 'CONTACT', 'BUILDING', 'EQUIPMENT', 'MEETING'))
);

create table suspensions (
    review_id bigint not null,
    suspended_on date not null,
    correct_by date not null,
    constraint suspensions_one_per_review primary key (review_id),
    constraint suspensions_of_a_review foreign key (review_id) references reviews (id) on delete restrict,
    constraint suspensions_leave_time check (correct_by > suspended_on)
);

create table hearings (
    review_id bigint not null,
    explain_by date not null,
    explained_at timestamptz,
    explanation text,
    constraint hearings_one_per_review primary key (review_id),
    constraint hearings_of_a_review foreign key (review_id) references reviews (id) on delete restrict,
    constraint hearings_explained_at_a_time check ((explained_at is null) = (explanation is null))
);

create table decisions (
    application_id uuid not null,
    number text not null,
    decided_on date not null,
    outcome text not null,
    amount_kopecks bigint,
    review_id bigint not null,
    reviewer text not null,
    confirmed_by text not null,
    confirmed_by_name text not null,
    constraint decisions_one_per_application primary key (application_id),
    constraint decisions_of_an_application foreign key (application_id)
        references applications (id) on delete restrict,
    constraint decisions_unique_number unique (number),
    constraint decisions_number_of_the_records check (number ~ '^Р-\d{4}-\d{6}$'),
    constraint decisions_known_outcome check (outcome in ('APPROVED', 'REFUSED')),
    constraint decisions_amount_of_an_approval check ((outcome = 'APPROVED') = (amount_kopecks is not null)),
    constraint decisions_amount_not_below_zero check (amount_kopecks >= 0),
    constraint decisions_of_a_review foreign key (review_id, reviewer)
        references reviews (id, reviewer) on delete restrict,
    constraint decisions_confirmed_by_somebody_else check (confirmed_by <> reviewer)
);

create index decisions_by_review on decisions (review_id);

grant select, insert on reviews, defects, suspensions, hearings, decisions to grants_app;
grant update (explained_at, explanation) on hearings to grants_app;
