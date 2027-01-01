-- People work from Monday to Friday. A day in this table is the other way round: a day off in the middle of the week, or
-- a Saturday to work on. Whoever is on duty writes it down (analysis/duty.md), the service only reads.
create table calendar_exceptions (
    day date not null,
    reason text not null,
    constraint calendar_exceptions_identity primary key (day)
);

grant select on calendar_exceptions to grants_app;
