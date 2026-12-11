# Proposal

## Why

Azure deployment supports AT16 and makes its acceptance evidence independently reviewable.

## What Changes

- Prepare idempotent VM scripts and approved image deployment pipeline with HTTPS, backup, smoke and rollback gates.
- Excluded scope. Automatic paid provisioning and AKS.

## Capabilities

### New Capabilities

- `azure-deployment` — Azure deployment.

### Modified Capabilities

None.

## Impact

- File ownership covers `infrastructure/azure, .github/workflows`.
- Prerequisites are 23-docker-and-kubernetes.
- Mandatory acceptance mapping is AT16.
