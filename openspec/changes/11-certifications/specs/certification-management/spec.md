# Spec Delta

## Purpose

Defines the observable behavior of certification management in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Certification management

The system SHALL implement certification management according to Functional Design §2.8 and the shared clauses indexed for AT08 in the [functional rules reference](../../../../../docs/source/functional-rules.md).

#### Scenario: AT08 Certification management

- **GIVEN** an Employee session and a certification with name, issuer, dates, role relevance and evidence reference.
- **WHEN** the Employee registers it, Training validates it, its expiry warning window is reached and then its expiry passes; a paid certification request and an explicitly linked renewal are also registered; Training then validates the renewal on an isolated test copy.
- **THEN** pending or irrelevant records do not create obligations; a validated relevant certification is Compliant before the window, At Risk inside it including expiry day, and Non-Compliant after expiry; paid certification uses the normal approval sequence. A pending renewal does not suspend the earlier certification or prevent its expiry causing Non-Compliant status. Once Training validates the relevant renewal, use its expiry date and count only the replacement obligation; preserve both records, their link and prior history. Advanced renewal analytics are optional.

### Requirement: Prospective renewal

The system SHALL retain the prior obligation until a relevant linked renewal is validated.

#### Scenario: Prospective renewal

- **WHEN** renewal remains pending while the original expires and Training later validates it
- **THEN** the prior obligation remains until validation and the replacement counts once from validation
