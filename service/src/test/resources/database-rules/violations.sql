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

-- applications_one_at_a_time_per_association
insert into applications (number, association_code, submission_key, status, registered_on, decide_by)
values ('ДЗ-2099-000003', '00000001', 'another key', 'REGISTERED', '2099-03-02', '2099-04-01')

-- application_versions_of_an_application
insert into application_versions (application_id, version, submitted_at, head_last_name, head_first_name, email, phone,
    meeting_number, meeting_held_on)
values ('00000000-0000-7000-8000-000000000009', 1, '2099-03-02 10:00+02', 'Гнатюк', 'Леся', 'head@osbb.example.com',
    '+380671234567', '3/2099', '2099-02-18')

-- application_versions_counted_from_one
update application_versions set version = 0 where submitted_at > '2099-01-01'

-- application_versions_phone_in_ukraine
update application_versions set phone = '0671234567' where submitted_at > '2099-01-01'

-- application_buildings_of_a_version
insert into application_buildings (application_id, version, position, address, floors, apartments, lifts)
values ('00000000-0000-7000-8000-000000000001', 2, 1, 'м. Київ', 9, 144, 4)

-- application_buildings_counted_from_one
insert into application_buildings (application_id, version, position, address, floors, apartments, lifts)
values ('00000000-0000-7000-8000-000000000001', 1, 0, 'м. Київ', 9, 144, 4)

-- application_buildings_named_once
insert into application_buildings (application_id, version, position, identifier, address, floors, apartments, lifts)
values ('00000000-0000-7000-8000-000000000001', 1, 2, '99000099000000012099030200000001', 'м. Київ', 9, 144, 4)

-- application_buildings_identifier_of_32_digits
insert into application_buildings (application_id, version, position, identifier, address, floors, apartments, lifts)
values ('00000000-0000-7000-8000-000000000001', 1, 2, '9900009900', 'м. Київ', 9, 144, 4)

-- application_buildings_of_a_real_size
insert into application_buildings (application_id, version, position, address, floors, apartments, lifts)
values ('00000000-0000-7000-8000-000000000001', 1, 2, 'м. Київ', 0, 144, 4)

-- equipment_items_of_a_building
insert into equipment_items (application_id, version, building, position, kind, name, quantity, price_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 2, 1, 'INVERTER', 'Інвертор', 1, 100)

-- equipment_items_known_kind
insert into equipment_items (application_id, version, building, position, kind, name, quantity, price_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 2, 'WINDMILL', 'Вітряк', 1, 100)

-- equipment_items_cost_something
insert into equipment_items (application_id, version, building, position, kind, name, quantity, price_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 2, 'INVERTER', 'Інвертор', 1, 0)

-- registry_checks_of_a_version
insert into registry_checks (application_id, version, started_at)
values ('00000000-0000-7000-8000-000000000001', 2, '2099-03-02 10:00+02')

-- registry_checks_known_outcome
update registry_checks set finished_at = started_at, outcome = 'LOST' where started_at > '2099-01-01'

-- registry_checks_end_with_an_outcome
update registry_checks set finished_at = started_at where started_at > '2099-01-01'

-- registry_checks_details_of_what_was_found
update registry_checks set finished_at = started_at, outcome = 'FOUND', name = 'ОСББ' where started_at > '2099-01-01'

-- registry_requests_of_a_check
insert into registry_requests (id, check_id, operation, asked_at) values ('00000000-0000-4000-8000-00000000000c',
    '00000000-0000-7000-8000-00000000000d', 'SearchSubjects', '2099-03-02 10:00+02')

-- registry_requests_known_operation
update registry_requests set operation = 'DeleteSubject' where asked_at > '2099-01-01'

-- registry_requests_fail_at_a_time
update registry_requests set failure = 'no answer in time' where asked_at > '2099-01-01'

-- registry_heads_of_a_check
insert into registry_heads (check_id, position, last_name, first_middle_name)
values ('00000000-0000-7000-8000-00000000000d', 1, 'ГНАТЮК', 'ЛЕСЯ ОСТАПІВНА')

-- registry_findings_once_per_check
insert into registry_findings (check_id, code) values ('00000000-0000-7000-8000-00000000000a', 'OTHER_HEAD')

-- registry_findings_of_a_check
insert into registry_findings (check_id, code) values ('00000000-0000-7000-8000-00000000000d', 'OTHER_HEAD')

-- registry_findings_known_code
insert into registry_findings (check_id, code) values ('00000000-0000-7000-8000-00000000000a', 'BAD_NAME')

