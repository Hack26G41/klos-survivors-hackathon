# KLX Learning Hub specifications

The project specifies a training management hub for the KLX Hackathon 2026. All 17 mandatory acceptance cases come from the supplied V4.0 Functional Design. Application implementation awaits approval.

- Start with the [architecture and document index](docs/architecture/overview.md).
- Review the [acceptance catalogue](docs/acceptance/cases.md) and [traceability matrix](docs/acceptance/traceability.md).
- Follow the [24-hour implementation plan](docs/execution-plan.md).
- See [specification progress](docs/progress.md) and the [validation and readiness review](docs/validation.md).

Use OpenSpec CLI 2.0.0 for the recorded validation. If absent, install the official CLI using `npm install -g @fission-ai/openspec@latest` and check its version and schema guidance. The repository has an initialized `spec-driven` workspace.

```sh
openspec list
openspec status --change 01-bootstrap-platform
openspec validate --all --strict --no-interactive
```

The existing Maven scaffold remains available for the implementation phase. Keep the participant archive, raw files, generated personal data, private exports, backup images and credentials outside public Git.
