-- Whoever is on duty asks every minute since when a neighbour has been silent. These find the last question to each
-- register and the last news of a letter.
create index registry_checks_by_time on registry_checks (started_at);
create index building_checks_by_time on building_checks (asked_at);
create index letters_by_end on letters (finished_at) where finished_at is not null;
