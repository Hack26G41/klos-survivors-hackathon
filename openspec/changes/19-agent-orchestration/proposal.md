# Proposal

## Why

Bounded agent execution supports AT12 and makes its acceptance evidence independently reviewable.

## What Changes

- Implement immutable context, bounded supervisor planning, execution persistence and permission-aware checkpoint recovery.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `bounded-agent-execution` — Bounded agent execution.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/ai/orchestration, db/migration/V019__execution.sql`.
- Prerequisites are 17-rag-knowledge-system, 18-mcp-server-and-client.
- Mandatory acceptance mapping is AT12.
