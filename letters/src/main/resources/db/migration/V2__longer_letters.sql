-- A letter names everything that has to be corrected, and an application may be about ten buildings now.

alter table letters
    drop constraint letters_text_of_a_letter,
    add constraint letters_text_of_a_letter check (length(text) between 1 and 100000);
