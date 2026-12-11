-- KLX Learning Hub core schema (PostgreSQL). See docs/architecture/database.md
create table business_configuration (
  revision int primary key,
  active boolean not null default false,
  reference_date date not null,
  interval_start date not null,
  interval_end date not null,
  short_hours numeric not null default 20,
  warning_short_days int not null default 15,
  warning_long_days int not null default 30,
  warning_cert_days int not null default 60,
  initial_deadline_days int not null default 30,
  at_risk_counts_as_compliant boolean not null default true,
  reminder_days int not null default 7,
  manager_approver_note text,
  training_approver_email text,
  finance_approver_email text,
  changed_by text, changed_at timestamptz not null default now()
);

create table employee (
  id uuid primary key default gen_random_uuid(),
  person_ref text unique,
  full_name text not null, short_name text,
  employee_type text, internal_code text, external_code text, organization text,
  business_unit text, other_bu text, team text, other_team text,
  email text, email_klx text, client_email text,
  profile text, seniority text,
  entry_date date, internalization_date date, leave_date date,
  role text, manager_name text, manager_email text,
  gender text, birth_date date, job_title text,
  is_active boolean not null default false,
  ifcam_external_id text,
  source_row int, source_hash text,
  created_by_movement text
);
create index on employee (lower(email_klx)); create index on employee (lower(email));
create index on employee (lower(manager_email));

create table employee_alias (
  alias text not null, employee_id uuid not null references employee(id),
  kind text not null, source text, primary key (alias, employee_id)
);
create index on employee_alias (employee_id);

create table employee_contract (
  id uuid primary key default gen_random_uuid(),
  person_ref text not null, source_row int, employee_id uuid references employee(id),
  business_unit text, entry_date date, internalization_date date, leave_date date,
  email_klx text, is_active boolean, unique (person_ref, source_row)
);

create table employee_movement (
  movement_id text primary key, scenario text, effective_date date,
  email_before text, external_id_before text, before_json jsonb, after_json jsonb,
  employee_id uuid references employee(id), applied boolean not null default false,
  applied_at timestamptz
);

create table user_account (
  id uuid primary key default gen_random_uuid(),
  employee_id uuid not null references employee(id),
  login text not null unique, password_hash text not null
);
create table user_role (user_id uuid references user_account(id), role text not null, primary key (user_id, role));
create table user_session (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references user_account(id), role text not null,
  refresh_hash text, family_id uuid not null, previous_hash text,
  created_at timestamptz not null default now(), expires_at timestamptz not null, revoked_at timestamptz
);

create table provider (code text primary key, name text);
create table course (
  id uuid primary key default gen_random_uuid(),
  course_id text not null unique, provider text not null, provider_content_id text,
  title text, description text, category text, duration_hours numeric, cost_eur numeric,
  active boolean not null default true, external_url text, version int not null default 1,
  updated_at timestamptz not null default now(),
  check (cost_eur is null or cost_eur >= 0), check (duration_hours is null or duration_hours >= 0)
);
create unique index on course (provider, provider_content_id) where provider_content_id is not null;

create table import_job (
  id uuid primary key default gen_random_uuid(),
  adapter text not null, file_name text, file_hash text not null,
  status text not null, rows_read int default 0, rows_loaded int default 0, rows_rejected int default 0,
  started_at timestamptz not null default now(), finished_at timestamptz, actor text,
  unique (adapter, file_hash)
);
create table import_diagnostic (
  id bigserial primary key, job_id uuid references import_job(id), severity text not null,
  code text not null, field text, source_file text, source_row int, message text, raw text
);
create index on import_diagnostic (job_id);

create table learning_activity (
  id uuid primary key default gen_random_uuid(),
  provider text not null, source_file text, source_row int, source_key text unique,
  employee_id uuid references employee(id), provider_email text, provider_user text,
  course_id text, provider_content_id text, content_name text,
  progress numeric, completion_date date, activity_date date, start_date date,
  registration_end date, hours numeric, estimated_hours numeric, request_id text,
  success text, attempts int, kind text, completed boolean not null default false
);
create index on learning_activity (employee_id); create index on learning_activity (course_id);
create index on learning_activity (request_id);

create table training_assignment (
  id uuid primary key default gen_random_uuid(),
  source_id text unique, employee_id uuid not null references employee(id),
  course_id text not null, type text not null check (type in ('MANDATORY','RECOMMENDED','VOLUNTARY')),
  assigned_date date not null, target_date date, state text not null default 'ACTIVE',
  actor text, origin text, accepted_at timestamptz,
  check (type <> 'MANDATORY' or target_date is not null)
);
create index on training_assignment (employee_id);