-- building_checks_about_a_building
insert into building_checks (id, application_id, version, building, asked_at)
values ('00000000-0000-4000-8000-00000000000f', '00000000-0000-7000-8000-000000000001', 1, 2, '2099-03-02 10:01+02')

-- building_checks_known_outcome
update building_checks set finished_at = asked_at, outcome = 'LOST' where asked_at > '2099-01-01'

-- building_checks_end_with_an_outcome
update building_checks set outcome = 'NOT_FOUND' where asked_at > '2099-01-01'

-- building_checks_failure_of_no_answer
update building_checks set finished_at = asked_at, outcome = 'UNAVAILABLE' where asked_at > '2099-01-01'

-- building_checks_details_of_what_was_found
update building_checks set finished_at = asked_at, outcome = 'FOUND', status = 'ACTIVE' where asked_at > '2099-01-01'

-- building_checks_floors_of_what_was_found
update building_checks set finished_at = asked_at, outcome = 'NOT_FOUND', floors = 9 where asked_at > '2099-01-01'

-- building_checks_known_status
update building_checks set finished_at = asked_at, outcome = 'FOUND', status = 'BURNT', address = 'м. Київ'
where asked_at > '2099-01-01'

-- building_checks_of_a_building
update building_checks set finished_at = asked_at, outcome = 'FOUND', status = 'ACTIVE', address = 'м. Київ', floors = 0
where asked_at > '2099-01-01'

-- building_findings_once_per_building
insert into building_findings (application_id, version, building, code)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 'OTHER_FLOORS')

-- building_findings_about_a_building
insert into building_findings (application_id, version, building, code)
values ('00000000-0000-7000-8000-000000000001', 1, 2, 'OTHER_FLOORS')

-- building_findings_known_code
insert into building_findings (application_id, version, building, code)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 'OTHER_HEAD')

-- calculations_one_per_building
insert into calculations (application_id, version, building, floors, floors_source, edition, price_kopecks,
    share_percent, cap_kopecks, amount_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 9, 'REGISTER', '2026-01-01', 100, 70, 100, 100)

-- calculations_about_a_building
insert into calculations (application_id, version, building, floors, floors_source, edition, price_kopecks,
    share_percent, cap_kopecks, amount_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 2, 9, 'REGISTER', '2026-01-01', 100, 70, 100, 100)

-- calculations_known_floors_source
update calculations set floors_source = 'NEIGHBOURS' where application_id = '00000000-0000-7000-8000-000000000001'

-- calculations_of_a_building
update calculations set floors = 0 where application_id = '00000000-0000-7000-8000-000000000001'

-- calculations_share_of_a_whole
update calculations set share_percent = 101 where application_id = '00000000-0000-7000-8000-000000000001'

-- calculations_never_above_cap_or_price
update calculations set amount_kopecks = price_kopecks + 100
where application_id = '00000000-0000-7000-8000-000000000001'

-- calculations_in_whole_hryvnias
update calculations set amount_kopecks = 12950050 where application_id = '00000000-0000-7000-8000-000000000001'

-- reviews_of_an_application
insert into reviews (application_id, reviewed_at, reviewer, reviewer_name, outcome)
values ('00000000-0000-7000-8000-000000000009', '2099-03-05 10:00+02', 'ilnytskyi', 'Тарас Ільницький', 'APPROVE')

-- reviews_known_outcome
update reviews set outcome = 'MAYBE' where id = -1

-- reviews_known_ground
update reviews set outcome = 'REFUSE', ground_code = 'BAD_WEATHER', ground_text = 'Злива.' where id = -1

-- reviews_ground_of_a_refusal
update reviews set outcome = 'REFUSE', ground_text = 'Просто так.' where id = -1

-- defects_once_per_review
insert into defects (review_id, code, position, what, requirement, how_to_fix)
values (-1, 'HEAD', 2, 'Ще раз.', 'Та сама.', 'Так само.')

-- defects_in_their_order
insert into defects (review_id, code, position, what, requirement, how_to_fix)
values (-1, 'CONTACT', 1, 'Ще один.', 'Інша.', 'Інакше.')

-- defects_building_of_32_digits
insert into defects (review_id, code, building, position, what, requirement, how_to_fix)
values (-1, 'BUILDING', '12', 2, 'Не те число.', 'Має бути ідентифікатор.', 'Вкажіть його.')

-- defects_about_a_building
update defects set building = '99000099000000012099030200000001' where review_id = -1

