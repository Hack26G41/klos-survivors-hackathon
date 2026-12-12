-- Fingerprint of a Learning Hub database: the number of rows in every table,
-- requests by state and stage, and assignments by type and state.
-- It holds counts only, no personal data. A database freshly loaded from the
-- organiser's files gives baseline-expected.txt; anything a user did since
-- (a request, an approval, an enrolment, an assistant action) changes a count.
-- Works on every schema version from V1, so it can check a backup taken earlier.
select key || '|' || n
from (
  select 'table:' || table_name as key,
         (xpath('/row/c/text()',
                query_to_xml(format('select count(*) as c from %I.%I', table_schema, table_name),
                             false, true, '')))[1]::text as n
  from information_schema.tables
  where table_schema = 'public' and table_type = 'BASE TABLE'
  union all
  select 'request:' || state || '/' || coalesce(current_stage, '-'), count(*)::text
  from training_request group by state, current_stage
  union all
  select 'assignment:' || type || '/' || state, count(*)::text
  from training_assignment group by type, state
) f
order by key collate "C";
