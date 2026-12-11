# Design

## Context

This change delivers learning path progress under AT17. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes business behaviors owned by prerequisite or dependent changes.

## Decisions

Persist ordered modules and assignment links. Project completion by authorized employee and distinct mandatory module with evidence references.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Verify 0, 60 and 100 percent, duplicates and the invalid zero-denominator path. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
