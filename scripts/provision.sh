#!/bin/sh
set -eu
: "${APP_PASSWORD:?Set APP_PASSWORD}"
java -jar backend/target/core-*.jar --migrate-only
# psql reads the two password prompts from stdin without a TTY.
printf '%s\n%s\n' "$APP_PASSWORD" "$APP_PASSWORD" |
  docker compose exec -T db psql -X -v ON_ERROR_STOP=1 -U sendly -f /runtime.sql
