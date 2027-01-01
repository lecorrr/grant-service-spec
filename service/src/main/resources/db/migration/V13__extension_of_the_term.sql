-- The law lets an invitation to explain extend the term of the decision once, and only if it went out in time. So "once"
-- is one column of the application, and not something to count in its hearings.
alter table applications add column extended_on date;

-- Until now the first invitation always did, however late it was. What the applicant has been told stays true.
update applications set extended_on = (
    select min((r.reviewed_at at time zone 'Europe/Kyiv')::date)
    from hearings h join reviews r on r.id = h.review_id
    where r.application_id = applications.id);

grant update (extended_on) on applications to grants_app;
