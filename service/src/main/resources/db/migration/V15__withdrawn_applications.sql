-- Until the decision an applicant may withdraw an application, and file the next one right after it.
alter table applications
    drop constraint applications_known_status,
    add constraint applications_known_status check (status in (
        'REGISTERED', 'IN_REVIEW', 'SUSPENDED', 'HEARING', 'AWAITING_DECISION', 'APPROVED', 'REFUSED', 'CLOSED',
        'WITHDRAWN'));

drop index applications_one_live_per_association;
create unique index applications_one_live_per_association
    on applications (association_code) where status not in ('REFUSED', 'CLOSED', 'WITHDRAWN');
