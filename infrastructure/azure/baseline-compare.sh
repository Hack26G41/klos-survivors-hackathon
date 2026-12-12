#!/usr/bin/env bash
# Compares a database fingerprint (baseline-fingerprint.sql output, on stdin)
# with the fingerprint of a fresh load of the organiser's files.
# Exit 0 when they match, 1 with the differing lines when they do not.
# A table that is missing on one side counts as empty, so a backup taken
# before a later migration still matches when that migration only adds tables.
set -euo pipefail

expected=${1:-"$(dirname -- "${BASH_SOURCE[0]}")/baseline-expected.txt"}

# Tables whose size depends on the app version or on start-ups, not on what users did.
ignored='flyway_schema_history audit_event import_job import_diagnostic compliance_state compliance_snapshot user_session idempotency_key'

awk -F'|' -v ignored="$ignored" '
  BEGIN { n = split(ignored, list, " "); for (i = 1; i <= n; i++) skip["table:" list[i]] = 1 }
  /^#/ || NF < 2 { next }
  FNR == NR { want[$1] = $2; seen[$1] = 1; next }
  { got[$1] = $2; seen[$1] = 1 }
  END {
    bad = 0
    for (k in seen) {
      if (k in skip) continue
      w = (k in want) ? want[k] : 0; g = (k in got) ? got[k] : 0
      if (w != g) { printf "  %-50s expected %s, found %s\n", k, w, g; bad = 1 }
    }
    exit bad
  }
' "$expected" -
