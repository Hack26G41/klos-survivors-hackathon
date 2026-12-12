#!/usr/bin/env bash
# Starts a local PostgreSQL 16 for development (no Docker needed). Usage: scripts/dev-db.sh [datadir]
set -euo pipefail
PGBIN=/usr/lib/postgresql/16/bin
DATA=${1:-/tmp/klx-pg}
if [ "$(id -u)" = 0 ]; then
  id postgres >/dev/null 2>&1 || useradd -m postgres
  mkdir -p "$DATA"; chown postgres "$DATA"
  RUN() { su postgres -c "$*"; }
else RUN() { bash -c "$*"; }; fi
[ -f "$DATA/PG_VERSION" ] || RUN "$PGBIN/initdb -D $DATA -A trust -U postgres >/dev/null"
RUN "$PGBIN/pg_ctl -D $DATA -o '-p 5432 -k /tmp' -l $DATA/log -w start" || true
RUN "$PGBIN/psql -h /tmp -U postgres -tc \"select 1 from pg_roles where rolname='klx'\" | grep -q 1 || $PGBIN/psql -h /tmp -U postgres -c \"create role klx login password 'klx' superuser\""
RUN "$PGBIN/psql -h /tmp -U postgres -tc \"select 1 from pg_database where datname='klx'\" | grep -q 1 || $PGBIN/createdb -h /tmp -U postgres -O klx klx"
echo "PostgreSQL ready: jdbc:postgresql://localhost:5432/klx (klx/klx)"
