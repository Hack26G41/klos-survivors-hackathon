# Design

## Context

This change delivers local inference under AT12. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes cloud fallback by default.

## Decisions

Configure ChatClient and the local model router, digest checks and availability classification. Capture real tool and structured output behavior and measured embedding length.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Run model smoke tests and prove ordinary business endpoints survive an unavailable model. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
