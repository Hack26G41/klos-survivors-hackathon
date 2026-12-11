# Spec Delta

## Purpose

Defines the observable behavior of executive insights in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Executive insights

The system SHALL implement executive insights according to Functional Design §2.13 and the shared clauses indexed for AT13 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT13 Executive insights

- **GIVEN** the common baseline, dated provider coverage, requests, approvals, assignments, certifications and learning evidence.
- **WHEN** Training opens executive KPIs and changes company, BU, internal/external and employee filters; the Manager opens the authorized team view.
- **THEN** calculate all mandatory indicators using section 3.7, the same population and interval; distinguish distinct courses from participations and observed hours from estimated duration; include zero-activity active employees in average-hours denominators; return N/A for zero denominators; AI and both dashboards agree; apply the activity-date selection in section 3.7 without an additional filename-period filter; retain historical completion evidence for compliance; label missing coverage and do not invent annual trends.

### Requirement: Executive explanations

The system SHALL explain only the official scoped indicators and the limitations of their coverage.

#### Scenario: Executive explanations

- **WHEN** a user asks for an annual trend from incomplete dated extracts
- **THEN** the response cites available metrics, identifies coverage limits and omits unsupported trends
