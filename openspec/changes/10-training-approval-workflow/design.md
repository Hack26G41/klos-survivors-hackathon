# Design

## Context

This change delivers training approvals under AT09. See the [architecture index](../../../docs/architecture/overview.md).

## Goals / Non-Goals

Deliver the capability checks in the delta. Excluded scope includes business behaviors owned by prerequisite or dependent changes.

## Decisions

Replay role-only seed decisions in sequence. Lock the request record during decisions and enforce stage, latest delegated approver and paid condition. Link implementation evidence explicitly.

Use the [REST contract](../../../docs/architecture/openapi.json) for public interfaces and the [data model](../../../docs/architecture/database.md) for constraints and migration ownership. Use current authorization scope for every resource query and write.

## Risks / Trade-offs

Run paid and rejected workflows, wrong stage denial and unrelated evidence exclusion. Preserve source rows and existing business histories on retry. For schema changes, rehearse rollback from backup and exercise migration against the snapshot clone.

## Verification

Apply the relevant assertions in the [mandatory case catalogue](../../../docs/acceptance/cases.md).
