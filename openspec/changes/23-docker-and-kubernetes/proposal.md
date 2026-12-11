# Proposal

## Why

Container deployment supports AT16 and makes its acceptance evidence independently reviewable.

## What Changes

- Build three multi-stage images and private dependency networks. Use persistent model and database storage, health probes and Kustomize validation.
- Excluded scope. Business behaviors owned by prerequisite or dependent changes.

## Capabilities

### New Capabilities

- `container-deployment` — Container deployment.

### Modified Capabilities

None.

## Impact

- File ownership covers `compose.yml, infrastructure/nginx, infrastructure/kubernetes, frontend/Dockerfile, backend/Dockerfile, mcp-server/Dockerfile`.
- Prerequisites are 01-bootstrap-platform.
- Mandatory acceptance mapping is AT16.
