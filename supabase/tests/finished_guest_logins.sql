-- Run as a database owner against an isolated database. Synthetic rows roll back.
\set ON_ERROR_STOP on
begin;
insert into auth.users(id,is_anonymous,created_at,email,email_confirmed_at)
select uuid, true, now()-interval '1 day', null, null from unnest(array[
  '00000000-0000-4000-8000-000000000301','00000000-0000-4000-8000-000000000302',
  '00000000-0000-4000-8000-000000000303','00000000-0000-4000-8000-000000000304',
  '00000000-0000-4000-8000-000000000305','00000000-0000-4000-8000-000000000306'
]::uuid[]) uuid;
insert into auth.users(id,is_anonymous,email)
values ('00000000-0000-4000-8000-000000000307',false,'retired-staff@example.invalid');
insert into public.employees(id,user_id,display_name)
values ('00000000-0000-4000-8000-000000000308','00000000-0000-4000-8000-000000000307','Synthetic Agent');
insert into public.employee_roles(employee_id,role)
values ('00000000-0000-4000-8000-000000000308','AGENT');
insert into auth.sessions(id,user_id,created_at,updated_at)
values ('00000000-0000-4000-8000-000000000309','00000000-0000-4000-8000-000000000301',now()-interval '4 minutes',now()),
       ('00000000-0000-4000-8000-000000000310','00000000-0000-4000-8000-000000000306',now()-interval '1 minute',now());
insert into public.conversations(id,client_id,status,closed_at) values
  ('00000000-0000-4000-8000-000000000311','00000000-0000-4000-8000-000000000301','CLOSED',now()-interval '3 minutes'),
  ('00000000-0000-4000-8000-000000000312','00000000-0000-4000-8000-000000000302','CLOSED',now()-interval '1 minute'),
  ('00000000-0000-4000-8000-000000000313','00000000-0000-4000-8000-000000000303','CLOSED',now()-interval '3 minutes'),
  ('00000000-0000-4000-8000-000000000314','00000000-0000-4000-8000-000000000304','CLOSED',now()-interval '3 minutes'),
  ('00000000-0000-4000-8000-000000000315','00000000-0000-4000-8000-000000000305','CLOSED',now()-interval '3 minutes'),
  ('00000000-0000-4000-8000-000000000316','00000000-0000-4000-8000-000000000306','CLOSED',now()-interval '3 minutes'),
  ('00000000-0000-4000-8000-000000000317','00000000-0000-4000-8000-000000000303','WAITING_FOR_AGENT',null);
insert into public.conversation_assignments(conversation_id,employee_id,assigned_by)
values ('00000000-0000-4000-8000-000000000311','00000000-0000-4000-8000-000000000308','00000000-0000-4000-8000-000000000307');
insert into public.messages(conversation_id,sender_id,sender_type,body,client_message_id)
values ('00000000-0000-4000-8000-000000000311','00000000-0000-4000-8000-000000000301','CLIENT','Synthetic closure check',gen_random_uuid());
insert into public.conversation_reads(conversation_id,user_id,last_read_at)
values ('00000000-0000-4000-8000-000000000311','00000000-0000-4000-8000-000000000301',now());
insert into public.appointment_requests(client_id,conversation_id,practice_area_id,consultation_type,preferred_date,preferred_time_window)
select '00000000-0000-4000-8000-000000000301','00000000-0000-4000-8000-000000000311',
  id,'TELEPHONE',current_date,'MORNING' from public.practice_areas where slug='family';
insert into chambers_private.guest_retention_holds(guest_id,review_at)
values ('00000000-0000-4000-8000-000000000304',now()+interval '1 day');
insert into chambers_private.guest_deletion_requests(requester)
values ('00000000-0000-4000-8000-000000000305');

do $$
declare
  g uuid := '00000000-0000-4000-8000-000000000301';
  removed integer;
begin
  if has_function_privilege('authenticated','chambers_private.retire_finished_guest_logins()','EXECUTE') then
    raise exception 'A mobile or staff session can invoke login retirement'; end if;
  removed := chambers_private.retire_finished_guest_logins();
  if removed <> 1 then raise exception 'Unexpected number of finished guest logins removed: %',removed; end if;
  if exists(select 1 from auth.users where id=g)
     or exists(select 1 from auth.sessions where user_id=g)
     or exists(select 1 from public.profiles where id=g)
     or exists(select 1 from public.conversation_reads where user_id=g) then
    raise exception 'Finished guest login, session, profile or read marker remains'; end if;
  if not exists(select 1 from chambers_private.chat_record_owners where id=g and retired_at is not null)
     or not exists(select 1 from public.appointment_requests where client_id=g)
     or chambers_private.retire_finished_guest_logins()<>0 then
    raise exception 'Login retirement did not preserve linked records or could not be repeated'; end if;
end $$;

set local role authenticated;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000301","session_id":"00000000-0000-4000-8000-000000000309","aal":"aal1","is_anonymous":true}',true);
do $$
begin
  if public.chat_session_info() is not null or exists(select 1 from public.appointment_requests)
     or exists(select 1 from public.message_page('00000000-0000-4000-8000-000000000311')) then
    raise exception 'Retired guest retained private access using an old token'; end if;
end $$;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000307","aal":"aal2"}',true);
do $$
begin
  if not exists(select 1 from public.message_page('00000000-0000-4000-8000-000000000311') where body='Synthetic closure check') then
    raise exception 'Staff lost closed enquiry history'; end if;
end $$;

reset role;
update chambers_private.chat_record_owners set guest_created_at=now()-interval '90 days'
where id='00000000-0000-4000-8000-000000000301';
do $$
declare removed integer;
begin
  removed := chambers_private.purge_expired_guests();
  if removed<>1
     or exists(select 1 from public.conversations where id='00000000-0000-4000-8000-000000000311')
     or exists(select 1 from chambers_private.chat_record_owners where id='00000000-0000-4000-8000-000000000301') then
    raise exception 'The 90-day job did not remove the retired guest records'; end if;
end $$;
select 'Guest Auth retirement, staff history, old JWT access and the 90-day purge passed' as result;
rollback;
