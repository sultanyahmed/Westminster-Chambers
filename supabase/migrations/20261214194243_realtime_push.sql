begin;
create policy chambers_private_hints on realtime.messages for select to authenticated
using (
  extension='broadcast' and (
    (select realtime.topic()) = 'client:' || (select auth.uid())::text
    or ((select realtime.topic())='staff:changes'
      and (select chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN'])) is not null)
  )
);

create function chambers_private.notify_change()
returns trigger language plpgsql security definer set search_path = '' as $$
declare recipient uuid; kind text;
begin
  if tg_table_name='messages' then
    if new.sender_type <> 'EMPLOYEE' then return new; end if;
    select client_id into recipient from public.conversations where id=new.conversation_id;
    kind := 'MESSAGE';
  elsif tg_table_name='conversations' then
    recipient := new.client_id;
    if new.status='AGENT_ASSIGNED' and old.status='WAITING_FOR_AGENT' then kind := 'ASSIGNED'; end if;
  else
    recipient := new.client_id;
    if tg_op='UPDATE' and old.status is distinct from new.status then kind := 'APPOINTMENT'; end if;
  end if;
  if kind is not null and exists (
    select 1 from public.notification_preferences p where p.user_id=recipient and p.push_enabled
  ) then
    insert into chambers_private.push_outbox(user_id,kind,conversation_id)
      values(recipient,kind,case when tg_table_name='conversations' then new.id
        when tg_table_name='messages' then new.conversation_id else null end);
  end if;
  -- These are invalidation hints. Durable content is fetched under current RLS.
  perform realtime.send('{}'::jsonb,'changed','client:'||recipient::text,true);
  if tg_table_name='conversations' or tg_table_name='appointment_requests' then
    perform realtime.send('{}'::jsonb,'changed','staff:changes',true);
  end if;
  return new;
end $$;
create trigger chambers_conversation_hint after update on public.conversations for each row
  when (old.status is distinct from new.status or old.last_message_at is distinct from new.last_message_at
    or old.representative is distinct from new.representative)
  execute function chambers_private.notify_change();
create trigger chambers_message_hint after insert on public.messages for each row
  execute function chambers_private.notify_change();
create trigger chambers_appointment_hint after insert or update on public.appointment_requests for each row
  execute function chambers_private.notify_change();

create function public.set_notification_preference(p_enabled boolean)
returns void language plpgsql security definer set search_path = '' as $$
begin
  insert into public.notification_preferences(user_id,push_enabled) values(chambers_private.actor(),p_enabled)
  on conflict(user_id) do update set push_enabled=excluded.push_enabled,updated_at=now();
end $$;
create function public.register_push_device(p_platform text,p_token text)
returns void language plpgsql security definer set search_path = '' as $$
declare u uuid := chambers_private.actor(); s uuid := (auth.jwt()->>'session_id')::uuid;
begin
  perform chambers_private.rate('push_device',30,60);
  if s is null or not exists(select 1 from auth.sessions where id=s and user_id=u) then
    raise exception 'Sign in required' using errcode='42501';
  end if;
  update public.push_devices set revoked_at=now(),updated_at=now()
    where user_id=u and session_id=s and platform=p_platform and device_token<>p_token and revoked_at is null;
  insert into public.push_devices(user_id,session_id,platform,device_token) values(u,s,p_platform,p_token)
  on conflict(platform,device_token) do update set user_id=excluded.user_id,session_id=excluded.session_id,
    revoked_at=null,updated_at=now();
end $$;
create function public.revoke_push_session()
returns void language sql security definer set search_path = '' as $$
  update public.push_devices set revoked_at=now(), updated_at=now()
    where user_id=chambers_private.actor() and session_id=(auth.jwt()->>'session_id')::uuid and revoked_at is null
$$;

create function public.claim_chambers_push()
returns table(id uuid, lease uuid, kind text, conversation_id uuid, attempts integer, devices jsonb)
language sql security definer set search_path = '' as $$
  with candidates as (
    select o.id from chambers_private.push_outbox o where o.completed_at is null and o.retry_at<=now()
    order by o.retry_at limit 20 for update skip locked
  ), claimed as (
    update chambers_private.push_outbox o set lease=gen_random_uuid(), retry_at=now()+interval '5 minutes',
      attempts=o.attempts+1 from candidates c where c.id=o.id
    returning o.*
  )
  select c.id,c.lease,c.kind,c.conversation_id,c.attempts,coalesce((
    select jsonb_agg(jsonb_build_object('id',d.id,'platform',d.platform,'token',d.device_token,'updated_at',d.updated_at))
    from public.push_devices d
    join public.notification_preferences p on p.user_id=d.user_id and p.push_enabled
    join auth.sessions s on s.id=d.session_id and s.user_id=d.user_id
    where d.user_id=c.user_id and d.revoked_at is null and (s.not_after is null or s.not_after>now())
  ),'[]'::jsonb) from claimed c
$$;
create function public.finish_chambers_push(p_id uuid,p_lease uuid,p_retry boolean)
returns void language sql security definer set search_path = '' as $$
  update chambers_private.push_outbox set lease=null,
    completed_at=case when p_retry and attempts<5 then null else now() end,
    retry_at=now()+make_interval(mins=>least(30,attempts*3)) where id=p_id and lease=p_lease
$$;
create function public.expire_chambers_device(p_id uuid,p_version timestamptz)
returns void language sql security definer set search_path = '' as $$
  update public.push_devices set revoked_at=now(),updated_at=now()
    where id=p_id and updated_at=p_version and revoked_at is null
$$;
revoke all on function public.set_notification_preference(boolean),public.register_push_device(text,text),
  public.revoke_push_session(),public.claim_chambers_push(),public.finish_chambers_push(uuid,uuid,boolean),
  public.expire_chambers_device(uuid,timestamptz) from public, anon, authenticated;
grant execute on function public.set_notification_preference(boolean),public.register_push_device(text,text),
  public.revoke_push_session() to authenticated;
grant execute on function public.claim_chambers_push(),public.finish_chambers_push(uuid,uuid,boolean),
  public.expire_chambers_device(uuid,timestamptz) to service_role;
commit;
