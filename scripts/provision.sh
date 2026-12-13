#!/bin/sh
set -eu
: "${APP_PASSWORD:?Set APP_PASSWORD}"
java -jar backend/target/core-*.jar --migrate-only
docker compose exec -T db sh -c 'umask 077; cat > /tmp/sendly-grants.sql' < scripts/runtime.sql
# psql reads the two password prompts from stdin without a TTY.
printf '%s\n%s\n' "$APP_PASSWORD" "$APP_PASSWORD" |
  docker compose exec -T db psql -X -v ON_ERROR_STOP=1 -U sendly -f /tmp/sendly-grants.sql
