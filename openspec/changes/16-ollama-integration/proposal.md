# Proposal

## Why

Local inference supports AT12 and makes its acceptance evidence independently reviewable.

## What Changes

- Configure ChatClient and the local model router, digest checks and availability classification. Capture real tool and structured output behavior and measured embedding length.
- Excluded scope. Cloud fallback by default.

## Capabilities

### New Capabilities

- `local-inference` — Local inference.

### Modified Capabilities

None.

## Impact

- File ownership covers `backend/ai/model, infrastructure/docker`.
- Prerequisites are 01-bootstrap-platform.
- Mandatory acceptance mapping is AT12.
