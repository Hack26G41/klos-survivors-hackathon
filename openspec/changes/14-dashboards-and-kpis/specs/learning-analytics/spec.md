# Spec Delta

## Purpose

Defines the observable behavior of learning analytics in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Learning analytics

The system SHALL implement learning analytics according to Functional Design §2.7 and the shared clauses indexed for AT07 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT07 Learning analytics

- **GIVEN** Employee, Manager and Training sessions using the same scope, reference date and calculations.
- **WHEN** each opens the people dashboard and the Manager reminds an at-risk direct report.
- **THEN** Employee sees own training, recommendations, obligations, certifications, access and history; Manager sees only direct reports and their deadlines/risks; Training can inspect company, BU, population and employee views; company numerators and denominators reconcile with BU totals; the reminder is visible and audited; deny a non-report drill-down.

### Requirement: Coverage-aware metric computation

The system SHALL use documented inclusive activity dates and active-population denominators.

#### Scenario: Coverage-aware metric computation

- **WHEN** a row date is inside the selected interval despite a differently labelled filename, an employee has zero activity and an observed-hours value is absent
- **THEN** the dated row is included, the employee counts in the average denominator and missing hours are shown separately

### Requirement: Scoped drill-down

The system SHALL apply the same deterministic calculations to role-scoped dashboards.

#### Scenario: Scoped drill-down

- **WHEN** a Manager drills into a non-report or a permitted direct report
- **THEN** the non-report is denied and the permitted view agrees with the scoped metric constituents
