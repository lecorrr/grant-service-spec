-- numbers_one_counter_per_kind_and_year
insert into numbers (kind, year, last) values ('APPLICATION', 2099, 1)

-- numbers_known_kind
update numbers set kind = 'LETTER' where year = 2099

-- numbers_start_at_one
update numbers set last = 0 where year = 2099

-- applications_unique_number
update applications set number = 'ДЗ-2099-000001' where association_code = '00000002'

-- applications_number_of_the_records
update applications set number = 'ДЗ-2099-1' where association_code = '00000001'

-- applications_association_code_of_eight_digits
update applications set association_code = '1234567' where association_code = '00000001'

-- applications_one_per_submission_key
insert into applications (number, association_code, submission_key, status, registered_on, decide_by)
values ('ДЗ-2099-000003', '00000001', 'key of the first', 'CLOSED', '2099-03-02', '2099-04-01')

-- applications_known_status
update applications set status = 'LOST' where association_code = '00000001'

-- applications_decided_after_registration
update applications set decide_by = registered_on where association_code = '00000001'

-- applications_one_live_per_association
insert into applications (number, association_code, submission_key, status, registered_on, decide_by)
values ('ДЗ-2099-000003', '00000001', 'another key', 'REGISTERED', '2099-03-02', '2099-04-01')

-- application_versions_of_an_application
insert into application_versions (application_id, version, submitted_at, head_last_name, head_first_name, email, phone,
    address, floors, apartments, lifts, meeting_number, meeting_held_on)
values ('00000000-0000-7000-8000-000000000009', 1, '2099-03-02 10:00+02', 'Гнатюк', 'Леся', 'head@osbb.example.com',
    '+380671234567', 'м. Київ', 9, 144, 4, '3/2099', '2099-02-18')

-- application_versions_counted_from_one
update application_versions set version = 0 where submitted_at > '2099-01-01'

-- application_versions_phone_in_ukraine
update application_versions set phone = '0671234567' where submitted_at > '2099-01-01'

-- application_versions_of_a_building
update application_versions set floors = 0 where submitted_at > '2099-01-01'

-- equipment_items_of_a_version
insert into equipment_items (application_id, version, position, kind, name, quantity, price_kopecks)
values ('00000000-0000-7000-8000-000000000001', 2, 1, 'INVERTER', 'Інвертор', 1, 100)

-- equipment_items_known_kind
insert into equipment_items (application_id, version, position, kind, name, quantity, price_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 2, 'WINDMILL', 'Вітряк', 1, 100)

-- equipment_items_cost_something
insert into equipment_items (application_id, version, position, kind, name, quantity, price_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 2, 'INVERTER', 'Інвертор', 1, 0)
