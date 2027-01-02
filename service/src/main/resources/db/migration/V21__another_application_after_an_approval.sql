-- Since the order of the first of March 2027 an association that got its money may come back for other buildings. Whether
-- it may depends on the edition of the order, so that is for the service to say. Here remains what every edition has in
-- common: one application at a time.
drop index applications_one_live_per_association;
create unique index applications_one_at_a_time_per_association
    on applications (association_code) where status not in ('APPROVED', 'REFUSED', 'CLOSED', 'WITHDRAWN');
