-- Phase 3: notifications and reminders, plan and calendar, approval SLA/comments/delegation, budgets, trends, scheduling.

-- A suspended offer is a catalogue status of its own, separate from inactive. Imported "[Offre suspendue]" titles keep working.
alter table course add column suspended boolean not null default false;
update course set suspended = true where title ilike '[Offre suspendue]%';

alter table ifcam_run add column trigger_kind text not null default 'MANUAL';

create table app_setting (
  key text primary key, value text not null, updated_at timestamptz not null default now(), updated_by text
);

create table notification_pref (
  employee_id uuid primary key references employee(id), email_optout boolean not null default false, updated_at timestamptz not null default now()
);

create table reminder_log (
  id bigserial primary key, sent_at timestamptz not null default now(),
  sender_employee_id uuid, sender_role text, recipient_employee_id uuid not null, obligation_key text,
  kind text not null, channel text not null, status text not null, detail text
);
create index on reminder_log (recipient_employee_id, kind, sent_at);

create table saved_filter (
  id uuid primary key default gen_random_uuid(), employee_id uuid not null references employee(id),
  page text not null, name text not null, query text not null, created_at timestamptz not null default now(),
  unique (employee_id, page, name)
);

create table delegation (
  id uuid primary key default gen_random_uuid(),
  delegator_employee_id uuid not null references employee(id), delegate_employee_id uuid not null references employee(id),
  role text not null, from_date date not null, to_date date not null,
  created_at timestamptz not null default now(), revoked_at timestamptz,
  check (to_date >= from_date), check (delegator_employee_id <> delegate_employee_id)
);

create table request_comment (
  id uuid primary key default gen_random_uuid(), request_id text not null references training_request(request_id),
  author_employee_id uuid not null references employee(id), author_role text not null, body text not null, created_at timestamptz not null default now()
);
create index on request_comment (request_id, created_at);

create table calendar_token (
  employee_id uuid primary key references employee(id), token text not null unique, created_at timestamptz not null default now()
);

create table budget (
  id uuid primary key default gen_random_uuid(), year int not null, business_unit text not null, cost_center text not null default '',
  amount numeric not null check (amount >= 0), updated_by text, updated_at timestamptz not null default now(),
  unique (year, business_unit, cost_center)
);

create table compliance_snapshot (
  taken_on date not null, scope_type text not null, scope_value text not null,
  employees int not null, compliant int not null, at_risk int not null, non_compliant int not null,
  primary key (taken_on, scope_type, scope_value)
);

alter table approval_decision add column on_behalf_of uuid references employee(id);
create index if not exists delegation_delegate_idx on delegation(delegate_employee_id) where revoked_at is null;
