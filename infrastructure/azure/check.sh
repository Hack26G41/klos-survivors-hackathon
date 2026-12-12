#!/usr/bin/env bash
set -euo pipefail

"$@" exec -T frontend wget -qO /dev/null http://127.0.0.1:8080/login
"$@" exec -T frontend wget -qO /dev/null http://backend:8080/actuator/health
"$@" exec -T db psql -U klx -d klx -v ON_ERROR_STOP=1 -Atc \
  "select count(*) from flyway_schema_history where success" | grep -Eq '^[1-9][0-9]*$'

printf 'Frontend, API, and migrated database are healthy.\n'
