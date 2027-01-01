-- A new day off makes a running term longer, and the service counts the terms again when it starts. Until now a term that
-- an applicant had been given could not change at all.
grant update (correct_by) on suspensions to grants_app;
grant update (explain_by) on hearings to grants_app;