create table training_request (
  id uuid primary key default gen_random_uuid(),
  request_id text not null unique, employee_id uuid not null references employee(id),
  course_id text, certification_id text,
  request_date date not null, cost_eur numeric not null default 0, duration_hours numeric,
  justification text, cost_center text, state text not null, current_stage text,
  paid boolean not null default false, version int not null default 1, source text,
  check (cost_eur >= 0)
);
create table approval_decision (
  id uuid primary key default gen_random_uuid(),
  request_id text not null references training_request(request_id),
  sequence int not null, role text not null, decision text not null,
  decision_date date, actor_employee_id uuid references employee(id), comment text,
  unique (request_id, sequence)
);

create table certification (
  id uuid primary key default gen_random_uuid(),
  cert_id text not null unique, employee_id uuid not null references employee(id),
  name text not null, issuer text, obtained_date date, expiration_date date,
  role_relevant boolean not null default false, validation_state text not null,
  evidence_reference text not null, cost_eur numeric default 0,
  validated_at date, validated_by text, renews_cert_id text references certification(cert_id),
  source text
);

create table pifor_group (target_group text primary key, category text, codes text);
create table pifor_mapping (
  pifor_code text primary key, course_id text, provider_content_id text, initial_deadline_days int
);
create table ifcam_structure (bu text primary key, structure_id text not null);

create table learning_path (path_id text primary key, name text);
create table learning_path_module (
  path_id text references learning_path(path_id), module_id text, course_id text,
  mandatory boolean not null, sequence int not null, primary key (path_id, module_id),
  unique (path_id, sequence)
);
create table learning_path_assignment (
  assignment_id text primary key, employee_id uuid references employee(id),
  path_id text references learning_path(path_id), assigned_date date, target_date date
);
create table platform_access (
  access_id text primary key, employee_id uuid references employee(id), provider text,
  state text, renewal_date date
);

create table notification (
  id uuid primary key default gen_random_uuid(),
  recipient_employee_id uuid not null references employee(id), recipient_role text not null,
  type text not null, title text not null, body text, resource_type text, resource_id text,
  dedupe_key text not null, created_at timestamptz not null default now(), read_at timestamptz,
  unique (dedupe_key, recipient_employee_id, recipient_role)
);
create table compliance_state (  -- last known status for transition detection
  employee_id uuid not null, obligation_key text not null, status text not null,
  primary key (employee_id, obligation_key)
);
create table audit_event (
  id bigserial primary key, at timestamptz not null default now(),
  actor_employee_id uuid, actor_role text, action text not null,
  entity_type text, entity_id text, outcome text not null default 'OK',
  correlation_id text, before_json jsonb, after_json jsonb, source_ref text
);
create index on audit_event (entity_type, entity_id, at);

create table ifcam_run (
  id uuid primary key default gen_random_uuid(),
  reference_date date not null, config_revision int, created_at timestamptz not null default now(),
  actor text, input_hash text, status text not null, rows_out int, added int, modified int, removed int,
  exceptions jsonb
);
create table ifcam_directory_record (
  run_id uuid references ifcam_run(id), ordinal int, external_id text, data jsonb not null,
  primary key (run_id, ordinal)
);
create table ifcam_baseline_record (ordinal int primary key, external_id text unique, data jsonb not null);
create table ifcam_change (
  id bigserial primary key, run_id uuid references ifcam_run(id),
  external_id text, action text, field text, before_value text, after_value text
);

create table chat_conversation (
  id uuid primary key default gen_random_uuid(), owner_employee_id uuid not null, owner_role text not null,
  title text, created_at timestamptz not null default now(), deleted boolean not null default false
);
create table chat_message (
  id uuid primary key default gen_random_uuid(), conversation_id uuid references chat_conversation(id),
  seq int not null, role text not null, content text, citations jsonb, status text, created_at timestamptz default now(),
  unique (conversation_id, seq)
);
create table knowledge_document (
  id uuid primary key default gen_random_uuid(), title text, classification text, roles text,
  body text, tsv tsvector generated always as (to_tsvector('simple', coalesce(title,'')||' '||coalesce(body,''))) stored
);
create index on knowledge_document using gin (tsv);
create table idempotency_key (
  actor text, operation text, key text, request_hash text, response text, primary key (actor, operation, key)
);
