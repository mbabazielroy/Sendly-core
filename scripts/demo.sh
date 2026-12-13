#!/bin/sh
# Always use the dedicated local demo project. Never remove its data here.
set -eu
cd "$(dirname "$0")/.."
umask 077
unset DB_PASSWORD APP_PASSWORD
if [ ! -e .demo.env ]; then
  [ "${1:-up}" != down ] || exit 1
  db=$(openssl rand -hex 32)
  app=$(openssl rand -hex 32)
  (set -C; printf 'DB_PASSWORD=%s\nAPP_PASSWORD=%s\n' "$db" "$app" > .demo.env)
fi
demo() { docker compose --env-file .demo.env -p sendly-demo -f compose.yaml -f compose.demo.yaml "$@"; }
case "${1:-up}" in
 down) demo down; exit ;;
 up)
    mvn -C -s .github/maven-settings.xml -B -f backend/pom.xml clean package -DskipTests
    (cd frontend && npm ci && npm run build)
    demo build db app
    ;;
 ready) ;; # local images already built and tested
 *) echo 'Usage: scripts/demo.sh up|down|ready' >&2;exit 2;;
esac
demo up --wait -d --no-build db
demo stop app
# Pass the migration password to this one-shot process only.
DB_PASSWORD=$(sed -n 's/^DB_PASSWORD=//p' .demo.env)
export DB_PASSWORD
demo run --no-deps --rm -T -e DB_PASSWORD app --migrate-only
unset DB_PASSWORD
demo exec -T db sh -c 'umask 077; cat > /tmp/sendly-grants.sql' < scripts/runtime.sql
sed -n 's/^APP_PASSWORD=//p' .demo.env | awk '{print;print}' |
 demo exec -T db psql -X -v ON_ERROR_STOP=1 -U sendly -f /tmp/sendly-grants.sql
demo up -d --no-build --wait app
echo 'Simulation only · http://127.0.0.1:8180'
