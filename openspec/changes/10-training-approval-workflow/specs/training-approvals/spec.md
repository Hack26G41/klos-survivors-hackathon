# Spec Delta

## Purpose

Defines the observable behavior of training approvals in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Training approvals

The system SHALL implement training approvals according to Functional Design §2.9 and the shared clauses indexed for AT09 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT09 Training approvals

- **GIVEN** a paid request with cost, duration and justification, the fixed approver roles and seeded decision history.
- **WHEN** Manager, Training and Finance act in sequence, and a separate request is rejected at an applicable stage.
- **THEN** derive Pending, Approved and Rejected consistently with the history; prevent Finance acting before prior approvals; only Training configures approver identities; rejection ends processing and creates no approved assignment; free voluntary enrolment bypasses approval; approved implementation requires explicitly linked activity evidence.

### Requirement: Stage integrity

The system SHALL require the active approval stage before changing request state.

#### Scenario: Stage integrity

- **WHEN** Finance attempts a paid decision before Training approval
- **THEN** the decision is denied and prior state and history remain intact
