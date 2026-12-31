-- The letters that programs of the agency have asked for. The service signs in as letters_app and may change only what is
-- named in "grant update"; the table belongs to letters_owner, who runs the migrations and nothing else.

create table letters (
    -- Its name at the broker. This is who gets to know how the letter ended.
    program text not null,
    -- Given by the program.
    id uuid not null,
    requested_at timestamptz not null,
    received_at timestamptz not null,
    recipient text,
    subject text,
    text text,
    -- How often the mail server has said "later". Each time the pause gets longer.
    delays integer not null default 0,
    -- Set before each attempt to a time after it. If the service dies in the middle, the letter is tried again then.
    next_attempt_at timestamptz,
    finished_at timestamptz,
    outcome text,
    -- Why it has not been accepted, so far or for good: mostly the last words of the mail server.
    reason text,
    -- When its program was told. If the program asks again, it is told again.
    reported_at timestamptz,
    -- From then on only the number, the times and the outcome are left.
    erased_at timestamptz,
    constraint letters_identity primary key (program, id),
    constraint letters_program_by_its_name check (program ~ '^[a-z]+$'),
    constraint letters_to_one_address check (recipient ~ '^[^@\s]+@[^@\s]+$' and length(recipient) between 3 and 254),
    constraint letters_subject_in_one_line check (subject ~ '^[^\r\n]+$' and length(subject) <= 200),
    constraint letters_text_of_a_letter check (length(text) between 1 and 20000),
    constraint letters_delays_from_zero check (delays >= 0),
    constraint letters_known_outcome check (outcome in ('ACCEPTED', 'REFUSED', 'GIVEN_UP')),
    constraint letters_end_with_an_outcome check ((finished_at is null) = (outcome is null)),
    constraint letters_tried_until_the_end check ((finished_at is null) = (next_attempt_at is not null)),
    constraint letters_reason_of_a_failure check (
        reason is null or (outcome is distinct from 'ACCEPTED' and length(reason) <= 500)),
    constraint letters_reported_after_the_end check (reported_at is null or finished_at is not null),
    constraint letters_erased_after_the_end check (erased_at is null or finished_at is not null),
    constraint letters_complete_until_erased check (
        erased_at is not null or (recipient is not null and subject is not null and text is not null)),
    constraint letters_nothing_personal_after check (
        erased_at is null or num_nonnulls(recipient, subject, text, reason) = 0)
);

create index letters_to_send on letters (next_attempt_at) where finished_at is null;
create index letters_to_report on letters (finished_at) where finished_at is not null and reported_at is null;
create index letters_to_erase on letters (finished_at) where finished_at is not null and erased_at is null;

grant select, insert on letters to letters_app;
grant update (delays, next_attempt_at, finished_at, outcome, reason, reported_at, recipient, subject, text, erased_at)
    on letters to letters_app;
grant select on flyway_schema_history to letters_app;
