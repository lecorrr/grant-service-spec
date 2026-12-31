#!/usr/bin/env bash
# After a failed run on GitHub: puts the mistakes that Maven names and the end of the log on the page of the run, which
# everybody can open; the log itself asks for an account. Then prints what the stand has written, if there was one.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
log=${1:?the log of the failed command}

# GitHub shows 4096 characters of a message, and lines that only inform would fill them. The mistakes may be far above the
# end: while one service fails, the tests of the other one go on.
if [[ -e $log ]]; then
    mistakes=$(grep -A 3 '^\[ERROR\] .' "$log" | sed '/^-*$/d' | cut -c 1-200 | head -n 14 || true)
    end=$(tail -n 100 "$log" | sed -E '/^\[INFO\]| INFO |^\[ERROR\]/d' | tail -c 1200)
    message=${mistakes:+$mistakes$'\n...\n'}$end
    message=${message//'%'/%25}
    echo "::error title=What has failed::${message//$'\n'/%0A}"
fi

# Without its passwords Compose cannot even say that nothing runs.
if [[ -e .env ]]; then
    docker compose logs --no-color --tail 200
fi
