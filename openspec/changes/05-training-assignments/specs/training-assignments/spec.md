# Spec Delta

## Purpose

Defines the observable behavior of training assignments in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Training assignments

The system SHALL implement training assignments according to Functional Design §2.1 and the shared clauses indexed for AT01 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT01 Training assignments

- **GIVEN** three active direct reports, an active free course and an optional recommendation, with Training and Manager sessions.
- **WHEN** Training makes a bulk mandatory assignment with a target date; the Manager recommends a course and assigns a mandatory course to a direct report; an Employee accepts a recommendation and self-enrols in the free course.
- **THEN** create one dated mandatory obligation per selected person/course and the appropriate notifications; preserve history; recommendations, accepted recommendations and voluntary enrolment stay visible without increasing the compliance denominator; permit accepting one or all recommendations.
