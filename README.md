# KLX Learning Hub

Training management hub for the KLX Hackathon 2026: Employee, Manager, Training and Finance roles over one Spring Boot API and an Angular web app. Specifications live in [`docs/`](docs/architecture/overview.md) and [`openspec/`](openspec); what was built against them, and what deviates, is in [`docs/validation.md`](docs/validation.md) and [`docs/adr/decisions.md`](docs/adr/decisions.md).

| Part | Where | Stack |
|---|---|---|
| API | [`backend/`](backend) | Spring Boot 4.2, Java 21, Spring JDBC + Flyway, PostgreSQL 16, Spring Security (JWT + HttpOnly refresh cookie), Spring AI (OpenAI) |
| Web | [`frontend/`](frontend) | Angular 22 standalone components, built on the supplied UI kit (blueprint design, light/dark) |
| Scripts | [`scripts/`](scripts) | `dev-db.sh` local PostgreSQL, `login.sh` token helper, `smoke.py` API acceptance smoke |

## Run it locally

You need Java 21, Node 22+, and PostgreSQL 16 (or Docker). The participant data is **not** in this repository: extract the archive and point `KLX_DATA_DIR` at the folder that contains `01_Reference_Datasets/` and `02_Complementary_Datasets/`.

```sh
# 1. database (either)
scripts/dev-db.sh                      # local PostgreSQL 16 on :5432, role/db klx/klx
#   or: docker run -d -p 5432:5432 -e POSTGRES_USER=klx -e POSTGRES_PASSWORD=klx -e POSTGRES_DB=klx postgres:16

# 2. backend (imports all sources on first start; rerunning is idempotent)
export KLX_DATA_DIR=/path/to/Participants_folder
export KLX_DEMO_PASSWORD='choose-a-demo-password'      # default for local dev is Demo!2026
cd backend && ./mvnw spring-boot:run                   # http://localhost:8080

# 3. frontend (dev server proxies /api to :8080, so cookies are same-origin)
cd frontend && npm ci && npm start                     # http://localhost:4200
```

Sign in at http://localhost:4200 and pick a role (use separate browser profiles to be signed in as Training and Finance at once: one refresh cookie per profile). Demo identities (synthetic, `@example.invalid`): Employee `adriana.esteves.00279`, Manager `adriana.ramos.01875`, Training and Finance `pedro.almeida.luar.00030`. The password is whatever `KLX_DEMO_PASSWORD` is set to.

### Docker Compose

```sh
cp .env.example .env     # set the three secrets; never commit .env
docker compose up --build   # web on http://localhost:4200 (written but untested: no Docker daemon was available)
```

To start again from the organiser's files, `docker compose down -v && docker compose up -d --build` (deletes the local database). To reset the Azure database before the final comparison, see [`docs/azure-database-reset.md`](docs/azure-database-reset.md).

### Optional OpenAI model

Without an API key the assistant answers deterministically from the same typed tools and says so ("Deterministic" under *How was this answered?*). To phrase answers with an OpenAI model, set `OPENAI_API_KEY` (and optionally `OPENAI_MODEL`, default `gpt-6-sol`) in `.env` or the environment. The model never sees data outside the caller's scope and the code checks its numbers against tool results. The tool results for the question are sent to OpenAI, so they leave this machine.

## Tests and checks

```sh
cd backend && ./mvnw test                  # unit tests for boundary rules
cd frontend && npx ng build                # type-checked production build
python3 scripts/smoke.py                   # API acceptance smoke (needs a fresh, running backend); writes docs/acceptance/evidence/smoke-report.md
```

`smoke.py` creates assignments, requests and a configuration revision, so run it against a freshly imported database. Reset with `psql -c "drop database klx" -c "create database klx owner klx"` and restart the backend.

Acceptance cases AT01–AT17 (run against a freshly initialised, throw-away database; the report is written to `docs/acceptance/execution-report.md`):

```
python3 scripts/acceptance.py "$KLX_DATA_DIR" http://localhost:8080 --report docs/acceptance/execution-report.md --exports /path/outside/git
```

Functional assumptions and import diagnostics: [docs/assumptions.md](docs/assumptions.md).

## Configuration

