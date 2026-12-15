begin;

alter table public.conversations add column enquirer_name text
  check (enquirer_name is null or (
    char_length(enquirer_name) between 1 and 100
    and enquirer_name = btrim(enquirer_name)
    and enquirer_name !~ '[[:cntrl:]]'
  ));

create or replace function chambers_private.can_read(p_conversation uuid)
returns boolean language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.conversations c where c.id=p_conversation and (
      (c.status <> 'CLOSED' and c.client_id=(select chambers_private.current_chat_identity()))
      or exists(
        select 1 from public.conversation_assignments a where a.conversation_id=c.id
          and a.unassigned_at is null and a.employee_id=chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN'])
      )
    )
  )
$$;

create or replace function public.create_conversation(p_id uuid)
returns public.conversations language plpgsql security definer set search_path = '' as $$
declare u uuid := chambers_private.actor(); c public.conversations;
begin
  perform pg_advisory_xact_lock(hashtextextended(u::text,415));
  select * into c from public.conversations where client_id=u and (id=p_id or status='BOT_ACTIVE')
    order by (id=p_id) desc limit 1;
  if found then
    if c.status='CLOSED' then raise exception 'Enquiry unavailable' using errcode='PT409'; end if;
    return c;
  end if;
  perform chambers_private.rate('conversation',5,60);
  insert into public.conversations(id,client_id) values(p_id,u) returning * into c;
  return c;
end $$;

create function public.start_named_enquiry(p_id uuid,p_name text,p_practice text)
returns public.conversations language plpgsql security definer set search_path = '' as $$
declare c public.conversations; category uuid;
begin
  p_name := btrim(p_name);
  if p_name is null or char_length(p_name) not between 1 and 100 or p_name ~ '[[:cntrl:]]' then
    raise exception 'Enter a name between 1 and 100 characters' using errcode='22023';
  end if;
  if p_practice is null or (p_practice <> 'other' and not exists (
    select 1 from public.practice_areas where slug=p_practice and enabled
  )) then raise exception 'Choose an available practice area' using errcode='22023'; end if;

  select id into strict category from public.chatbot_questions where question_key='category' and enabled;
  c := public.create_conversation(p_id);
  select * into strict c from public.conversations where id=c.id for update;
  if c.status='CLOSED' then raise exception 'Enquiry unavailable' using errcode='PT409'; end if;
  if c.status<>'BOT_ACTIVE' then return c; end if;

  perform public.submit_chatbot_answer(c.id,category,p_practice);
  update public.conversations set enquirer_name=p_name where id=c.id returning * into c;
  return c;
end $$;
revoke all on function public.start_named_enquiry(uuid,text,text) from public, anon, authenticated;
grant execute on function public.start_named_enquiry(uuid,text,text) to authenticated;

commit;
