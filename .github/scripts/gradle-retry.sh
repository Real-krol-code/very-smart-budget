#!/usr/bin/env bash
# Retry a Gradle invocation when dependency resolution fails because Maven Central
# returned HTTP 429. Real build/test failures are returned immediately.
set -uo pipefail

if [ "$#" -eq 0 ]; then
    echo "usage: $0 <command> [args...]" >&2
    exit 2
fi

attempts=3
for attempt in $(seq 1 "$attempts"); do
    log="$(mktemp)"
    "$@" 2>&1 | tee "$log"
    status=${PIPESTATUS[0]}
    if [ "$status" -eq 0 ]; then
        rm -f "$log"
        exit 0
    fi
    if ! grep -qE 'Received status code 429|Too Many Requests' "$log"; then
        rm -f "$log"
        exit "$status"
    fi
    rm -f "$log"
    if [ "$attempt" -lt "$attempts" ]; then
        delay=$((attempt * 30))
        echo "::warning::Maven Central rate-limited Gradle (attempt $attempt/$attempts); retrying in ${delay}s"
        sleep "$delay"
    fi
done

echo "::error::Gradle still rate-limited after $attempts attempts" >&2
exit 1
