# Spec Delta

## Purpose

Defines the observable behavior of business configuration in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Business configuration

The system SHALL implement business configuration according to Functional Design §2.5 and the shared clauses indexed for AT05 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT05 Business configuration

- **GIVEN** the default parameters in section 3.4 and a Training session.
- **WHEN** Training changes and saves a warning window or reference date, reloads the application, then restores the defaults.
- **THEN** persist the change and recalculate affected statuses, dashboards and AI results without code changes; restored defaults reproduce the baseline; preserve the fixed output schema and Manager–Training–Finance sequence.
