#!/usr/bin/env bash
# Starts a private Postgres (port 54329) and Redis (port 63799) for development and tests.
# Data lives in .local/ inside the project; nothing system-wide is touched. Usage: dev-services.sh [start|stop]
set -euo pipefail
cd "$(dirname "$0")/.."
export LC_ALL=en_US.UTF-8
PG_BIN="${PG_BIN:-/opt/homebrew/opt/postgresql@18/bin}"
REDIS_BIN="${REDIS_BIN:-/opt/homebrew/opt/redis/bin}"
ROOT="$PWD/.local"
mkdir -p "$ROOT"
case "${1:-start}" in
  start)
    [ -d "$ROOT/pg" ] || "$PG_BIN/initdb" -D "$ROOT/pg" -U krik --auth=trust -E UTF8 >/dev/null
    "$PG_BIN/pg_ctl" -D "$ROOT/pg" status >/dev/null || "$PG_BIN/pg_ctl" -D "$ROOT/pg" -o "-p 54329 -k /tmp" -l "$ROOT/pg.log" start >/dev/null
    for db in krikbuzz krikbuzz_test; do
      "$PG_BIN/createdb" -h localhost -p 54329 -U krik "$db" 2>/dev/null || true
    done
    "$REDIS_BIN/redis-cli" -p 63799 ping >/dev/null 2>&1 || "$REDIS_BIN/redis-server" --port 63799 --daemonize yes --save "" --dir "$ROOT" --logfile "$ROOT/redis.log" --pidfile "$ROOT/redis.pid"
    sleep 1; "$REDIS_BIN/redis-cli" -p 63799 ping
    echo "Postgres :54329 and Redis :63799 are running"
    ;;
  stop)
    "$PG_BIN/pg_ctl" -D "$ROOT/pg" stop || true
    "$REDIS_BIN/redis-cli" -p 63799 shutdown nosave || true
    ;;
esac
