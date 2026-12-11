# Design

## Context

This change delivers scoped knowledge under AT12. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes business behaviors owned by prerequisite or dependent changes.

## Decisions

Curate role-labelled knowledge and filter in the vector query before retrieval. Version by model digest and document checksum and use verified vector dimension.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Verify denied chunks, duplicate ingest, removal and test-set retrieval. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
