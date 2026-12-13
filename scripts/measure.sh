#!/bin/sh
set -eu
export RUN="${1:?run name}" LAB_VERSION="${2:?migration ceiling}"
d=docs/evidence/$RUN
mkdir -p "$d"
grep -m1 'model name' /proc/cpuinfo >"$d/host"
cat /sys/fs/cgroup/cpu.max /sys/fs/cgroup/memory.max >>"$d/host"
docker compose exec -T db psql -U sendly -Atc "select name,setting,unit from pg_settings where name in ('shared_buffers','work_mem','jit','jit_above_cost','max_connections','synchronous_commit','shared_preload_libraries')" >>"$d/host"
python3 scripts/lab.py benchmark >"$d/log" 2>&1 &
pid=$!
while kill -0 "$pid" 2>/dev/null;do
 echo "$(date +%s) $(head -1 /sys/fs/cgroup/cpu.stat) $(cat /sys/fs/cgroup/memory.current)" >>"$d/resources"
 sleep 1
done
wait "$pid"
