begin;
create function public.create_conversation(p_id uuid)
returns public.conversations language plpgsql security definer set search_path = '' as $$
declare u uuid := chambers_private.actor(); c public.conversations;
begin
  perform pg_advisory_xact_lock(hashtextextended(u::text,415));
  select * into c from public.conversations where client_id=u and (id=p_id or status='BOT_ACTIVE')
    order by (id=p_id) desc limit 1;
  if found then return c; end if;
  perform chambers_private.rate('conversation',5,60);
  insert into public.conversations(id,client_id) values(p_id,u) returning * into c;
  return c;
end $$;

create function public.submit_chatbot_answer(p_conversation uuid,p_question uuid,p_answer text)
returns void language plpgsql security definer set search_path = '' as $$
declare q public.chatbot_questions; c public.conversations; a public.practice_areas;
begin
  select * into c from public.conversations where id=p_conversation and client_id=chambers_private.actor() for update;
  if not found or c.status <> 'BOT_ACTIVE' then raise exception 'Enquiry unavailable' using errcode='42501'; end if;
  select * into strict q from public.chatbot_questions where id=p_question and enabled;
  p_answer := btrim(p_answer);
  if p_answer is null or char_length(p_answer) not between 1 and 1000 then
    raise exception 'Invalid answer' using errcode='22023';
  end if;
  perform chambers_private.rate('answer',60,10);
  if q.input_type='CATEGORY' then
    if p_answer <> 'other' then
      select * into a from public.practice_areas where slug=p_answer and enabled;
      if not found then raise exception 'Invalid service' using errcode='22023'; end if;
    end if;
    update public.conversations set practice_area_id=a.id,subject=coalesce(a.title,'General enquiry'),updated_at=now()
      where id=c.id;
  elsif q.input_type='CHOICE' and not (q.options ? p_answer) then
    raise exception 'Invalid choice' using errcode='22023';
  end if;
  insert into public.chatbot_answers(conversation_id,question_id,answer) values(c.id,q.id,to_jsonb(p_answer))
  on conflict (conversation_id,question_id) do update set answer=excluded.answer,updated_at=now();
end $$;

create function public.request_agent_handover(p_conversation uuid,p_immediate boolean)
returns public.conversations language plpgsql security definer set search_path = '' as $$
declare c public.conversations;
begin
  select * into c from public.conversations where id=p_conversation and client_id=chambers_private.actor() for update;
  if not found then raise exception 'Enquiry unavailable' using errcode='42501'; end if;
  if c.status in ('WAITING_FOR_AGENT','AGENT_ASSIGNED','ACTIVE') then return c; end if;
  if c.status <> 'BOT_ACTIVE' then raise exception 'Enquiry unavailable' using errcode='42501'; end if;
  if p_immediate is distinct from true and exists (
      select 1 from public.chatbot_questions q where q.enabled and not exists (
        select 1 from public.chatbot_answers a where a.conversation_id=c.id and a.question_id=q.id
      )) then raise exception 'Complete the enquiry first' using errcode='22023'; end if;
  update public.conversations set status='WAITING_FOR_AGENT',updated_at=clock_timestamp() where id=c.id returning * into c;
  perform chambers_private.audit('handover','conversation',c.id);
  return c;
end $$;

create function public.waiting_queue(p_limit integer default 30,p_after_time timestamptz default null,p_after_id uuid default null)
returns table(id uuid,subject text,practice_area_id uuid,queued_at timestamptz,urgency jsonb)
language sql stable security definer set search_path = '' as $$
  select c.id,c.subject,c.practice_area_id,c.updated_at,
    (select a.answer from public.chatbot_answers a join public.chatbot_questions q on q.id=a.question_id
       where a.conversation_id=c.id and q.question_key='urgency')
  from public.conversations c
  where c.status='WAITING_FOR_AGENT' and chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN']) is not null
    and (p_after_time is null or (c.updated_at,c.id)>(p_after_time,p_after_id))
  order by c.updated_at,c.id limit least(greatest(coalesce(p_limit,30),1),100)
$$;

