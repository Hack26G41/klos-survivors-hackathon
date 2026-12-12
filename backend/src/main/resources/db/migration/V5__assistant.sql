-- Phase 4: assistant conversation history, rich blocks, feedback and confirm-before-write actions.
alter table chat_conversation add column pinned boolean not null default false;
alter table chat_conversation add column updated_at timestamptz not null default now();
alter table chat_conversation add column deleted_at timestamptz;
alter table chat_conversation add column title_custom boolean not null default false;
update chat_conversation set updated_at = created_at;
create index chat_conversation_owner_idx on chat_conversation(owner_employee_id, owner_role, updated_at desc) where not deleted;

alter table chat_message add column blocks jsonb;
alter table chat_message add column feedback_rating text check (feedback_rating in ('UP','DOWN'));
alter table chat_message add column feedback_reason text;

create table assistant_action (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references chat_conversation(id) on delete cascade,
  message_id uuid references chat_message(id) on delete cascade,
  owner_employee_id uuid not null, owner_role text not null,
  kind text not null check (kind in ('REQUEST_COURSE','REMIND_PEOPLE','OPEN_VIEW')),
  title text not null, payload jsonb not null,
  status text not null default 'PROPOSED' check (status in ('PROPOSED','CONFIRMED','DISMISSED','FAILED')),
  result jsonb, created_at timestamptz not null default now(), decided_at timestamptz
);
create index assistant_action_msg_idx on assistant_action(message_id);
