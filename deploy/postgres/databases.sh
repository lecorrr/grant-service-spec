#!/bin/sh
# Makes the databases of both services and their users, unless they are there, and gives the users the passwords of .env.
# Runs at every start, so that a stand of an earlier version gets what is new, too. The owner makes the tables and the
# service only uses them: whoever gets hold of the service's password can neither change the schema nor rewrite what has
# been decided.
set -eu

psql --set ON_ERROR_STOP=1 --quiet --username "${POSTGRES_USER:-postgres}" --dbname postgres <<'SQL'
\getenv grants_owner GRANTS_DB_OWNER_PASSWORD
\getenv grants_app GRANTS_DB_PASSWORD
\getenv letters_owner LETTERS_DB_OWNER_PASSWORD
\getenv letters_app LETTERS_DB_PASSWORD

select format('create role %I login', name)
from unnest(array['grants_owner', 'grants_app', 'letters_owner', 'letters_app']) as name
where not exists (select from pg_roles where rolname = name)
\gexec
alter role grants_owner password :'grants_owner';
alter role grants_app password :'grants_app';
alter role letters_owner password :'letters_owner';
alter role letters_app password :'letters_app';

select format('create database %1$I owner %2$I', name, name || '_owner')
from unnest(array['grants', 'letters']) as name
where not exists (select from pg_database where datname = name)
\gexec
revoke all on database grants, letters from public;
grant connect on database grants to grants_app;
grant connect on database letters to letters_app;
SQL
