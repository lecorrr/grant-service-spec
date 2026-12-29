#!/usr/bin/env bash
# Breaks the running stand while an application is on its way, and looks whether it still arrives, and only once.
# First ЄДР falls silent and the service is killed in the middle of the question. Then the database goes away.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

say() {
    echo "$(date +%H:%M:%S)  $*"
}

fail() {
    say "FAILED: $*" >&2
    exit 1
}

service=http://$(docker compose port service 8420) || fail "the stand is not running, start it with: make up"
registers=http://$(docker compose port registers 8421) || fail "the stand is not running, start it with: make up"

json="Content-Type: application/json"

edr() {
    curl --silent --show-error --fail --output /dev/null --request PUT "$registers/stand/edr/$1"
}

# The value of a text field that occurs once.
field() {
    sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"
}

sign_in() {
    curl --silent --show-error --fail --header "$json" --data "$1" "$service/stand/sign-in" | field token
}

call() {
    local token=$1 path=$2
    shift 2
    curl --silent --show-error --fail-with-body --header "Authorization: Bearer $token" "$@" "$service/api/v1$path"
}

submit() {
    call "$1" /applications --header "Idempotency-Key: $key" --header "$json" --data @- <<JSON
{
  "head": {"lastName": "Навчальний", "firstName": "Збій", "middleName": "Стендович"},
  "contact": {"email": "drill@example.com", "phone": "+380671234567"},
  "building": {"address": "м. Київ, вул. Прикладна, 1", "floors": 9, "apartments": 72, "lifts": 2},
  "equipment": [{"kind": "BATTERY", "name": "Акумулятор 10 кВт·год", "quantity": 1, "price": "150000.00"}],
  "meeting": {"number": "1", "heldOn": "2026-10-18"}
}
JSON
}

query() {
    docker compose exec --no-TTY postgres psql --username postgres --dbname grants --tuples-only --no-align \
        --command "$1"
}

# Asks every second until the answer is the expected one.
wait_for() {
    local seconds=$1 expected=$2
    shift 2
    for ((i = 0; i < seconds; i++)); do
        if [[ $("$@") == "$expected" ]]; then
            return
        fi
        sleep 1
    done
    fail "still not \"$expected\" after $seconds seconds: $*"
}

# Nothing while the service is away.
status() {
    call "$applicant" "/applications/$id" 2>/dev/null | field status
}

readiness() {
    curl --silent --output /dev/null --write-out '%{http_code}' "$service/actuator/health/readiness" || true
}

trap 'edr up' EXIT
code=$(printf '%08d' $(((RANDOM * 32768 + RANDOM) % 100000000)))
key="drill-$(date +%s)-$RANDOM"

say "ЄДР takes questions and does not answer any more"
edr silent
applicant=$(sign_in "{\"associationCode\": \"$code\"}")
receipt=$(submit "$applicant")
number=$(field number <<<"$receipt")
id=$(field id <<<"$receipt")
say "$number is registered all the same"
unanswered="select count(*) from grants.registry_requests r join grants.registry_checks c on c.id = r.check_id
    where c.application_id = '$id' and r.finished_at is null"
wait_for 20 1 query "$unanswered"
say "the question about it is on its way: the service is killed now"
docker compose kill --signal KILL service 2>/dev/null

edr up
say "ЄДР answers again, the service starts"
docker compose up --detach --wait service 2>/dev/null
started=$SECONDS
applicant=$(sign_in "{\"associationCode\": \"$code\"}")
[[ $(status) == REGISTERED ]] || fail "$number has the status $(status)"
say "$number is still there; the lost question counts as running until its lock runs out"
wait_for 60 IN_REVIEW status
say "$number is with the specialist, $((SECONDS - started)) seconds after the start"

[[ $(submit "$applicant" | field number) == "$number" ]] || fail "the repeated request made another application"
events=$(query "select string_agg(actor, ', ' order by id) from grants.history where application_id = '$id'")
[[ $events == "заявник, система" ]] || fail "the history has other entries than one of each: $events"
say "sent again with the same key it is the same application, and nothing in its history doubles"

say "the database stops"
docker compose stop postgres 2>/dev/null
wait_for 30 503 readiness
say "the service runs, but says that it is not ready"
docker compose start postgres 2>/dev/null
wait_for 60 200 readiness
[[ $(submit "$applicant" | field number) == "$number" ]] || fail "the service has another application now"
say "the database is back, and the service found it by itself"
echo "Everything arrived, and once."
