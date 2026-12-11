# Proposal

## Why

Platform access supports AT11 and makes its acceptance evidence independently reviewable.

## What Changes

- Store entitlement independently of provider activity and show both dimensions in authorized employee views.
- Excluded scope. Live provisioning.

## Capabilities

### New Capabilities

- `platform-access` — Platform access.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/platformaccess, db/migration/V011__access.sql`.
- Prerequisites are 03-authentication-and-rbac.
- Mandatory acceptance mapping is AT11.
