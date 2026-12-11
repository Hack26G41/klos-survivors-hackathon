# Proposal

## Why

Business configuration supports AT05 and makes its acceptance evidence independently reviewable.

## What Changes

- Persist typed immutable config revisions and a compare-and-swap active pointer. Trigger dependent recalculation and expose the last coherent result revision while rebuilding.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `business-configuration` — Business configuration.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/configuration, db/migration/V006__configuration.sql`.
- Prerequisites are 03-authentication-and-rbac.
- Mandatory acceptance mapping is AT05.
