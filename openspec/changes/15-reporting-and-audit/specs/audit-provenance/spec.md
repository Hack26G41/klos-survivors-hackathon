# Spec Delta

## Purpose

Defines the observable behavior of audit provenance in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Audit provenance

The system SHALL implement audit provenance according to Functional Design §2.14 and the shared clauses indexed for AT14 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT14 Audit provenance

- **GIVEN** an import, a changed IFCAM field, a request decision, an assignment, a notification and an edited parameter.
- **WHEN** an authorized user inspects their audit history and exports learning/compliance results.
- **THEN** retain actor, event time, source file/row, relevant errors and before/after details; trace a directory field to its previous value, HR and any movement, and a KPI to contributing numerator/denominator records; restrict exports to the user’s scope and avoid unnecessary personal data.
