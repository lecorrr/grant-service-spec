-- letters_program_by_its_name
update letters set program = 'Грантова програма';

-- letters_to_one_address
update letters set recipient = 'a@example.com, b@example.com';

-- letters_subject_in_one_line
update letters set subject = E'Тема\nBcc: all@example.com';

-- letters_text_of_a_letter
update letters set text = '';

-- letters_delays_from_zero
update letters set delays = -1;

-- letters_known_outcome
update letters set finished_at = now(), next_attempt_at = null, outcome = 'READ';

-- letters_end_with_an_outcome
update letters set finished_at = now(), next_attempt_at = null;

-- letters_tried_until_the_end
update letters set next_attempt_at = null;

-- letters_reason_of_a_failure
update letters set finished_at = now(), next_attempt_at = null, outcome = 'ACCEPTED', reason = '250 Ok';

-- letters_reported_after_the_end
update letters set reported_at = now();

-- letters_erased_after_the_end
update letters set erased_at = now(), recipient = null, subject = null, text = null;

-- letters_complete_until_erased
update letters set text = null;

-- letters_nothing_personal_after
update letters set finished_at = now(), next_attempt_at = null, outcome = 'ACCEPTED', erased_at = now();
