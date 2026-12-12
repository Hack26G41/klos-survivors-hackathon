-- Skills map, career paths, onboarding and AI course drafts.
-- Where a course came from: null for imported or manually created, AI_DRAFT for an assistant draft, AI_DRAFT_REJECTED once Training turns it down.
alter table course add column origin text;

-- Courses Training links to a skill by hand, and assistant drafts, on top of the title keywords in career/framework.json.
create table skill_course_link (
  skill_id text not null,
  course_id text not null references course(course_id),
  source text not null check (source in ('TRAINING', 'AI_DRAFT')),
  created_by uuid,
  created_at timestamptz not null default now(),
  primary key (skill_id, course_id)
);

alter table assistant_action drop constraint assistant_action_kind_check;
alter table assistant_action add constraint assistant_action_kind_check check (kind in (
  'REQUEST_COURSE','CHOOSE_COURSE','REMIND_PEOPLE','OPEN_VIEW',
  'WITHDRAW_REQUEST','APPROVE_REQUEST','REJECT_REQUEST','BULK_APPROVE','BULK_DECIDE','ASSIGN_COURSE','CHOOSE_ASSIGNMENT','DELEGATE','SWITCH_ROLE',
  'SET_REMINDER','REQUEST_PLAN','REQUEST_RENEWAL','CREATE_COURSE','SEND_REPORT',
  'START_CAREER_PATH','ASSIGN_ONBOARDING','DRAFT_COURSE'));
