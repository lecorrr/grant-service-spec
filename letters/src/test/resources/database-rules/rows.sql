-- The violations change every row there is, so the rows of other tests step aside until the rollback.
delete from letters;

insert into letters (program, id, requested_at, received_at, recipient, subject, text, next_attempt_at)
values ('grants', '00000000-0000-7000-8000-000000000001', now(), now(), 'a@example.com', 'Тема', 'Текст', now());
