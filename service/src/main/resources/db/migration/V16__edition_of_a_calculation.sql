-- From the first of March 2027 on there are other shares and other caps. An edition of the order is named by its first
-- day. What has been counted until now was counted by the first one.
alter table calculations add column edition date not null default '2026-01-01';
alter table calculations alter column edition drop default;
