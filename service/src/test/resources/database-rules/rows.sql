-- One of everything, for the statements in violations.sql to spoil. Never committed.
insert into numbers (kind, year, last) values ('APPLICATION', 2099, 2);

insert into applications (id, number, association_code, submission_key, status, registered_on, decide_by) values
    ('00000000-0000-7000-8000-000000000001', 'ДЗ-2099-000001', '00000001', 'key of the first', 'IN_REVIEW', '2099-03-02', '2099-04-01'),
    ('00000000-0000-7000-8000-000000000002', 'ДЗ-2099-000002', '00000002', 'key of the second', 'IN_REVIEW', '2099-03-02', '2099-04-01');

insert into application_versions (application_id, version, submitted_at, head_last_name, head_first_name, email, phone,
    meeting_number, meeting_held_on)
values ('00000000-0000-7000-8000-000000000001', 1, '2099-03-02 10:00+02', 'Гнатюк', 'Леся', 'head@osbb.example.com',
    '+380671234567', '3/2099', '2099-02-18');

insert into application_buildings (application_id, version, position, identifier, address, floors, apartments, lifts)
values ('00000000-0000-7000-8000-000000000001', 1, 1, '99000099000000012099030200000001', 'м. Київ, вул. Прикладна, 12',
    9, 144, 4);

insert into equipment_items (application_id, version, building, position, kind, name, quantity, price_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 1, 'INVERTER', 'Гібридний інвертор 12 кВт', 1, 18500000);

insert into registry_checks (id, application_id, version, started_at)
values ('00000000-0000-7000-8000-00000000000a', '00000000-0000-7000-8000-000000000001', 1, '2099-03-02 10:00+02');

insert into registry_requests (id, check_id, operation, asked_at) values ('00000000-0000-4000-8000-00000000000b',
    '00000000-0000-7000-8000-00000000000a', 'SearchSubjects', '2099-03-02 10:00+02');

insert into registry_heads (check_id, position, last_name, first_middle_name)
values ('00000000-0000-7000-8000-00000000000a', 1, 'ГНАТЮК', 'ЛЕСЯ ОСТАПІВНА');

insert into registry_findings (check_id, code) values ('00000000-0000-7000-8000-00000000000a', 'OTHER_HEAD');

insert into building_checks (id, application_id, version, building, asked_at)
values ('00000000-0000-4000-8000-00000000000e', '00000000-0000-7000-8000-000000000001', 1, 1, '2099-03-02 10:01+02');

insert into building_findings (application_id, version, building, code)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 'OTHER_FLOORS');

insert into calculations (application_id, version, building, floors, floors_source, edition, price_kopecks,
    share_percent, cap_kopecks, amount_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 9, 'REGISTER', '2026-01-01', 18500000, 70, 60000000, 12950000);

insert into reviews (id, application_id, reviewed_at, reviewer, reviewer_name, outcome) overriding system value
values (-1, '00000000-0000-7000-8000-000000000001', '2099-03-05 10:00+02', 'ilnytskyi', 'Тарас Ільницький', 'APPROVE');

insert into defects (review_id, code, position, what, requirement, how_to_fix)
values (-1, 'HEAD', 1, 'Керівник інший.', 'Заяву подає керівник.', 'Оновіть дані в ЄДР.');

insert into suspensions (review_id, suspended_on, correct_by) values (-1, '2099-03-05', '2099-03-25');

insert into hearings (review_id, explain_by) values (-1, '2099-03-15');

insert into decisions (application_id, number, decided_on, outcome, review_id, reviewer, confirmed_by, confirmed_by_name)
values ('00000000-0000-7000-8000-000000000001', 'Р-2099-000001', '2099-03-06', 'APPROVED', -1, 'ilnytskyi', 'verbytskyi',
    'Роман Вербицький');

insert into funded_buildings (application_id, version, building, identifier, amount_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 1, '99000099000000012099030200000001', 12950000);

insert into messages (id, application_id, sent_at, text) overriding system value
values (-1, '00000000-0000-7000-8000-000000000001', '2099-03-02 10:00+02', 'Зареєстровано.');

insert into letters (id, message_id, application_id, version, subject)
values ('00000000-0000-7000-8000-00000000000f', -1, '00000000-0000-7000-8000-000000000001', 1, 'Заява');
