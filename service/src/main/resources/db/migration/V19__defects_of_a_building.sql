-- A defect of a building says which one. The defects from before this step name none, and with one building in every
-- application there was no doubt.
alter table defects
    add column building text,
    drop constraint defects_once_per_review,
    add constraint defects_in_their_order primary key (review_id, position),
    add constraint defects_once_per_review unique nulls not distinct (review_id, code, building),
    add constraint defects_building_of_32_digits check (building ~ '^\d{32}$'),
    add constraint defects_about_a_building check (building is null or code in ('BUILDING', 'EQUIPMENT'));
