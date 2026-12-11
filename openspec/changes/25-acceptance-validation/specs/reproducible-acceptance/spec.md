# Spec Delta

## Purpose

Defines the observable behavior of reproducible acceptance in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Reproducible acceptance

The system SHALL implement reproducible acceptance according to Functional Design §2.16 and the shared clauses indexed for AT16 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT16 Reproducible acceptance

- **GIVEN** a clean application environment, this FD and the supplied participant datasets.
- **WHEN** the team follows its run instructions, loads the inputs, executes AT01–AT17 and demonstrates the mandatory workflow end to end.
- **THEN** deliver a running PoC, its runnable implementation and run instructions, generated IFCAM CSV and Change Report, functional assumptions/import diagnostics, and one test execution report identifying each CaseID, result, actor/role, observed outcome and evidence; mark failures or unexecuted cases honestly; follow section 4.1 to preserve and reproduce baseline outputs without manually editing them; administrative submission rules remain in the Regulation.

#### Scenario: Isolated validation and baseline restore

- **GIVEN** the clean participant input and configured common reference date
- **WHEN** the initialized snapshot is cloned, mutated by tests, and restored for baseline comparison
- **THEN** the original baseline outputs are reproducible and the test evidence is stored separately
