# Spec Delta

## Purpose

Defines the observable behavior of in app notifications in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: In app notifications

The system SHALL implement in app notifications according to Functional Design §2.6 and the shared clauses indexed for AT06 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT06 In app notifications

- **GIVEN** a first data load containing existing pending items, then new mandatory assignments, recommendations, an approval in each stage and a deadline transition.
- **WHEN** the baseline is loaded, the corresponding new event occurs after initialization and an unchanged event is reprocessed.
- **THEN** create no retrospective notifications on first load, while keeping existing pending items visible; after initialization, show in-application notifications to authorized affected recipients for new assignment, recommendation, risk/overdue transition, pending approval, approval or rejection; route approval to its current stage and a reminder to the selected direct report; retain event history and do not duplicate an unchanged transition; external delivery is unnecessary.
