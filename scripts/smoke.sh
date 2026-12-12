#!/bin/sh
set -eu
base=http://127.0.0.1:8080
curl -fsS --retry 30 --retry-delay 1 --retry-all-errors --max-time 3 "$base/actuator/health" | grep -q '"status":"UP"'
curl -fsS "$base/api/v1/currencies" | grep -q '"code":"KWD","minorDigits":3'
page=$(curl -fsS "$base/")
script=$(printf '%s' "$page" | grep -oE '/assets/index-[a-zA-Z0-9_-]+\.js')
test -n "$script"
curl -fsS "$base$script" -o /dev/null
