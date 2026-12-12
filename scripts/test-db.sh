#!/bin/sh
set -eu
docker compose exec -T db psql -X -v ON_ERROR_STOP=1 -U sendly <<'SQL'
SELECT 'CREATE DATABASE sendly_test' WHERE NOT EXISTS
 (SELECT FROM pg_database WHERE datname = 'sendly_test') \gexec
SQL
