# Proposal

## Why

Ifcam directory supports AT03 and makes its acceptance evidence independently reviewable.

## What Changes

- Build a two-pass full projection from frozen baseline: identities and eligibility first, manager resolution and graph repair second. Normalize old schema then produce canonical field diffs.
- Excluded scope. Live IFCAM upload and advanced leave handling.

## Capabilities

### New Capabilities

- `ifcam-directory` — Ifcam directory.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/ifcam, db/migration/V007__ifcam.sql`.
- Prerequisites are 02-database-and-data-ingestion, 08-business-configuration.
- Mandatory acceptance mapping is AT03.