-- defects_of_a_review
insert into defects (review_id, code, position, what, requirement, how_to_fix)
values (-2, 'HEAD', 1, 'Нічия.', 'Жодна.', 'Ніяк.')

-- defects_known_code
update defects set code = 'WEATHER' where review_id = -1

-- suspensions_one_per_review
insert into suspensions (review_id, suspended_on, correct_by) values (-1, '2099-03-06', '2099-03-26')

-- suspensions_of_a_review
insert into suspensions (review_id, suspended_on, correct_by) values (-2, '2099-03-06', '2099-03-26')

-- suspensions_leave_time
update suspensions set correct_by = suspended_on where review_id = -1

-- hearings_one_per_review
insert into hearings (review_id, explain_by) values (-1, '2099-03-16')

-- hearings_of_a_review
insert into hearings (review_id, explain_by) values (-2, '2099-03-16')

-- hearings_explained_at_a_time
update hearings set explanation = 'Ось чому.' where review_id = -1

-- decisions_one_per_application
insert into decisions (application_id, number, decided_on, outcome, review_id, reviewer, confirmed_by, confirmed_by_name)
values ('00000000-0000-7000-8000-000000000001', 'Р-2099-000002', '2099-03-07', 'REFUSED', -1, 'ilnytskyi', 'verbytskyi',
    'Роман Вербицький')

-- decisions_of_an_application
insert into decisions (application_id, number, decided_on, outcome, review_id, reviewer, confirmed_by, confirmed_by_name)
values ('00000000-0000-7000-8000-000000000009', 'Р-2099-000002', '2099-03-07', 'REFUSED', -1, 'ilnytskyi', 'verbytskyi',
    'Роман Вербицький')

-- decisions_unique_number
insert into decisions (application_id, number, decided_on, outcome, review_id, reviewer, confirmed_by, confirmed_by_name)
values ('00000000-0000-7000-8000-000000000002', 'Р-2099-000001', '2099-03-07', 'REFUSED', -1, 'ilnytskyi', 'verbytskyi',
    'Роман Вербицький')

-- decisions_number_of_the_records
update decisions set number = '1' where review_id = -1

-- decisions_known_outcome
insert into decisions (application_id, number, decided_on, outcome, review_id, reviewer, confirmed_by, confirmed_by_name)
values ('00000000-0000-7000-8000-000000000002', 'Р-2099-000002', '2099-03-07', 'POSTPONED', -1, 'ilnytskyi', 'verbytskyi',
    'Роман Вербицький')

-- decisions_of_a_review
update decisions set reviewer = 'kindrat' where review_id = -1

-- decisions_confirmed_by_somebody_else
update decisions set confirmed_by = 'ilnytskyi' where review_id = -1

-- funded_buildings_once_per_decision
insert into funded_buildings (application_id, version, building, amount_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 1, 100)

-- funded_buildings_only_once
insert into funded_buildings (application_id, version, building, identifier, amount_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 2, '99000099000000012099030200000001', 100)

-- funded_buildings_identifier_of_32_digits
update funded_buildings set identifier = '99000099' where building = 1

-- funded_buildings_not_below_zero
update funded_buildings set amount_kopecks = -100 where building = 1

-- funded_buildings_of_an_application
insert into funded_buildings (application_id, version, building, amount_kopecks)
values ('00000000-0000-7000-8000-000000000001', 1, 2, 100)

-- funded_buildings_approved
update funded_buildings set outcome = 'REFUSED' where building = 1

-- funded_buildings_by_a_decision
update decisions set outcome = 'REFUSED' where review_id = -1

-- history_of_an_application
insert into history (application_id, happened_at, actor, what)
values ('00000000-0000-7000-8000-000000000009', '2099-03-02 10:00+02', 'система', 'Нічого.')

-- messages_to_an_applicant
insert into messages (application_id, sent_at, text)
values ('00000000-0000-7000-8000-000000000009', '2099-03-02 10:00+02', 'Нікому.')

-- letters_one_per_message
insert into letters (message_id, application_id, version, subject)
values (-1, '00000000-0000-7000-8000-000000000001', 1, 'Ще раз')

-- letters_repeat_a_message
update letters set message_id = -2 where message_id = -1

-- letters_to_the_address_of_a_version
update letters set version = 2 where message_id = -1

-- letters_known_outcome
update letters set finished_at = '2099-03-02 10:01+02', outcome = 'READ' where message_id = -1

-- letters_end_with_an_outcome
update letters set finished_at = '2099-03-02 10:01+02' where message_id = -1

-- letters_reason_of_a_failure
update letters set reason = '550 No such user' where message_id = -1
