#!/usr/bin/env bash
# Breaks the running stand while applications and letters are on their way, and looks whether they still arrive, and only
# once. First ЄДР falls silent and the service is killed in the middle of the question. Then the database goes away. At
# last everything that a letter passes: the mail server, the letters service, the broker.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

say() {
    echo "$(date +%H:%M:%S)  $*"
}

fail() {
    say "FAILED: $*" >&2
    echo "The stand stays as it is, to be looked at. What has stopped starts with: make up" >&2
    exit 1
}

service=http://$(docker compose port service 8420) || fail "the stand is not running, start it with: make up"
registers=http://$(docker compose port registers 8421) || fail "the stand is not running, start it with: make up"
mail=http://$(docker compose port mail 8025) || fail "the stand is not running, start it with: make up"

json="Content-Type: application/json"

edr() {
    curl --silent --show-error --fail --output /dev/null --request PUT "$registers/stand/edr/$1"
}

# The value of a text field that occurs once.
field() {
    sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"
}

association() {
    printf '%08d' $(((RANDOM * 32768 + RANDOM) % 100000000))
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
    call "$1" /applications --header "Idempotency-Key: $2" --header "$json" --data @- <<JSON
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
    docker compose exec --no-TTY postgres psql --username postgres --dbname "$1" --tuples-only --no-align \
        --command "$2"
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

# How a letter about each of these applications ended, in one line.
letters() {
    query grants "select string_agg(coalesce(l.outcome, 'WAITING'), ' ' order by l.id)
        from grants.letters l join grants.applications a on a.id = l.application_id where a.number in ('$1', '$2')"
}

in_the_mailbox() {
    curl --silent --show-error --fail --get --data-urlencode "query=subject:\"$1\"" "$mail/api/v1/search" |
        sed -n 's/.*"messages_count":\([0-9]*\).*/\1/p'
}

# What whoever is on duty reads about the mail.
letters_of_the_duty_page() {
    curl --silent "$service/actuator/health/neighbours" | sed 's/.*"letters":{\(.*\)}},"status.*/\1/'
}

readiness() {
    curl --silent --output /dev/null --write-out '%{http_code}' "$service/actuator/health/readiness" || true
}

trap 'edr up' EXIT
code=$(association)
key="drill-$(date +%s)-$RANDOM"

say "ЄДР takes questions and does not answer any more"
edr silent
applicant=$(sign_in "{\"associationCode\": \"$code\"}")
receipt=$(submit "$applicant" "$key")
number=$(field number <<<"$receipt")
id=$(field id <<<"$receipt")
say "$number is registered all the same"
unanswered="select count(*) from grants.registry_requests r join grants.registry_checks c on c.id = r.check_id
    where c.application_id = '$id' and r.finished_at is null"
wait_for 20 1 query grants "$unanswered"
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

[[ $(submit "$applicant" "$key" | field number) == "$number" ]] || fail "the repeated request made another application"
twice=$(query grants "select what from grants.history where application_id = '$id' group by what having count(*) > 1")
[[ -z $twice ]] || fail "the history says twice: $twice"
say "sent again with the same key it is the same application, and nothing in its history doubles"

say "the database stops"
docker compose stop postgres 2>/dev/null
wait_for 30 503 readiness
say "the service runs, but says that it is not ready"
docker compose start postgres 2>/dev/null
wait_for 60 200 readiness
[[ $(submit "$applicant" "$key" | field number) == "$number" ]] || fail "the service has another application now"
say "the database is back, and the service found it by itself"
wait_for 90 1 in_the_mailbox "$number"

say "the mail server stops"
docker compose stop mail 2>/dev/null
first=$(submit "$(sign_in "{\"associationCode\": \"$(association)\"}")" "$key-first" | field number)
# Killed in the middle of an attempt, the letters service would come back to this letter after ten minutes.
wait_for 60 1 query letters "select count(*) from letters where subject like '%$first%' and reason is not null"
say "$first is registered all the same, and its letter waits; the letters service is killed, the broker stops"
docker compose kill --signal KILL letters 2>/dev/null
docker compose stop broker 2>/dev/null
second=$(submit "$(sign_in "{\"associationCode\": \"$(association)\"}")" "$key-second" | field number)
[[ $(letters "$first" "$second") == "WAITING WAITING" ]] || fail "the letters are: $(letters "$first" "$second")"
say "$second is registered all the same, and its letter waits, too"
curl --silent --show-error --fail --output /dev/null --header "$json" --data '{"days": 1}' "$service/stand/clock"
duty=$(letters_of_the_duty_page)
[[ $(field status <<<"$duty") == DOWN ]] || fail "after a day whoever is on duty reads: $duty"
say "a day later by the clock of the stand whoever is on duty reads: letters DOWN since $(field silentSince <<<"$duty")," \
    "$(field error <<<"$duty")"
docker compose up --detach --wait broker mail letters 2>/dev/null
started=$SECONDS
wait_for 90 "ACCEPTED ACCEPTED" letters "$first" "$second"
for number in "$first" "$second"; do
    [[ $(in_the_mailbox "$number") == 1 ]] || fail "letters about $number in the mailbox: $(in_the_mailbox "$number")"
done
say "all three are back, and both letters arrived within $((SECONDS - started)) seconds"
echo "Everything arrived, and once."
