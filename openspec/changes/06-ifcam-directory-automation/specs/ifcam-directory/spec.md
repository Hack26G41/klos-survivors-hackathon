# Spec Delta

## Purpose

Defines the observable behavior of ifcam directory in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Ifcam directory

The system SHALL implement ifcam directory according to Functional Design §2.3 and the shared clauses indexed for AT03 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT03 Ifcam directory

- **GIVEN** the previous directory, HR register, reference workbooks, rules in section 3 and all nine Employee_Movements records.
- **WHEN** Training runs a full synchronization at 10/12/2026, compares with the supplied previous directory and repeats the run against that same baseline.
- **THEN** export the exact 28-column contract and field-level Change Report; New Joiner is Added, Departure is Removed, Internalization preserves ExternalId and changes current identity/code/category/date/PIFOR, Manager Change changes the manager, BU Change changes structure and applicable PIFOR, Employee Data Change updates current personal fields, Internal Mobility changes its supplied attributes, PIFOR Recalculation changes applicable codes, and Unchanged creates no business diff; preserve existing presence including blank and set new presence to 1; apply internalization date before entry date; retain history, valid manager references and deterministic ordering; repeat runs reproduce the same baseline comparison without accumulation.

### Requirement: Exact export wire format

The system SHALL produce the IFCAM CSV in the fixed 28-column schema and documented encoding.

#### Scenario: Exact export wire format

- **WHEN** an export contains a quote, delimiter, missing date or new employee
- **THEN** escaping, BOM, CRLF, date format, blank handling and lexical append order conform to FD §3.5

### Requirement: Reproducible change comparison

The system SHALL compare normalized business values to the unchanged prior-directory baseline.

#### Scenario: Reproducible change comparison

- **WHEN** only default columns, renamed headers or PIFOR ordering differ
- **THEN** no Modified business event is emitted and schema normalization remains visible in diagnostics

### Requirement: Valid final manager graph

The system SHALL resolve final directory manager references and preserve the separate HR hierarchy.

#### Scenario: Valid final manager graph

- **WHEN** the current manager is unavailable or the final export contains a cycle
- **THEN** a legitimate fallback is used when eligible and the earliest cyclic output edge is cleared with an exception
