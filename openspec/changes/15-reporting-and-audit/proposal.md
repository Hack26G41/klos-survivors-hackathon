# Proposal

## Why

Audit provenance supports AT14 and makes its acceptance evidence independently reviewable.

## What Changes

- Install append-only events and provenance interfaces early. Implement scoped exports over domain read ports and link starting source rows and calculation constituents.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `audit-provenance` — Audit provenance.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/audit, backend/reports, db/migration/V013__audit.sql`.
- Prerequisites are 03-authentication-and-rbac.
- Mandatory acceptance mapping is AT14.
