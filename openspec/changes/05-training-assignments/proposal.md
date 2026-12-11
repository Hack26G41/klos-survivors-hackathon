# Proposal

## Why

Training assignments supports AT01 and makes its acceptance evidence independently reviewable.

## What Changes

- Resolve target snapshots inside the transaction, attach required dates, preserve assignment events and distinguish recommendation acceptance from obligation creation.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `training-assignments` — Training assignments.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/assignments, db/migration/V005__assignments.sql`.
- Prerequisites are 04-training-catalogue.
- Mandatory acceptance mapping is AT01.
