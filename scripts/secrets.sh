#!/usr/bin/env bash
# Makes .env with random passwords. Changes nothing if there is one: the database knows the old passwords.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [[ -e .env ]]; then
    exit 0
fi

random_password() {
    head -c 32 /dev/urandom | base64 | tr -d '\n'
}

umask 077
new=$(mktemp .env.XXXXXX)
trap 'rm -f "$new"' EXIT
{
    echo "# Made by scripts/secrets.sh. Belongs to this machine and not into git."
    tail -n +2 .env.example | while IFS= read -r line; do
        if [[ $line =~ ^[A-Z_]+=$ ]]; then
            line+=$(random_password)
        fi
        printf '%s\n' "$line"
    done
} >"$new"
mv "$new" .env
echo "made .env with new passwords"
