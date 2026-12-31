#!/usr/bin/env bash
# Makes .env with random passwords. Those that are there stay, because the database knows them: to the file of an older
# version it only adds what is new.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

random_password() {
    head -c 32 /dev/urandom | base64 | tr -d '\n'
}

# The names without a value in .env.example that .env does not have.
missing() {
    grep --line-regexp --extended-regexp '[A-Z_]+=' .env.example |
        grep --line-regexp --fixed-strings --invert-match --file <(grep --only-matching '^[A-Z_]*=' .env) || true
}

if [[ ! -e .env ]]; then
    wanted=$(
        echo "# Made by scripts/secrets.sh. Belongs to this machine and not into git."
        tail -n +2 .env.example
    )
elif [[ -n $(missing) ]]; then
    wanted=$(cat .env && missing)
else
    exit 0
fi

umask 077
new=$(mktemp .env.XXXXXX)
trap 'rm -f "$new"' EXIT
while IFS= read -r line; do
    if [[ $line =~ ^[A-Z_]+=$ ]]; then
        line+=$(random_password)
    fi
    printf '%s\n' "$line"
done <<<"$wanted" >"$new"
mv "$new" .env
echo "new passwords are in .env"
