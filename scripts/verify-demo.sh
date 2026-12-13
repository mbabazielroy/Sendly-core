#!/bin/sh
# After building the two images, test a new persistent demo project on a clean runner.
set -eu
scripts/demo.sh ready
demo() { docker compose --env-file .demo.env -p sendly-demo -f compose.yaml -f compose.demo.yaml "$@"; }
trap 'scripts/demo.sh down' EXIT
curl -fsS http://127.0.0.1:8180/actuator/health | grep -q UP
test "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8180/actuator/metrics)" = 401
test -z "$(docker port "$(demo ps -q db)")"
demo exec -T db psql -U sendly -Atc 'select count(*) from accounting_fault' | grep -x 0
demo stop app
demo logs --no-color app | grep -i 'Graceful shutdown complete'
