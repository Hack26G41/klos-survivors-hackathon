-- Assistant phase 1: more confirm-before-write actions, cards that resolve themselves, and personal reminders.
alter table assistant_action drop constraint assistant_action_kind_check;
alter table assistant_action add constraint assistant_action_kind_check check (kind in (
  'REQUEST_COURSE','CHOOSE_COURSE','REMIND_PEOPLE','OPEN_VIEW',
  'WITHDRAW_REQUEST','APPROVE_REQUEST','REJECT_REQUEST','BULK_APPROVE','ASSIGN_COURSE','DELEGATE','SWITCH_ROLE',
  'SET_REMINDER','REQUEST_PLAN','REQUEST_RENEWAL','CREATE_COURSE','SEND_REPORT'));
alter table assistant_action drop constraint assistant_action_status_check;
alter table assistant_action add constraint assistant_action_status_check check (status in ('PROPOSED','CONFIRMED','DISMISSED','FAILED','RESOLVED'));

create table personal_reminder (
  id uuid primary key,
  employee_id uuid not null references employee(id),
  obligation_key text not null, title text not null,
  deadline date not null, remind_on date not null,
  delivered_at timestamptz, created_at timestamptz not null default now(),
  unique (employee_id, obligation_key, remind_on)
);