create function public.accept_conversation(p_conversation uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare e uuid := chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN']); c public.conversations;
begin
  if e is null then raise exception 'Staff permission required' using errcode='42501'; end if;
  select * into c from public.conversations where id=p_conversation for update;
  if not found or c.status <> 'WAITING_FOR_AGENT' or c.client_id=auth.uid() then
    raise exception 'Enquiry no longer available' using errcode='PT409';
  end if;
  insert into public.conversation_assignments(conversation_id,employee_id,assigned_by) values(c.id,e,auth.uid());
  update public.conversations set status='AGENT_ASSIGNED', representative=(select display_name from public.employees where id=e),
    updated_at=clock_timestamp() where id=c.id;
  perform chambers_private.audit('assign','conversation',c.id);
end $$;

create function public.transfer_conversation(p_conversation uuid,p_employee uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare c public.conversations; e public.employees;
begin
  if chambers_private.staff(array['SUPERVISOR','ADMIN']) is null then
    raise exception 'Staff permission required' using errcode='42501';
  end if;
  select * into c from public.conversations where id=p_conversation for update;
  select * into e from public.employees where id=p_employee and active
    and exists(select 1 from public.employee_roles where employee_id=p_employee);
  if c.id is null or c.status not in ('AGENT_ASSIGNED','ACTIVE') or e.id is null or e.user_id=c.client_id then
    raise exception 'Transfer unavailable' using errcode='22023';
  end if;
  if exists(select 1 from public.conversation_assignments where conversation_id=c.id and employee_id=e.id and unassigned_at is null)
    then return; end if;
  update public.conversation_assignments set unassigned_at=clock_timestamp() where conversation_id=c.id and unassigned_at is null;
  insert into public.conversation_assignments(conversation_id,employee_id,assigned_by) values(c.id,e.id,auth.uid());
  update public.conversations set representative=e.display_name,updated_at=clock_timestamp() where id=c.id;
  perform chambers_private.audit('transfer','conversation',c.id);
end $$;

create function public.close_conversation(p_conversation uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare c public.conversations; e uuid := chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN']);
begin
  select * into c from public.conversations where id=p_conversation for update;
  if e is null or not found or not (
    exists(select 1 from public.conversation_assignments where conversation_id=c.id and employee_id=e and unassigned_at is null)
    or chambers_private.staff(array['SUPERVISOR','ADMIN']) is not null
  ) then raise exception 'Staff permission required' using errcode='42501'; end if;
  if c.status not in ('WAITING_FOR_AGENT','AGENT_ASSIGNED','ACTIVE') then
    raise exception 'Enquiry cannot be closed' using errcode='PT409';
  end if;
  -- Preserve the final assignee for post-closure read access.
  update public.conversations set status='CLOSED',closed_at=clock_timestamp(),updated_at=clock_timestamp() where id=c.id;
  perform chambers_private.audit('close','conversation',c.id);
end $$;

create function chambers_private.send_message(p_conversation uuid,p_message uuid,p_body text,p_sender text)
returns public.messages language plpgsql set search_path = '' as $$
declare c public.conversations; m public.messages; u uuid := chambers_private.actor();
begin
  select * into c from public.conversations where id=p_conversation for update;
  if not found or (p_sender='CLIENT' and c.client_id<>u) or (p_sender='EMPLOYEE' and not exists(
     select 1 from public.conversation_assignments a where a.conversation_id=c.id and a.unassigned_at is null
       and a.employee_id=chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN'])
  )) then raise exception 'Conversation unavailable' using errcode='42501'; end if;
  p_body := btrim(p_body);
  select * into m from public.messages where conversation_id=c.id and sender_id=u and client_message_id=p_message;
  if found then
    if m.body is distinct from p_body or m.sender_type<>p_sender then
      raise exception 'Message identifier already used' using errcode='PT409';
    end if;
    return m;
  end if;
  if c.status not in ('AGENT_ASSIGNED','ACTIVE') then
    raise exception 'Conversation is unavailable for sending' using errcode='PT409';
  end if;
  if p_message is null or p_body is null or char_length(p_body) not between 1 and 4000 then
    raise exception 'Invalid message' using errcode='22023';
  end if;
  perform chambers_private.rate('message',45,1);
  insert into public.messages(conversation_id,sender_id,sender_type,body,client_message_id)
    values(c.id,u,p_sender,p_body,p_message) returning * into m;
  update public.conversations set status='ACTIVE', updated_at=m.created_at, last_message_at=m.created_at,
    last_employee_message_at=case when p_sender='EMPLOYEE' then m.created_at else last_employee_message_at end
    where id=c.id;
  return m;
end $$;
create function public.send_client_message(p_conversation uuid,p_message uuid,p_body text)
returns public.messages language sql security definer set search_path = '' as $$
  select chambers_private.send_message(p_conversation,p_message,p_body,'CLIENT')
$$;
create function public.send_employee_message(p_conversation uuid,p_message uuid,p_body text)
returns public.messages language sql security definer set search_path = '' as $$
  select chambers_private.send_message(p_conversation,p_message,p_body,'EMPLOYEE')
$$;

create function public.mark_conversation_read(p_conversation uuid,p_message uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare t timestamptz; u uuid := chambers_private.actor();
begin
  if not chambers_private.can_read(p_conversation) then raise exception 'Conversation unavailable' using errcode='42501'; end if;
  select created_at into t from public.messages where id=p_message and conversation_id=p_conversation;
  if not found then raise exception 'Message unavailable' using errcode='22023'; end if;
  insert into public.conversation_reads as r(conversation_id,user_id,last_read_at) values(p_conversation,u,t)
  on conflict (conversation_id,user_id) do update set last_read_at=greatest(r.last_read_at,excluded.last_read_at);
end $$;

create function public.conversation_inbox(p_limit integer default 20,p_before_time timestamptz default null,p_before_id uuid default null)
returns table(id uuid, subject text, status text, updated_at timestamptz, representative text, preview text, unread boolean)
language sql stable security invoker set search_path = '' as $$
  select c.id,c.subject,c.status,c.updated_at,c.representative,
    (select left(m.body,120) from public.messages m where m.conversation_id=c.id order by m.created_at desc,m.id desc limit 1),
    coalesce(c.last_employee_message_at > coalesce(r.last_read_at,'-infinity'::timestamptz),false)
  from public.conversations c left join public.conversation_reads r on r.conversation_id=c.id and r.user_id=auth.uid()
  where c.client_id=auth.uid() and (p_before_time is null or (c.updated_at,c.id)<(p_before_time,p_before_id))
  order by c.updated_at desc,c.id desc limit least(greatest(coalesce(p_limit,20),1),100)
$$;
create function public.message_page(p_conversation uuid,p_before_time timestamptz default null,p_before_id uuid default null)
returns setof public.messages language sql stable security invoker set search_path = '' as $$
  select m.* from public.messages m where m.conversation_id=p_conversation
    and (p_before_time is null or (m.created_at,m.id)<(p_before_time,p_before_id))
  order by m.created_at desc,m.id desc limit 40
$$;

create function public.create_appointment_request(p_id uuid,p_practice uuid,p_type text,p_date date,p_window text,
  p_notes text,p_conversation uuid default null)
returns public.appointment_requests language plpgsql security definer set search_path = '' as $$
declare u uuid := chambers_private.actor(); a public.appointment_requests; today date := (now() at time zone 'Europe/London')::date;
begin
  perform pg_advisory_xact_lock(hashtextextended(u::text,416));
  select * into a from public.appointment_requests where id=p_id and client_id=u;
  if found then return a; end if;
  if p_date is null or p_date<today or p_date>today+365 or not exists (
    select 1 from public.practice_areas where id=p_practice and enabled
  ) then raise exception 'Invalid consultation request' using errcode='22023'; end if;
  if p_conversation is not null and not exists(
    select 1 from public.conversations where id=p_conversation and client_id=u
  ) then raise exception 'Conversation unavailable' using errcode='42501'; end if;
  perform chambers_private.rate('appointment',5,60);
  insert into public.appointment_requests(id,client_id,practice_area_id,consultation_type,preferred_date,preferred_time_window,
      notes,conversation_id)
    values(p_id,u,p_practice,p_type,p_date,p_window,nullif(btrim(p_notes),''),p_conversation) returning * into a;
  perform chambers_private.audit('request','appointment',a.id);
  return a;
end $$;
create function public.update_appointment_status(p_id uuid,p_status text)
returns void language plpgsql security definer set search_path = '' as $$
declare a public.appointment_requests;
begin
  if chambers_private.staff(array['SUPERVISOR','ADMIN']) is null then
    raise exception 'Staff permission required' using errcode='42501';
  end if;
  select * into a from public.appointment_requests where id=p_id for update;
  if not found or not coalesce(
      (a.status='PENDING' and p_status in ('UNDER_REVIEW','DECLINED','CANCELLED')) or
      (a.status='UNDER_REVIEW' and p_status in ('CONFIRMED','DECLINED','CANCELLED')) or
      (a.status='CONFIRMED' and p_status='CANCELLED'),false
  ) then raise exception 'Invalid status change' using errcode='PT409'; end if;
  update public.appointment_requests set status=p_status,updated_at=clock_timestamp() where id=a.id;
  perform chambers_private.audit('status_change','appointment',a.id);
end $$;
create function public.update_profile(p_name text,p_phone text)
returns void language plpgsql security definer set search_path = '' as $$
begin
  perform chambers_private.rate('profile',20,10);
  update public.profiles set full_name=nullif(btrim(p_name),''),phone=nullif(btrim(p_phone),''),updated_at=now()
    where id=chambers_private.actor();
end $$;
create function public.set_employee_availability(p_available boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare e uuid := chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN']);
begin
  if e is null then raise exception 'Staff permission required' using errcode='42501'; end if;
  update public.employees set available=p_available, updated_at=now() where id=e;
end $$;

do $$
declare f regprocedure;
begin
  for f in select oid::regprocedure from pg_proc where pronamespace='public'::regnamespace and proname in
    ('create_conversation','submit_chatbot_answer','request_agent_handover','waiting_queue','accept_conversation',
     'transfer_conversation','close_conversation','send_client_message','send_employee_message',
     'mark_conversation_read','conversation_inbox','message_page','create_appointment_request','update_appointment_status',
     'update_profile','set_employee_availability')
  loop
    execute format('revoke all on function %s from public, anon, authenticated',f);
    execute format('grant execute on function %s to authenticated',f);
  end loop;
end $$;
commit;
