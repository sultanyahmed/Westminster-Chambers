-- Run with psql as the database owner. Every fixture and write is rolled back.
\set ON_ERROR_STOP on
begin;
insert into auth.users(id,email,email_confirmed_at)
values ('00000000-0000-4000-8000-000000000001','westminster-test-a@example.invalid',now()),
       ('00000000-0000-4000-8000-000000000002','westminster-test-b@example.invalid',now()),
       ('00000000-0000-4000-8000-000000000003','westminster-test-staff@example.invalid',now());
insert into public.employees(id,user_id,display_name)
values ('00000000-0000-4000-8000-000000000013','00000000-0000-4000-8000-000000000003','Test Representative');
insert into public.employee_roles(employee_id,role)
values ('00000000-0000-4000-8000-000000000013','SUPERVISOR');

set local role authenticated;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000001","role":"authenticated","aal":"aal1"}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000011'; area uuid;
begin
  if (select count(*) from public.profiles)<>1 then raise exception 'Profile isolation failed'; end if;
  perform public.create_conversation(c);
  if (public.create_conversation(c)).id<>c then raise exception 'Draft idempotency failed'; end if;
  perform public.submit_chatbot_answer(c,(select id from public.chatbot_questions where question_key='category'),'family');
  perform public.request_agent_handover(c,true);
  if (public.request_agent_handover(c,true)).status <> 'WAITING_FOR_AGENT' then raise exception 'Handover failed'; end if;
  if has_table_privilege(current_user,'public.conversations','UPDATE') or
     has_table_privilege(current_user,'public.messages','INSERT') or
     has_table_privilege(current_user,'public.employee_roles','INSERT') then
    raise exception 'Untrusted writes granted';
  end if;
  begin
    perform public.accept_conversation(c);
    raise exception 'Staff assignment unexpectedly succeeded';
  exception when insufficient_privilege then null; end;
  select id into area from public.practice_areas where slug='family';
  perform public.create_appointment_request('00000000-0000-4000-8000-000000000014',area,'VIDEO',current_date+1,'MORNING',null,c);
  begin
    perform public.update_appointment_status('00000000-0000-4000-8000-000000000014','CONFIRMED');
    raise exception 'Client appointment approval unexpectedly succeeded';
  exception when insufficient_privilege then null; end;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000002","role":"authenticated","aal":"aal1","user_metadata":{"role":"ADMIN"}}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000011';
begin
  if exists(select 1 from public.conversations where id=c)
     or exists(select 1 from public.chatbot_answers where conversation_id=c)
     or exists(select 1 from public.appointment_requests)
     or exists(select 1 from public.waiting_queue()) then raise exception 'Client isolation failed'; end if;
  begin
    perform public.send_client_message(c,gen_random_uuid(),'Synthetic message');
    raise exception 'Cross-client send succeeded';
  exception when insufficient_privilege then null; end;
  begin
    perform public.request_agent_handover(c,true);
    raise exception 'Cross-client state transition succeeded';
  exception when insufficient_privilege then null; end;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000003","role":"authenticated","aal":"aal1"}',true);
do $$
begin
  if exists(select 1 from public.waiting_queue()) then raise exception 'Staff MFA enforcement failed'; end if;
end $$;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000003","role":"authenticated","aal":"aal2"}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000011';
        m uuid := '00000000-0000-4000-8000-000000000021';
        a uuid := '00000000-0000-4000-8000-000000000014';
begin
  if not exists(select 1 from public.waiting_queue() where id=c)
     or exists(select 1 from public.chatbot_answers where conversation_id=c) then
    raise exception 'Queue authorisation failed';
  end if;
  perform public.accept_conversation(c);
  begin
    perform public.accept_conversation(c);
    raise exception 'Duplicate assignment unexpectedly succeeded';
  exception when sqlstate 'PT409' then null; end;
  if (public.send_employee_message(c,m,'Synthetic reply')).id is distinct from
     (public.send_employee_message(c,m,'Synthetic reply')).id then raise exception 'Message retry failed'; end if;
  perform public.update_appointment_status(a,'UNDER_REVIEW');
  perform public.update_appointment_status(a,'CONFIRMED');
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000002","role":"authenticated","aal":"aal1"}',true);
do $$
begin
  if exists(select 1 from public.messages) then raise exception 'Private message exposed'; end if;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000001","role":"authenticated","aal":"aal1"}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000011'; m uuid;
begin
  if (select status from public.conversations where id=c)<>'ACTIVE' then raise exception 'Activation failed'; end if;
  select id into strict m from public.message_page(c);
  perform public.mark_conversation_read(c,m);
  if exists(select 1 from public.conversation_inbox() where unread) then raise exception 'Read marker failed'; end if;
  if (select count(*) from public.appointment_requests where status='CONFIRMED')<>1 then raise exception 'Appointment missing'; end if;
  begin
    perform public.send_employee_message(c,gen_random_uuid(),'Synthetic reply');
    raise exception 'Employee impersonation succeeded';
  exception when insufficient_privilege then null; end;
end $$;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000003","role":"authenticated","aal":"aal2"}',true);
select public.close_conversation('00000000-0000-4000-8000-000000000011');
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000001","role":"authenticated","aal":"aal1"}',true);
do $$
begin
  begin
    perform public.send_client_message('00000000-0000-4000-8000-000000000011',gen_random_uuid(),'Synthetic message');
    raise exception 'Closed conversation accepted a message';
  exception when sqlstate 'PT409' then null; end;
end $$;
reset role;
set local role anon;
do $$
begin
  if has_table_privilege(current_user,'public.messages','SELECT') then raise exception 'Anonymous chat read granted'; end if;
end $$;
reset role;
select 'All transactional workflow assertions passed' as result;
rollback;
