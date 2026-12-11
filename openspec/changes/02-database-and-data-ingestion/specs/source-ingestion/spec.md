# Spec Delta

## Purpose

Defines the observable behavior of source ingestion in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Source ingestion

The system SHALL implement source ingestion according to Functional Design §2.2 and the shared clauses indexed for AT02 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT02 Source ingestion

- **GIVEN** the three supplied provider CSVs, their original headers and periods, and a clean import state.
- **WHEN** all files are imported twice and their activity, completion and observed hours are displayed.
- **THEN** the second import adds no duplicate activity or counts; retain genuine attempts and source row provenance; IFCAM completion requires first-completion evidence and minutes become hours; LinkedIn uses its completion evidence and viewed hours; Pluralsight normalizes its raw 0–1 scale to 0–100: raw 1 is complete and raw 0.5 is partial; use TotalHours; missing hours remain missing; apply the identity rules in section 3.3, retaining unmatched or conflicting identities in diagnostics without name-only matching or invented employees.

### Requirement: Immutable source replay

The system SHALL retain source identity and row provenance without duplicating a staged attempt on a file replay.

#### Scenario: Immutable source replay

- **WHEN** the same provider extract is submitted twice
- **THEN** the second import adds zero activities and genuine attempts remain distinguishable

### Requirement: Reconciliation ambiguity

The system SHALL exclude ambiguous activity from current scoped KPIs while preserving source diagnostics.

#### Scenario: Reconciliation ambiguity

- **WHEN** candidate aliases disagree or no documented cross-source identifier exists
- **THEN** the activity remains unresolved with original row evidence and no employee is invented
