# Spec Delta

## Purpose

Defines the observable behavior of learning path progress in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Learning path progress

The system SHALL implement learning path progress according to Functional Design §2.17 and the shared clauses indexed for AT17 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT17 Learning path progress

- **GIVEN** assigned multi-module paths and the supplied provider and supplementary evidence.
- **WHEN** module and path progress are calculated for not-started, partially complete and complete assignments; duplicate completion evidence and an isolated zero-module definition are tested.
- **THEN** count each completed mandatory module once; divide completed mandatory modules by all mandatory modules; three of five is 60% and five of five is 100%; optional modules do not change the denominator; link completion to evidence; a zero-module path yields N/A and a validation error rather than 100%.
