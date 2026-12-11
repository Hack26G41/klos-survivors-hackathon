# Proposal

## Why

Training approvals supports AT09 and makes its acceptance evidence independently reviewable.

## What Changes

- Replay role-only seed decisions in sequence. Lock the request record during decisions and enforce stage, latest delegated approver and paid condition. Link implementation evidence explicitly.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `training-approvals` — Training approvals.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/approvals, db/migration/V008__approvals.sql`.
- Prerequisites are 04-training-catalogue, 08-business-configuration.
- Mandatory acceptance mapping is AT09.
