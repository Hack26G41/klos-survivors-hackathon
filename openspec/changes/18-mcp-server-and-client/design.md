# Design

## Context

This change delivers delegated learning tools under AT12, AT15. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes business writes through tools.

## Decisions

Register only catalogue tools from the JSON contract and bind each call to a short-lived delegated service credential. Recheck user scopes in the backing services.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Verify Streamable HTTP schema, cross-role denial and expired delegation. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
