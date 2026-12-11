# Proposal

## Why

Learning assistant supports AT12 and makes its acceptance evidence independently reviewable.

## What Changes

- Expose role-isolated conversations, evidence-backed answers and cancellable execution. Validate final answer before publishing content.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `learning-assistant` — Learning assistant.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/ai/chat, db/migration/V020__chat.sql`.
- Prerequisites are 19-agent-orchestration.
- Mandatory acceptance mapping is AT12.
