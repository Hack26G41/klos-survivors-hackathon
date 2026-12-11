# Proposal

## Why

Certification management supports AT08 and makes its acceptance evidence independently reviewable.

## What Changes

- Register evidence references, route paid requests through approval, validate with Training and link acyclic same-employee renewals. Supply as-of applicable certification versions to compliance.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `certification-management` — Certification management.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/certifications, db/migration/V009__certifications.sql`.
- Prerequisites are 10-training-approval-workflow.
- Mandatory acceptance mapping is AT08.
