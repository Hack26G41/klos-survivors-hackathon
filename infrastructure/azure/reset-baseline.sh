#!/usr/bin/env bash
# Puts the Azure database back to the organiser's baseline, only when asked.
#
# It runs before every deploy but does nothing unless KLX_RESET_BASELINE=true,
# which the pipeline sets only when someone runs it by hand (Actions, "Run
# workflow") with "Reset the database" ticked. Ordinary deploys never reset.
#
# Steps, in an order that never leaves the live database half done:
#   1. restore the clean baseline backup (or else the VM's initial one) into klx_baseline;
#   2. check it against baseline-expected.txt (a fresh load of the organiser's files).
#      If it does not match, stop here: the live database is untouched;
#   3. keep a private copy of the live database in $app_dir/backups (last 3 kept);
#   4. stop the app and swap klx_baseline in as klx.
# deploy.sh then starts the app, whose migrations bring the schema up to date.
set -euo pipefail
umask 077

here=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
repo_root=$(cd -- "$here/../.." && pwd)
app_dir=${KLX_DEPLOY_DIR:-"$HOME/klx-learning-hub"}
config="$app_dir/.env"
# The clean baseline staged by stage-baseline.sh; the VM's first backup otherwise.
seed="$app_dir/baseline.dump"
[[ -s "$seed" ]] || seed="$app_dir/initial.dump"

if [[ "${KLX_RESET_BASELINE:-false}" != true ]]; then
  printf 'No database reset requested. The data is kept.\n'
  exit 0
fi
printf 'Database reset to the organiser baseline requested, from %s.\n' "$(basename -- "$seed")"

if [[ ! -s "$seed" ]]; then
  printf >&2 'No baseline backup at %s. Nothing was changed.\n' "$seed"
  exit 1
fi

compose=(docker compose --project-name klx-learning-hub --env-file "$config"
  -f "$repo_root/compose.yaml" -f "$repo_root/compose.azure.yaml")
sql() { "${compose[@]}" exec -T db psql -U klx -d "$1" -v ON_ERROR_STOP=1 -Atq "${@:2}"; }

"${compose[@]}" up -d --wait --wait-timeout 90 db

# 1. Restore the backup next to the live database.
sql postgres -c 'set client_min_messages = warning' -c 'drop database if exists klx_baseline' -c 'create database klx_baseline owner klx'
"${compose[@]}" exec -T db pg_restore -U klx -d klx_baseline --no-owner --no-acl \
  --single-transaction --exit-on-error < "$seed"

# 2. Check it is the organiser's data and nothing else.
if ! sql klx_baseline < "$here/baseline-fingerprint.sql" | bash "$here/baseline-compare.sh"; then
  sql postgres -c 'drop database klx_baseline'
  printf >&2 'The backup does not match a fresh load of the organiser files (differences above).\n'
  printf >&2 'Nothing was changed: the live database and the app are as they were.\n'
  exit 1
fi
printf 'The backup matches a fresh load of the organiser files.\n'

# 3. Keep a private copy of what is being replaced.
mkdir -p "$app_dir/backups"
backup="$app_dir/backups/before-reset-$(date -u +%Y%m%dT%H%M%SZ).dump"
"${compose[@]}" exec -T db pg_dump -U klx -d klx -Fc > "$backup"
printf 'Kept the replaced database at %s.\n' "$backup"
ls -1t "$app_dir"/backups/before-reset-*.dump | tail -n +4 | xargs -r rm -f --

# 4. Swap it in while the app is stopped.
"${compose[@]}" stop backend frontend
sql postgres \
  -c "select pg_terminate_backend(pid) from pg_stat_activity where datname = 'klx' and pid <> pg_backend_pid()" \
  -c 'drop database klx' \
  -c 'alter database klx_baseline rename to klx' >/dev/null
printf 'Database reset applied. The deploy step now starts the app on it.\n'
