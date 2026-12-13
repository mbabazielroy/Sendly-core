#!/bin/sh
# Run from the repository root. BACKUP_DIR must be private and outside this tree.
set -eu
umask 077
base=${BACKUP_DIR:-"$HOME/.local/state/sendly"}
mkdir -p "$base"
target=$(mktemp -d "$base/dump.XXXXXXXX")
docker compose exec -T db pg_dump -U sendly -Fc sendly > "$target/database.dump"
docker compose exec -T db pg_restore -l < "$target/database.dump" >/dev/null
(cd "$target" && sha256sum database.dump > SHA256SUMS && sha256sum --quiet -c SHA256SUMS)
printf '%s\n' "$target"
