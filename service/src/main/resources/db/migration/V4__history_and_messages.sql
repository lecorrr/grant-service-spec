-- Who did what with an application, and what its applicant was told. The service can only add to both.

create table history (
    id bigint generated always as identity,
    application_id uuid not null,
    happened_at timestamptz not null,
    actor text not null,
    what text not null,
    comment text,
    constraint history_identity primary key (id),
    constraint history_of_an_application foreign key (application_id)
        references applications (id) on delete restrict
);

create index history_by_application on history (application_id, id);

create table messages (
    id bigint generated always as identity,
    application_id uuid not null,
    sent_at timestamptz not null,
    text text not null,
    -- Absent when the applicant has nothing to do.
    act_by date,
    constraint messages_identity primary key (id),
    constraint messages_to_an_applicant foreign key (application_id)
        references applications (id) on delete restrict
);

create index messages_by_application on messages (application_id, id);

grant select, insert on history, messages to grants_app;
