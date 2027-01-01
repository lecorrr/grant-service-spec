-- Who still asks in version 1 of the API. This table goes away together with that version.
create table version1_callers (
    -- The code of an association or the name that an employee signs in with.
    caller text not null,
    last_call_on date not null,
    constraint version1_callers_identity primary key (caller)
);

grant select, insert on version1_callers to grants_app;
grant update (last_call_on) on version1_callers to grants_app;
