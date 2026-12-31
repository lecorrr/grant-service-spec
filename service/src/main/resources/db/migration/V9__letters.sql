-- Every message is repeated by a letter. The row is written together with the message and waits here for the broker, so
-- no letter is lost between the two. The messages from before this table have none.
create table letters (
    -- The letters service knows the letter by it, however often it is asked for.
    id uuid not null default uuidv7(),
    message_id bigint not null,
    -- The version that the applicant was told about. The address is in there.
    application_id uuid not null,
    version integer not null,
    subject text not null,
    -- The last time the broker took it.
    handed_over_at timestamptz,
    finished_at timestamptz,
    outcome text,
    -- The last words of the mail server.
    reason text,
    constraint letters_identity primary key (id),
    constraint letters_one_per_message unique (message_id),
    constraint letters_repeat_a_message foreign key (message_id) references messages (id) on delete restrict,
    constraint letters_to_the_address_of_a_version foreign key (application_id, version)
        references application_versions (application_id, version) on delete restrict,
    constraint letters_known_outcome check (outcome in ('ACCEPTED', 'REFUSED', 'GIVEN_UP')),
    constraint letters_end_with_an_outcome check ((finished_at is null) = (outcome is null)),
    constraint letters_reason_of_a_failure check (reason is null or (outcome is not null and outcome <> 'ACCEPTED'))
);

create index letters_by_version on letters (application_id, version);
create index letters_unfinished on letters (id) where finished_at is null;

grant select, insert on letters to grants_app;
grant update (handed_over_at, finished_at, outcome, reason) on letters to grants_app;
