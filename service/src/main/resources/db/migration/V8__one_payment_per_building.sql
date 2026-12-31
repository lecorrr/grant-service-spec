-- One building, one payment. The decision that gives the money names the building, so of two decisions at the same moment
-- the second one fails. Nothing to fill in: until now no application named its building by an identifier.

alter table decisions
    add column building_identifier text,
    add constraint decisions_one_payment_per_building unique (building_identifier),
    add constraint decisions_building_identifier_of_32_digits check (building_identifier ~ '^\d{32}$'),
    add constraint decisions_building_of_an_approval check (building_identifier is null or outcome = 'APPROVED');

-- Finds the other applications for the same building.
create index application_versions_by_building
    on application_versions (building_identifier) where building_identifier is not null;

alter table reviews
    drop constraint reviews_known_ground,
    add constraint reviews_known_ground check (ground_code in (
        'NOT_IN_REGISTRY', 'NOT_ACTIVE', 'NOT_AN_ASSOCIATION', 'BUILDING_ALREADY_FUNDED', 'FALSE_DATA',
        'EQUIPMENT_NOT_ELIGIBLE'));
