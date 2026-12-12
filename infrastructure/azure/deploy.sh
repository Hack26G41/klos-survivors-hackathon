#!/usr/bin/env bash
set -euo pipefail
umask 077

repo_root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
app_dir=${KLX_DEPLOY_DIR:-"$HOME/klx-learning-hub"}
config="$app_dir/.env"
seed="$app_dir/initial.dump"
active_release="$app_dir/active-images"
backend_pattern='^klx-backend:sha-[a-f0-9]{40}$'
frontend_pattern='^klx-frontend:sha-[a-f0-9]{40}$'

if [[ ! "${KLX_BACKEND_IMAGE:-}" =~ $backend_pattern || ! "${KLX_FRONTEND_IMAGE:-}" =~ $frontend_pattern ]]; then
  printf >&2 'Expected the backend and frontend commit-tagged images.\n'
  exit 1
fi
if [[ ! -r "$config" ]]; then
  printf >&2 'The VM configuration is missing at %s.\n' "$config"
  exit 1
fi

exec 9>"$app_dir/deploy.lock"
flock -w 120 9

compose=(docker compose --project-name klx-learning-hub --env-file "$config"
  -f "$repo_root/compose.yaml" -f "$repo_root/compose.azure.yaml")
"${compose[@]}" config --quiet
docker image inspect "$KLX_BACKEND_IMAGE" "$KLX_FRONTEND_IMAGE" >/dev/null
"${compose[@]}" pull db
"${compose[@]}" up -d --wait --wait-timeout 90 db

tables=$("${compose[@]}" exec -T db psql -U klx -d klx -v ON_ERROR_STOP=1 -Atc \
  "select count(*) from information_schema.tables where table_schema = 'public' and table_type = 'BASE TABLE'")
if [[ "$tables" == 0 && -s "$seed" ]]; then
  "${compose[@]}" exec -T db pg_restore -U klx -d klx --no-owner --no-acl \
    --single-transaction --exit-on-error < "$seed"
  printf 'Restored the initial PostgreSQL backup to the empty database.\n'
elif [[ "$tables" != 0 && -s "$seed" ]]; then
  printf 'Database already initialized. Preserving its current contents.\n'
fi

activate() {
  # Recreate Nginx with the backend so its upstream points at the current container.
  "${compose[@]}" up -d --no-build --no-deps --force-recreate --wait --wait-timeout 180 backend frontend &&
    bash "$repo_root/infrastructure/azure/check.sh" "${compose[@]}"
}

if ! activate; then
  if [[ -r "$active_release" ]]; then
    mapfile -t previous < "$active_release"
    if [[ "${previous[0]:-}" =~ $backend_pattern && "${previous[1]:-}" =~ $frontend_pattern ]]; then
      printf >&2 'Release checks failed. Trying the last healthy application images.\n'
      export KLX_BACKEND_IMAGE="${previous[0]}" KLX_FRONTEND_IMAGE="${previous[1]}"
      activate || printf >&2 'The previous images did not pass health checks.\n'
    fi
  fi
  exit 1
fi

release_tmp=$(mktemp "$app_dir/.active-images.XXXXXX")
printf '%s\n%s\n' "$KLX_BACKEND_IMAGE" "$KLX_FRONTEND_IMAGE" > "$release_tmp"
mv -- "$release_tmp" "$active_release"
