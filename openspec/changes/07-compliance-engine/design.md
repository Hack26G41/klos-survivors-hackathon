# Design

## Context

This change delivers compliance calculation under AT04. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes business behaviors owned by prerequisite or dependent changes.

## Decisions

Resolve as-of evidence separately from report intervals, merge training obligations at person/course grain, and materialize revisioned snapshots with eligibility diagnostics and distinct rates.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Boundary, earliest deadline, unknown BU, certification and weighted aggregation tests. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
