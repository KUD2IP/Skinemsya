#!/usr/bin/env bash
# Maven Central sometimes answers 429 on GitHub runners. Retry only that case.
set -uo pipefail

attempt=1
max="${MVN_RETRY_ATTEMPTS:-5}"

while true; do
  log=$(mktemp)
  mvn "$@" 2>&1 | tee "$log"
  code=${PIPESTATUS[0]}
  if [ "$code" -eq 0 ]; then
    rm -f "$log"
    exit 0
  fi
  if ! grep -Eq "status code: 429|Return code is: 429" "$log"; then
    rm -f "$log"
    exit "$code"
  fi
  rm -f "$log"
  if [ "$attempt" -ge "$max" ]; then
    echo "Maven Central still returns 429 after ${max} attempts"
    exit "$code"
  fi
  wait=$((attempt * 20))
  echo "Maven Central returned 429. Waiting ${wait}s before attempt $((attempt + 1))/${max}"
  sleep "$wait"
  attempt=$((attempt + 1))
done
