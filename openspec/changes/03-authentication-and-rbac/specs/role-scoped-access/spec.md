# Spec Delta

## Purpose

Defines the observable behavior of role scoped access in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Role scoped access

The system SHALL implement role scoped access according to Functional Design §2.15 and the shared clauses indexed for AT15 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT15 Role scoped access

- **GIVEN** the separate demo-role sessions in section 3.9, an Employee profile and a profile outside the Manager’s direct reports.
- **WHEN** each role attempts authorized and unauthorized actions through the UI and direct data/API access, including AI.
- **THEN** Employee accesses own records but cannot validate certifications or configure rules; Manager accesses direct reports but is denied the non-report; Training manages company-wide functions; Finance sees relevant paid approvals without unrelated learning history; role selection never combines permissions.
