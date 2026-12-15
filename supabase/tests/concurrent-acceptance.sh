#!/bin/sh
# Run with the database owner on a disposable local Supabase database.
set -eu
case "${TEST_DATABASE_URL:-}" in
    postgres://*@localhost:*/*|postgresql://*@localhost:*/*|postgres://*@127.0.0.1:*/*|postgresql://*@127.0.0.1:*/*) ;;
    *) printf '%s\n' 'Set TEST_DATABASE_URL to a disposable loopback database.' >&2; exit 2 ;;
esac
work="$(mktemp -d)"
new_id() { uuidgen | tr 'A-Z' 'a-z'; }
client="$(new_id)"
staff_a="$(new_id)"
staff_b="$(new_id)"
agent_a="$(new_id)"
agent_b="$(new_id)"
conversation="$(new_id)"
sql() { psql "$TEST_DATABASE_URL" -X -q -v ON_ERROR_STOP=1 "$@"; }

cleanup() {
    sql >/dev/null <<SQL
begin;
delete from public.audit_events where resource_id='$conversation';
delete from public.conversation_assignments where conversation_id='$conversation';
delete from public.conversations where id='$conversation';
delete from public.employee_roles where employee_id in ('$agent_a','$agent_b');
delete from public.employees where id in ('$agent_a','$agent_b');
delete from auth.users where id in ('$client','$staff_a','$staff_b');
commit;
SQL
    rm -f "$work/ready" "$work/first.log" "$work/second.log"
    rmdir "$work"
}
trap cleanup EXIT

sql <<SQL
begin;
insert into auth.users(id,email,email_confirmed_at)
values ('$client','$client@example.invalid',now()),('$staff_a','$staff_a@example.invalid',now()),
       ('$staff_b','$staff_b@example.invalid',now());
insert into public.employees(id,user_id,display_name)
values ('$agent_a','$staff_a','Concurrent Test A'),('$agent_b','$staff_b','Concurrent Test B');
insert into public.employee_roles(employee_id,role) values ('$agent_a','AGENT'),('$agent_b','AGENT');
insert into public.conversations(id,client_id,status) values ('$conversation','$client','WAITING_FOR_AGENT');
commit;
SQL

sql >"$work/first.log" 2>&1 <<SQL &
begin;
set local role authenticated;
select set_config('request.jwt.claims','{"sub":"$staff_a","role":"authenticated","aal":"aal2"}',true);
select public.accept_conversation('$conversation');
\! touch '$work/ready'
select pg_sleep(2);
commit;
SQL
first=$!
attempt=0
while [ ! -f "$work/ready" ] && [ "$attempt" -lt 50 ]; do
    attempt=$((attempt+1))
    sleep 0.1
done
if [ ! -f "$work/ready" ]; then
    wait "$first" || cat "$work/first.log"
    exit 1
fi
sql >"$work/second.log" 2>&1 <<SQL
begin;
set local role authenticated;
select set_config('request.jwt.claims','{"sub":"$staff_b","role":"authenticated","aal":"aal2"}',true);
do \$\$
begin
    begin
        perform public.accept_conversation('$conversation');
        raise exception 'Second staff member unexpectedly accepted the same conversation';
    exception when sqlstate 'PT409' then null;
    end;
end \$\$;
rollback;
SQL
wait "$first"
test "$(sql -tA -c "select count(*) from public.conversation_assignments where conversation_id='$conversation' and unassigned_at is null and employee_id='$agent_a'")" = 1
printf '%s\n' 'Both staff sessions completed. Exactly one assignment was admitted.'
