# Spec Delta

## Purpose

Defines the observable behavior of training catalogue in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Training catalogue

The system SHALL implement training catalogue according to Functional Design §2.10 and the shared clauses indexed for AT10 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT10 Training catalogue

- **GIVEN** an existing catalogue entry with a pending mandatory obligation, its target date and a Training session.
- **WHEN** Training creates a separate active entry with title, description, category, duration, cost, provider and URL; searches and edits the existing entry from Given, then deactivates that same existing entry with the pending mandatory obligation; requests an AI-assisted suggestion.
- **THEN** validate required fields, support search/filter/edit, block new enrolment and new assignment after deactivation; retain existing mandatory obligations, target dates, compliance impact and history, and allow their completion; ground suggestions in available data; treat supplied example.invalid URLs as navigation fixtures.
