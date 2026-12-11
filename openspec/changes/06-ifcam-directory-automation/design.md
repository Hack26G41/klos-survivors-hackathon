# Design

## Context

This change delivers ifcam directory under AT03. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes live ifcam upload and advanced leave handling.

## Decisions

Build a two-pass full projection from frozen baseline: identities and eligibility first, manager resolution and graph repair second. Normalize old schema then produce canonical field diffs.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Golden byte contract, nine movements, original-row ordering and repeat synchronization. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
