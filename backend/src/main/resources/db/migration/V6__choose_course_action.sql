-- CHOOSE_COURSE: the assistant lists several matching courses and the person picks one to request.
alter table assistant_action drop constraint assistant_action_kind_check;
alter table assistant_action add constraint assistant_action_kind_check check (kind in ('REQUEST_COURSE','CHOOSE_COURSE','REMIND_PEOPLE','OPEN_VIEW'));
