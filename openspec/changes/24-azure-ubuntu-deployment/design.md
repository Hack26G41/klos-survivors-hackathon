# Design

## Context

This change delivers azure deployment under AT16. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes automatic paid provisioning and aks.

## Decisions

Prepare idempotent VM scripts and approved image deployment pipeline with HTTPS, backup, smoke and rollback gates.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Run clean Ubuntu deployment rehearsal and tested database restore when a host is available. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
