#!/bin/sh
# Runs once, when the database directory is empty. The owner makes the tables and the service only uses them: whoever gets
# hold of the service's password can neither change the schema nor rewrite what has been decided.
set -eu

psql --set ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
    --set owner_password="$GRANTS_DB_OWNER_PASSWORD" --set app_password="$GRANTS_DB_PASSWORD" <<'SQL'
CREATE ROLE grants_owner LOGIN PASSWORD :'owner_password';
CREATE ROLE grants_app LOGIN PASSWORD :'app_password';
CREATE DATABASE grants OWNER grants_owner;
REVOKE ALL ON DATABASE grants FROM PUBLIC;
GRANT CONNECT ON DATABASE grants TO grants_app;
SQL
