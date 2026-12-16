\set ON_ERROR_STOP on
begin;
insert into auth.users(id,is_anonymous,created_at,email,email_confirmed_at) values
  ('00000000-0000-4000-8000-000000000141',true,now()-interval '90 days',null,null),
  ('00000000-0000-4000-8000-000000000142',true,now()-interval '89 days',null,null),
  ('00000000-0000-4000-8000-000000000143',true,now()-interval '95 days',null,null),
  ('00000000-0000-4000-8000-000000000144',false,now()-interval '100 days','retention-staff@example.invalid',now());
insert into chambers_private.guest_retention_holds(guest_id,review_at)
values ('00000000-0000-4000-8000-000000000143',now()+interval '1 day');
insert into public.conversations(id,client_id) values
  ('00000000-0000-4000-8000-000000000145','00000000-0000-4000-8000-000000000141'),
  ('00000000-0000-4000-8000-000000000146','00000000-0000-4000-8000-000000000142');
insert into public.messages(conversation_id,sender_id,sender_type,body,client_message_id) values
  ('00000000-0000-4000-8000-000000000145','00000000-0000-4000-8000-000000000141','CLIENT','Synthetic expired',gen_random_uuid()),
  ('00000000-0000-4000-8000-000000000146','00000000-0000-4000-8000-000000000142','CLIENT','Synthetic recent',gen_random_uuid());
insert into public.conversation_reads(conversation_id,user_id,last_read_at) values
  ('00000000-0000-4000-8000-000000000145','00000000-0000-4000-8000-000000000144',now());
insert into public.appointment_requests(client_id,conversation_id,practice_area_id,consultation_type,preferred_date,preferred_time_window)
select '00000000-0000-4000-8000-000000000141','00000000-0000-4000-8000-000000000145',id,'TELEPHONE',current_date,'MORNING'
from public.practice_areas where slug='family';
insert into chambers_private.guest_deletion_requests(id,requester) values
  ('00000000-0000-4000-8000-000000000147','00000000-0000-4000-8000-000000000141');

do $$
begin
  if has_function_privilege('authenticated','chambers_private.purge_guest(uuid)','EXECUTE')
      or has_function_privilege('service_role','chambers_private.purge_expired_guests()','EXECUTE') then
    raise exception 'Purge is accessible outside the database operator';
  end if;
  if chambers_private.purge_expired_guests() <> 1 then raise exception 'Unexpected number of guests removed'; end if;
  if exists(select 1 from auth.users where id='00000000-0000-4000-8000-000000000141')
      or exists(select 1 from public.profiles where id='00000000-0000-4000-8000-000000000141')
      or exists(select 1 from public.messages where conversation_id='00000000-0000-4000-8000-000000000145')
      or exists(select 1 from public.appointment_requests where client_id='00000000-0000-4000-8000-000000000141')
      or exists(select 1 from public.conversations where id='00000000-0000-4000-8000-000000000145') then
    raise exception 'Expired guest records remain';
  end if;
  if (select count(*) from auth.users where id in ('00000000-0000-4000-8000-000000000142',
      '00000000-0000-4000-8000-000000000143','00000000-0000-4000-8000-000000000144')) <> 3
      or not exists(select 1 from public.messages where conversation_id='00000000-0000-4000-8000-000000000146') then
    raise exception 'Recent guest, held guest or permanent user was affected';
  end if;
  if not exists(select 1 from chambers_private.guest_deletion_requests
        where id='00000000-0000-4000-8000-000000000147' and requester is null and completed_at is null) then
    raise exception 'Pending request cannot be reconciled after the scheduled purge';
  end if;
  if chambers_private.purge_expired_guests() <> 0 then raise exception 'Repeat purge was not idempotent'; end if;
end $$;
rollback;
