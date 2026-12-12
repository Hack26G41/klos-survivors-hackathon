# KLX Learning Hub

Training management hub for the KLX Hackathon 2026: Employee, Manager, Training and Finance roles over one Spring Boot API and an Angular web app. Specifications live in [`docs/`](docs/architecture/overview.md) and [`openspec/`](openspec); what was built against them, and what deviates, is in [`docs/validation.md`](docs/validation.md) and [`docs/adr/decisions.md`](docs/adr/decisions.md).

| Part | Where | Stack |
|---|---|---|
| API | [`backend/`](backend) | Spring Boot 4.2, Java 21, Spring JDBC + Flyway, PostgreSQL 16, Spring Security (JWT + HttpOnly refresh cookie), OpenAI Responses API |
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
cp .env.example .env       # set the credentials locally
docker compose up --build # web on http://localhost:4200
```

### Assistant model

Set `OPENAI_API_KEY` in the backend environment or untracked `.env`. GPT-6.2 Sol matches generic questions to Learning Hub tools. Built-in rules handle supported questions with identifiers or private text and cover common queries when the API is unavailable. The backend checks permissions, retrieves records, saves conversation history, and applies approvals.

The assistant matches catalogue titles and retains search criteria within each conversation. GPT-6.2 Sol can phrase the next step from the search outcome. The backend supplies course titles, counts, filters, and request-review options from the active catalogue.

## Tests and checks

```sh
cd backend && ./mvnw test                  # unit tests for boundary rules
cd frontend && npx ng build                # type-checked production build
python3 scripts/smoke.py                   # API acceptance smoke (needs a fresh, running backend); writes docs/acceptance/evidence/smoke-report.md
```

`smoke.py` creates assignments, requests and a configuration revision, so run it against a freshly imported database. Reset with `psql -c "drop database klx" -c "create database klx owner klx"` and restart the backend.

## Configuration

| Variable | Purpose | Default |
|---|---|---|
| `KLX_DATA_DIR` | Folder with the participant datasets | `./data` |
| `KLX_DB_URL`, `KLX_DB_USER`, `KLX_DB_PASSWORD` | PostgreSQL | local `klx` |
| `KLX_JWT_SECRET` | HS256 signing secret, at least 32 characters. **Override outside dev.** | dev-only value |
| `KLX_DEMO_PASSWORD`, `KLX_DEMO_ENABLED` | Demo accounts for the four roles | `Demo!2026`, `true` |
| `KLX_COOKIE_SECURE` | Mark the refresh cookie `Secure` (set `true` behind HTTPS) | `false` |
| `KLX_AUTOLOAD` | Import the data folder on start | `true` |
| `OPENAI_API_KEY`, `OPENAI_MODEL`, `KLX_AI_ENABLED` | OpenAI routing | empty key, `gpt-6.2-sol`, `true` |

Keep the participant archive, raw files, generated personal data and credentials out of Git. `data/` and `.env` are ignored.

## What is and is not covered

The [acceptance report](docs/acceptance/execution-report.md) records the API smoke checks for AT01–AT17. It also lists the model checks, expiry transitions, clean-room VM run, and Kubernetes and Azure deployment checks still pending at the time of the report.
