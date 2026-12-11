#!/usr/bin/env bash
# Prints a bearer token for a demo user: scripts/login.sh <login> <ROLE> [base-url]
set -euo pipefail
BASE="${3:-http://localhost:8080}"
curl -s -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d "{\"login\":\"$1\",\"password\":\"${KLX_DEMO_PASSWORD:-Demo!2026}\",\"role\":\"$2\"}" | python3 -c 'import sys,json;print(json.load(sys.stdin)["accessToken"])'
