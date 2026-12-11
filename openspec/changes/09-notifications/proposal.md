# Proposal

## Why

In app notifications supports AT06 and makes its acceptance evidence independently reviewable.

## What Changes

- Consume committed domain events with stable recipient/event keys and distinguish initialization from actual transitions. Keep read state and message history.
- Excluded scope. External delivery.

## Capabilities

### New Capabilities

- `in-app-notifications` — In app notifications.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/notifications, db/migration/V014__notifications.sql`.
- Prerequisites are 05-training-assignments, 07-compliance-engine, 10-training-approval-workflow, 11-certifications, 15-reporting-and-audit.
- Mandatory acceptance mapping is AT06.
