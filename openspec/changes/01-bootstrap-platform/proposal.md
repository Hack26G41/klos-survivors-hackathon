# Proposal

## Why

Platform bootstrap supports AT16 and makes its acceptance evidence independently reviewable.

## What Changes

- Move the scaffold into a Java 17 Maven reactor with an independently packaged MCP app and a standalone Angular workspace. Resolve pinned toolchains and capture dependency trees, lockfiles and image digests.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `platform-bootstrap` — Platform bootstrap.

### Modified Capabilities

None.

## Impact

- File ownership covers `pom.xml, backend/pom.xml, mcp-server/pom.xml, frontend/package.json`.
- Prerequisites are None.
- Mandatory acceptance mapping is AT16.
