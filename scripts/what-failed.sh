#!/usr/bin/env bash
# After a failed run on GitHub: puts the end of its log on the page of the run, which everybody can open; the log itself
# asks for an account. Then prints what the stand has written, if there was one.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
log=${1:?the log of the failed command}

# GitHub shows 4096 characters of a message, and lines that only inform would fill them.
if [[ -e $log ]]; then
    end=$(tail -n 100 "$log" | sed -E '/^\[INFO\]| INFO |^\[ERROR\] *$/d' | tail -c 3900)
    end=${end//'%'/%25}
    echo "::error title=The end of the log::${end//$'\n'/%0A}"
fi

# Without its passwords Compose cannot even say that nothing runs.
if [[ -e .env ]]; then
    docker compose logs --no-color --tail 200
fi
