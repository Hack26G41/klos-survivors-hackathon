# Spec Delta

## Purpose

Defines the observable behavior of scoped knowledge in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Scoped knowledge

Knowledge retrieval SHALL constrain results by role and document version before model context assembly.

#### Scenario: Verify scoped knowledge

- **WHEN** a denied document has the highest semantic similarity
- **THEN** only approved, in-scope chunks are returned

### Requirement: Mandatory module denominator

The system SHALL count distinct completed mandatory modules and preserve supporting evidence.

#### Scenario: Mandatory module denominator

- **WHEN** three of five mandatory modules are complete with duplicate evidence and an optional completed module
- **THEN** progress is 60 percent and remains incomplete
