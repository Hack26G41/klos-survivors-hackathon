-- Two more cards: choosing the course of an assignment, and approving or rejecting several requests at once.
alter table assistant_action drop constraint assistant_action_kind_check;
alter table assistant_action add constraint assistant_action_kind_check check (kind in (
  'REQUEST_COURSE','CHOOSE_COURSE','REMIND_PEOPLE','OPEN_VIEW',
  'WITHDRAW_REQUEST','APPROVE_REQUEST','REJECT_REQUEST','BULK_APPROVE','BULK_DECIDE','ASSIGN_COURSE','CHOOSE_ASSIGNMENT','DELEGATE','SWITCH_ROLE',
  'SET_REMINDER','REQUEST_PLAN','REQUEST_RENEWAL','CREATE_COURSE','SEND_REPORT'));
