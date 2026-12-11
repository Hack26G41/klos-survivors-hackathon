# Proposal

## Why

Compliance calculation supports AT04 and makes its acceptance evidence independently reviewable.

## What Changes

- Resolve as-of evidence separately from report intervals, merge training obligations at person/course grain, and materialize revisioned snapshots with eligibility diagnostics and distinct rates.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `compliance-calculation` — Compliance calculation.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/compliance, db/migration/V010__compliance.sql`.
- Prerequisites are 05-training-assignments, 06-ifcam-directory-automation, 08-business-configuration, 11-certifications.
- Mandatory acceptance mapping is AT04.
