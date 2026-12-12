alter table chat_conversation add column owner_user_id uuid references user_account(id);

-- A conversation created before account ownership was recorded can only be
-- attributed if there is exactly one account for its employee.
update chat_conversation conversation
set owner_user_id = owner.user_id
from (
  select employee_id, (array_agg(id))[1] as user_id
  from user_account
  group by employee_id
  having count(*) = 1
) owner
where conversation.owner_employee_id = owner.employee_id;

create index chat_conversation_owner_history_idx
  on chat_conversation (owner_user_id, owner_employee_id, owner_role, created_at desc)
  where not deleted;
