# Proposal

## Why

Scoped knowledge supports AT12 and makes its acceptance evidence independently reviewable.

## What Changes

- Curate role-labelled knowledge and filter in the vector query before retrieval. Version by model digest and document checksum and use verified vector dimension.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `scoped-knowledge` — Scoped knowledge.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/ai/knowledge, db/migration/V017__knowledge.sql`.
- Prerequisites are 03-authentication-and-rbac, 04-training-catalogue, 16-ollama-integration.
- Mandatory acceptance mapping is AT12.
