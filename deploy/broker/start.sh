#!/bin/sh
# Starts the broker with the queues and the rights that analysis/integrations/letters.md describes. They are read at every
# start, and so are the passwords. No program may change them, and there is no user for people: they use rabbitmqctl.
# What is in letters.dead has addresses in it, so it goes after 30 days, like everywhere else outside the case.
set -eu
umask 077
mkdir -p /tmp/definitions
cat >/tmp/definitions/1-users.json <<JSON
{"users": [
  {"name": "grants", "password": "$GRANTS_BROKER_PASSWORD", "tags": []},
  {"name": "letters", "password": "$LETTERS_BROKER_PASSWORD", "tags": []}
]}
JSON
cp /deploy/broker/definitions.json /tmp/definitions/2-letters.json
unset GRANTS_BROKER_PASSWORD LETTERS_BROKER_PASSWORD

# By default it takes one scheduler for each processor, and memory for each scheduler.
export RABBITMQ_SERVER_ADDITIONAL_ERL_ARGS="+S 2:2 +sbwt none +sbwtdcpu none +sbwtdio none"
export RABBITMQ_CONFIG_FILE=/deploy/broker/broker.conf
exec docker-entrypoint.sh rabbitmq-server
