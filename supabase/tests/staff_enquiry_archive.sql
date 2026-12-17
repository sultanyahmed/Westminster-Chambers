-- Synthetic accounts only. Run as the database owner. All changes roll back.
\set ON_ERROR_STOP on
begin;
insert into auth.users(id,email,email_confirmed_at)
values ('00000000-0000-4000-8000-000000000201','archive-client@example.invalid',now()),
       ('00000000-0000-4000-8000-000000000202','archive-agent@example.invalid',now()),
       ('00000000-0000-4000-8000-000000000203','archive-other@example.invalid',now());
insert into public.employees(id,user_id,display_name)
values ('00000000-0000-4000-8000-000000000204','00000000-0000-4000-8000-000000000202','Synthetic Agent'),
       ('00000000-0000-4000-8000-000000000205','00000000-0000-4000-8000-000000000203','Synthetic Supervisor');
insert into public.employee_roles(employee_id,role)
values ('00000000-0000-4000-8000-000000000204','AGENT'),
       ('00000000-0000-4000-8000-000000000205','SUPERVISOR');

set local role authenticated;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000201","aal":"aal1"}',true);
select public.set_notification_preference(true);
select public.create_conversation('00000000-0000-4000-8000-000000000206');
select public.request_agent_handover('00000000-0000-4000-8000-000000000206',true);

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000202","aal":"aal2"}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000206';
begin
  perform public.accept_conversation(c);
  if (select status from public.conversations where id=c) is distinct from 'AGENT_ASSIGNED' then
    raise exception 'Assigning an enquiry with push enabled failed';
  end if;
  begin
    perform public.set_assigned_enquiry_archived(c,true);
    raise exception 'An open enquiry was archived';
  exception when sqlstate 'PT409' then null; end;
  perform public.send_employee_message(c,gen_random_uuid(),'Synthetic staff reply');
  perform public.close_conversation(c);
  perform public.set_assigned_enquiry_archived(c,true);
  perform public.set_assigned_enquiry_archived(c,true);
  if not exists(select 1 from public.conversation_assignments where conversation_id=c and archived_at is not null)
    or not exists(select 1 from public.message_page(c) where body='Synthetic staff reply') then
    raise exception 'Archive did not preserve the assigned conversation';
  end if;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000203","aal":"aal2"}',true);
do $$
begin
  begin
    perform public.set_assigned_enquiry_archived('00000000-0000-4000-8000-000000000206',false);
    raise exception 'Another worker restored the enquiry';
  exception when insufficient_privilege then null; end;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000202","aal":"aal1"}',true);
do $$
begin
  begin
    perform public.set_assigned_enquiry_archived('00000000-0000-4000-8000-000000000206',false);
    raise exception 'Archive changed without staff MFA';
  exception when insufficient_privilege then null; end;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000202","aal":"aal2"}',true);
select public.set_assigned_enquiry_archived('00000000-0000-4000-8000-000000000206',false);

reset role;
do $$
declare c uuid := '00000000-0000-4000-8000-000000000206';
begin
  if exists(select 1 from public.conversation_assignments where conversation_id=c and archived_at is not null)
    then raise exception 'Restore did not return the closed enquiry'; end if;
  if (select count(*) from public.audit_events where resource_id=c and action='archive_assigned_enquiry')<>1
    then raise exception 'Archive retry wrote a duplicate audit event'; end if;
  if (select count(*) from chambers_private.push_outbox where conversation_id=c and kind='ASSIGNED')<>1
    or (select count(*) from chambers_private.push_outbox where conversation_id=c and kind='MESSAGE')<>1 then
    raise exception 'Expected assignment and reply notification records';
  end if;
end $$;
select 'Push-enabled acceptance, closing, archive, restore, idempotency and staff isolation passed' as result;
rollback;
