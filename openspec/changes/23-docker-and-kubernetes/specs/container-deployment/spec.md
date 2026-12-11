# Spec Delta

## Purpose

Defines the observable behavior of container deployment in the KLX Learning Hub and the conditions for verifying it.

## ADDED Requirements

### Requirement: Container deployment

Container deployments SHALL provide private durable dependencies behind the HTTPS edge.

#### Scenario: Verify container deployment

- **WHEN** the stack restarts and the network is inspected
- **THEN** database and model state persist, and database, model and MCP ports remain private
