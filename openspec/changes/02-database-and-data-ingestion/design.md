# Design

## Context

This change delivers source ingestion under AT02. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes live provider apis.

## Decisions

Implement the adapter registry, raw provenance, staging and deterministic HR identity reconciliation. Seed reference data before foreign-key-dependent fixtures using the dependency order in the ingestion design.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Import the pack twice, preserve genuine attempts, and compare totals, nulls and unresolved diagnostics. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
