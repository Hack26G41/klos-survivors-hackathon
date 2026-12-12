#!/usr/bin/env bash
set -euo pipefail
umask 077

app_dir=${KLX_DEPLOY_DIR:-"$HOME/klx-learning-hub"}
mkdir -p "$app_dir"
chmod 700 "$app_dir"
install -d -m 755 "$app_dir/data"

if [[ -e "$app_dir/.env" ]]; then
  printf 'Using the existing VM configuration at %s.\n' "$app_dir/.env"
  exit 0
fi

(
  set -o noclobber
  printf 'KLX_DB_PASSWORD=%s\n' "$(openssl rand -hex 32)"
  printf 'KLX_JWT_SECRET=%s\n' "$(openssl rand -hex 48)"
  printf 'KLX_DEMO_PASSWORD=%s\n' "$(openssl rand -hex 32)"
  printf 'KLX_DATA_HOST_DIR=%s\n' "$app_dir/data"
  printf 'KLX_AUTOLOAD=false\nKLX_DEMO_ENABLED=false\nKLX_WEB_BIND=0.0.0.0\nOPENAI_MODEL=gpt-6.2-sol\n'
) > "$app_dir/.env"
printf 'Created a private VM configuration at %s.\n' "$app_dir/.env"
