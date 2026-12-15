-- Synthetic guests and a synthetic representative. Every record rolls back.
\set ON_ERROR_STOP on
begin;
insert into auth.users(id,is_anonymous,created_at,email,email_confirmed_at)
values ('00000000-0000-4000-8000-000000000081',true,now(),null,null),
       ('00000000-0000-4000-8000-000000000082',true,now(),null,null),
       ('00000000-0000-4000-8000-000000000083',false,now(),'wc-guest-staff@example.invalid',now());
insert into auth.sessions(id,user_id,created_at,updated_at)
values ('00000000-0000-4000-8000-000000000091','00000000-0000-4000-8000-000000000081',now(),now()),
       ('00000000-0000-4000-8000-000000000092','00000000-0000-4000-8000-000000000082',now(),now());
insert into public.employees(id,user_id,display_name)
values ('00000000-0000-4000-8000-000000000093','00000000-0000-4000-8000-000000000083','Test Guest Representative');
insert into public.employee_roles(employee_id,role) values ('00000000-0000-4000-8000-000000000093','AGENT');

set local role authenticated;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000081","session_id":"00000000-0000-4000-8000-000000000091","aal":"aal1","is_anonymous":true}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000094';
begin
  if (public.chat_session_info()->>'available')::boolean is distinct from true
    or (public.chat_session_info()->>'sign_out_required')::boolean is distinct from false
    then raise exception 'New guest session not recognised'; end if;
  if exists(select 1 from public.staff_account()) then raise exception 'Guest staff permission'; end if;
  if has_function_privilege(current_user,'public.reserve_consultation_email(uuid,uuid,text)','EXECUTE')
    then raise exception 'Guest can reserve an email outside the delivery function'; end if;
  begin
    perform public.start_named_enquiry(c,'   ','family');
    raise exception 'Blank name accepted';
  exception when invalid_parameter_value then null; end;
  begin
    perform public.start_named_enquiry(c,'Synthetic Guest','unknown-practice');
    raise exception 'Unknown practice accepted';
  exception when invalid_parameter_value then null; end;
  perform public.start_named_enquiry(c,'  Synthetic Guest  ','family');
  if not exists(select 1 from public.conversations where id=c and enquirer_name='Synthetic Guest' and subject='Family Law')
    or not exists(select 1 from public.chatbot_answers a join public.chatbot_questions q on q.id=a.question_id
      where a.conversation_id=c and q.question_key='category' and a.answer=to_jsonb('family'::text)) then
    raise exception 'Name or selected practice was not saved';
  end if;
  perform public.request_agent_handover(c,true);
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000082","session_id":"00000000-0000-4000-8000-000000000092","aal":"aal1","is_anonymous":true}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000094';
begin
  if exists(select 1 from public.conversations where id=c) then raise exception 'Other guest read the thread'; end if;
  begin
    perform public.send_client_message(c,gen_random_uuid(),'Synthetic chat');
    raise exception 'Other guest sent to the thread';
  exception when insufficient_privilege then null; end;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000083","aal":"aal2","is_anonymous":false}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000094';
begin
  if not exists(select 1 from public.staff_account()) or not exists(select 1 from public.waiting_queue() where id=c)
    then raise exception 'Authorised worker cannot see waiting queue'; end if;
  if exists(select 1 from public.conversations where id=c) then raise exception 'Unassigned worker can read the conversation'; end if;
  perform public.accept_conversation(c);
  if not exists(select 1 from public.conversations where id=c and enquirer_name='Synthetic Guest') then
    raise exception 'Assigned staff could not see the enquiry name';
  end if;
  perform public.send_employee_message(c,gen_random_uuid(),'Synthetic staff reply');
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000081","session_id":"00000000-0000-4000-8000-000000000091","aal":"aal1","is_anonymous":true}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000094';
begin
  if not exists(select 1 from public.message_page(c) where body='Synthetic staff reply')
    then raise exception 'Guest did not read assigned reply'; end if;
  perform public.send_client_message(c,gen_random_uuid(),'Synthetic guest reply');
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000083","aal":"aal2","is_anonymous":false}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000094';
begin
  perform public.close_conversation(c);
  if (public.chat_session_info()->>'sign_out_required')::boolean is distinct from false
    then raise exception 'Closing a client enquiry must not sign out the assigned representative'; end if;
  if not exists(select 1 from public.conversations where id=c and status='CLOSED' and enquirer_name='Synthetic Guest')
    or not exists(select 1 from public.message_page(c)) then raise exception 'Assigned staff lost the retained file'; end if;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000081","session_id":"00000000-0000-4000-8000-000000000091","aal":"aal1","is_anonymous":true}',true);
do $$
declare c uuid := '00000000-0000-4000-8000-000000000094';
begin
  if (public.chat_session_info()->>'sign_out_required')::boolean is distinct from true
    then raise exception 'Closure did not request sign-out for the affected guest session'; end if;
  if exists(select 1 from public.conversation_inbox() where id=c)
    or exists(select 1 from public.conversations where id=c)
    or exists(select 1 from public.message_page(c)) then raise exception 'Closed enquiry still visible to guest'; end if;
  begin
    perform public.create_conversation(c);
    raise exception 'A closed enquiry was reopened by its old request ID';
  exception when sqlstate 'PT409' then null; end;
  if (public.start_named_enquiry('00000000-0000-4000-8000-000000000096','Synthetic Guest','other')).subject <> 'General enquiry'
    then raise exception 'General enquiry was not created after closure'; end if;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000082","session_id":"00000000-0000-4000-8000-000000000092","aal":"aal1","is_anonymous":true}',true);
do $$
begin
  if (public.chat_session_info()->>'sign_out_required')::boolean is distinct from false
    then raise exception 'Closure wrongly requested sign-out for a different guest'; end if;
end $$;

reset role;
insert into auth.sessions(id,user_id,created_at,updated_at)
select '00000000-0000-4000-8000-000000000097','00000000-0000-4000-8000-000000000081',
       closed_at+interval '1 second',closed_at+interval '1 second'
from public.conversations where id='00000000-0000-4000-8000-000000000094';
set local role authenticated;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000081","session_id":"00000000-0000-4000-8000-000000000097","aal":"aal1","is_anonymous":true}',true);
do $$
begin
  if (public.chat_session_info()->>'sign_out_required')::boolean is distinct from false
    then raise exception 'A historical closure signed out a newer session'; end if;
end $$;

reset role;
set local role service_role;
select public.reserve_consultation_email('00000000-0000-4000-8000-000000000095','00000000-0000-4000-8000-000000000081',repeat('0',64));
select public.reserve_consultation_email('00000000-0000-4000-8000-000000000095','00000000-0000-4000-8000-000000000081',repeat('0',64));
reset role;
update auth.users set created_at=now()-interval '8 days' where id='00000000-0000-4000-8000-000000000081';
set local role authenticated;
do $$
declare c uuid := '00000000-0000-4000-8000-000000000094';
begin
  if (public.chat_session_info()->>'available')::boolean is distinct from false
    or exists(select 1 from public.message_page(c))
    or exists(select 1 from public.conversations where id='00000000-0000-4000-8000-000000000096')
    then raise exception 'Expired guest retains chat access'; end if;
end $$;
reset role;
select 'Guest identity, named intake, role isolation, replies, closed-enquiry removal and sign-out, expiry and email reservation passed' as result;
rollback;
