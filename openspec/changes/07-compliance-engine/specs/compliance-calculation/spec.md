# Spec Delta

## Purpose

Defines the observable behavior of compliance calculation in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Compliance calculation

The system SHALL implement compliance calculation according to Functional Design §2.4 and the shared clauses indexed for AT04 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT04 Compliance calculation

- **GIVEN** completed and incomplete mandatory obligations, recommendations, relevant validated certifications and the common reference date.
- **WHEN** compliance and training statuses are calculated and the reference date is advanced on an isolated test copy.
- **THEN** completion overrides overdue training; an incomplete obligation due today is At Risk and becomes Non-Compliant tomorrow; outside its warning window it is Compliant; apply inclusive warning boundaries and the 20-hour short-course threshold; pending or irrelevant certifications and recommendations do not inflate obligations; one overdue obligation makes its employee Non-Compliant; no obligations with known eligibility gives Not Applicable; distinguish training, obligation and employee rates and include At Risk in compliant numerators.

### Requirement: Applicable denominator

The system SHALL preserve all three compliance rate units and sum BU constituent counts.

#### Scenario: Applicable denominator

- **WHEN** the same scope includes known obligations, at-risk people and unresolved eligibility
- **THEN** rates include eligible At Risk results, label denominators and roll up by counting rather than averaging rates

### Requirement: Deadline precedence

The system SHALL evaluate obligation state deterministically at the configured reference date.

#### Scenario: Deadline precedence

- **WHEN** an incomplete obligation is exactly due today and the date advances one day
- **THEN** its status changes from At Risk to Non-Compliant and supported prior completion overrides overdue status
