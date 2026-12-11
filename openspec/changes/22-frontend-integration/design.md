# Design

## Context

This change delivers role aware workspace under AT01, AT07, AT10, AT11, AT12, AT13, AT15, AT17. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes business behaviors owned by prerequisite or dependent changes.

## Decisions

Implement the documented lazy routes and shared accessible shell using Material and scoped Tailwind. Generate typed clients from OpenAPI and wire guarded pages with explicit unavailable states.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Run Angular unit tests and Playwright role journeys against the baseline clone. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
