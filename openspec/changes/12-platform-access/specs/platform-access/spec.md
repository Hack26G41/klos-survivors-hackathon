# Spec Delta

## Purpose

Defines the observable behavior of platform access in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Platform access

The system SHALL implement platform access according to Functional Design §2.11 and the shared clauses indexed for AT11 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT11 Platform access

- **GIVEN** an employee with provider activity but no access fixture and employees with Active and Inactive access fixtures.
- **WHEN** the employee platform associations and access states are displayed.
- **THEN** show activity-based association separately from entitlement; no supplied entitlement means Unknown; display explicit Active and Inactive states without granting access through activity alone; no live provisioning is required.
