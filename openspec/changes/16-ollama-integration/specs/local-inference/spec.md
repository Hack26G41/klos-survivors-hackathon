# Spec Delta

## Purpose

Defines the observable behavior of local inference in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Local inference

The system SHALL keep business functions available when local inference is unavailable and expose an explicit AI availability state.

#### Scenario: Verify local inference

- **WHEN** Ollama is unreachable
- **THEN** business queries continue and AI reports temporary unavailability with no fabricated result