| Variable | Purpose | Default |
|---|---|---|
| `KLX_DATA_DIR` | Folder with the participant datasets | `./data` |
| `KLX_DB_URL`, `KLX_DB_USER`, `KLX_DB_PASSWORD` | PostgreSQL | local `klx` |
| `KLX_JWT_SECRET` | HS256 signing secret, at least 32 characters. **Override outside dev.** | dev-only value |
| `KLX_DEMO_PASSWORD`, `KLX_DEMO_ENABLED` | Demo accounts for the four roles | `Demo!2026`, `true` |
| `KLX_COOKIE_SECURE` | Mark the refresh cookie `Secure` (set `true` behind HTTPS) | `false` |
| `KLX_AUTOLOAD` | Import the data folder on start | `true` |
| `OPENAI_API_KEY`, `OPENAI_MODEL`, `KLX_AI_ENABLED` | Optional OpenAI model | disabled without a key |

Keep the participant archive, raw files, generated personal data and credentials out of Git. `data/` and `.env` are ignored.

## What is and is not covered

Read [`docs/acceptance/execution-report.md`](docs/acceptance/execution-report.md) before trusting any claim. In short: the API smoke passes for AT01-AT17 where it can be checked without organizer golden outputs; model-dependent behavior, expiry transitions over advancing time, a clean-room VM run and Kubernetes/Azure delivery are **NOT RUN**.

## QA pass 1

See [docs/CHANGELOG-qa-pass-1.md](docs/CHANGELOG-qa-pass-1.md) for the per-item fixes and the open product decisions (items 11, 14, 15). Run `npm test` in `frontend/` for the Vitest specs and `./mvnw test` in `backend/` for the Java tests.

## Phase 1 (bug fixes)

See [docs/CHANGELOG-phase-1.md](docs/CHANGELOG-phase-1.md) and the manual QA script in [docs/qa/manual-test-script.md](docs/qa/manual-test-script.md). The app now has a language selector (EN, FR, PT); add strings with `tx('...')` and translate them in `frontend/src/i18n/msg.*.json`.

## Phase 2 (improvements)

See [docs/CHANGELOG-phase-2.md](docs/CHANGELOG-phase-2.md) for the per-item changes and the product-owner decisions. New: shareable list views (state in the URL), table tools (sort, columns, CSV, rows per page), Ctrl/Cmd+K search, a session expiry warning, sign-in rate limiting and audit filters with export. Sign-in rate limiting is in memory, keyed by login and client address (the last `X-Forwarded-For` entry when the peer is a private-network proxy).

## Phase 3 (new features)

See [docs/CHANGELOG-phase-3.md](docs/CHANGELOG-phase-3.md) for the items and the product-owner decisions. New: working notifications and scheduled reminders (email and Teams are optional and off by default: `KLX_MAIL_ENABLED`, `KLX_MAIL_FROM`, `KLX_TEAMS_WEBHOOK`; `klx.jobs.enabled` switches the schedulers), employee plan and calendar with ICS, team heatmap, delegation, approval SLA and comments, budget report, compliance trend and what-if, configuration impact preview, import dry run, IFCAM schedule and bulk catalogue actions. The scheduler assumes a single backend instance.

## Career paths, skills map, onboarding and course drafts

Career path for employees, a skills and workforce view (train or hire, people ready for review), onboarding paths for newcomers and assistant course drafts for skills the catalogue does not cover, all from one skills map in `backend/src/main/resources/career/framework.json`. Details and decisions: [docs/CHANGELOG-career-skills.md](docs/CHANGELOG-career-skills.md). Check: `python3 scripts/career_check.py "$KLX_DATA_DIR"` on a fresh database.

## Phase 4 (assistant history and agentic UI)

See [docs/CHANGELOG-phase-4.md](docs/CHANGELOG-phase-4.md). The Assistant is now a two-pane chat with server-side history per person and role, live phase and tool steps over server-sent events (`POST /api/v1/assistant/conversations/{id}/stream`, documented in `docs/architecture/openapi.json`), confirm-before-write action proposals, feedback, slash commands and @mentions. Answers still come only from the same role-scoped read tools as the screens. Retention is 90 days by default (Training can change it). Finance has no assistant.

