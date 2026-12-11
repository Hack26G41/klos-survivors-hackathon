# Proposal

## Why

Reproducible acceptance supports AT01, AT02, AT03, AT04, AT05, AT06, AT07, AT08, AT09, AT10, AT11, AT12, AT13, AT14, AT15, AT16, AT17 and makes its acceptance evidence independently reviewable.

## What Changes

- Freeze baseline input and result checksums, clone for acceptance mutations and restore the baseline for comparison. Record all outcomes and evidence.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `reproducible-acceptance` — Reproducible acceptance.

### Modified Capabilities

None.

## Impact

- File ownership covers `docs/acceptance/run-report.md, scripts/baseline`.
- Prerequisites are 06-ifcam-directory-automation, 09-notifications, 12-platform-access, 13-learning-paths, 15-reporting-and-audit, 21-ai-executive-insights, 22-frontend-integration, 24-azure-ubuntu-deployment.
- Mandatory acceptance mapping is AT01, AT02, AT03, AT04, AT05, AT06, AT07, AT08, AT09, AT10, AT11, AT12, AT13, AT14, AT15, AT16, AT17.
