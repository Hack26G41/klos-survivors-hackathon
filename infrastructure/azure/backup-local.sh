#!/usr/bin/env bash
set -euo pipefail
umask 077

destination=${1:?Usage: backup-local.sh /private/path/initial.dump}
if [[ -e "$destination" ]]; then
  printf >&2 'Backup destination already exists.\n'
  exit 1
fi

temporary=$(mktemp "$destination.XXXXXX")
trap 'rm -f -- "$temporary"' EXIT

# Preserve business records and accounts. Browser sessions are tied to the local deployment.
docker compose exec -T db pg_dump -U klx -d klx --format=custom \
  --no-owner --no-acl --exclude-table-data=public.user_session > "$temporary"
docker compose exec -T db pg_restore --list < "$temporary" >/dev/null
ln -- "$temporary" "$destination"
printf 'Verified PostgreSQL archive at %s.\n' "$destination"
