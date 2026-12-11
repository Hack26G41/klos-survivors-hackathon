# Proposal

## Why

Source ingestion supports AT02 and makes its acceptance evidence independently reviewable.

## What Changes

- Implement the adapter registry, raw provenance, staging and deterministic HR identity reconciliation. Seed reference data before foreign-key-dependent fixtures using the dependency order in the ingestion design.
- Excluded scope. Live provider APIs.

## Capabilities

### New Capabilities

- `source-ingestion` — Source ingestion.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/imports, backend/organization, db/migration/V002__imports.sql`.
- Prerequisites are 01-bootstrap-platform.
- Mandatory acceptance mapping is AT02.
