begin;

create function chambers_private.current_chat_identity()
returns uuid language sql stable security definer set search_path = '' as $$
  select u.id from auth.users u where u.id=(select auth.uid()) and (
    not u.is_anonymous or (
      u.created_at > now()-interval '7 days'
      and exists(select 1 from auth.sessions s where s.user_id=u.id
        and s.id::text=(select auth.jwt()->>'session_id')
        and (s.not_after is null or s.not_after>now()))
    )
  )
$$;
revoke all on function chambers_private.current_chat_identity() from public, anon, authenticated;
grant execute on function chambers_private.current_chat_identity() to authenticated;

create or replace function chambers_private.actor()
returns uuid language plpgsql stable set search_path = '' as $$
declare u uuid := chambers_private.current_chat_identity();
begin
  if u is null then raise exception 'Chat session unavailable' using errcode='42501'; end if;
  return u;
end $$;

create or replace function chambers_private.can_read(p_conversation uuid)
returns boolean language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.conversations c where c.id=p_conversation and (
      c.client_id=(select chambers_private.current_chat_identity())
      or exists(
        select 1 from public.conversation_assignments a where a.conversation_id=c.id
          and a.unassigned_at is null and a.employee_id=chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN'])
      )
    )
  )
$$;
alter policy chambers_private_hints on realtime.messages using (
  extension='broadcast' and private and topic=(select realtime.topic()) and (
    topic='client:' || (select chambers_private.current_chat_identity())::text
    or (topic='staff:changes' and (select chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN'])) is not null)
  )
);

create function public.chat_session_info()
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'available', chambers_private.current_chat_identity() is not null,
    'guest', u.is_anonymous,
    'expires_at', case when u.is_anonymous then u.created_at+interval '7 days' end
  )
  from auth.users u where u.id=(select auth.uid())
$$;

create function public.staff_account()
returns table(id uuid, display_name text, roles text[])
language sql stable security definer set search_path = '' as $$
  select e.id,e.display_name,array_agg(r.role order by r.role)
  from public.employees e join public.employee_roles r on r.employee_id=e.id
  where e.user_id=(select auth.uid()) and e.active and not coalesce((select auth.jwt()->>'is_anonymous')::boolean,false)
  group by e.id,e.display_name
$$;

create table chambers_private.consultation_email_attempts (
  id uuid primary key,
  requester uuid not null references auth.users on delete cascade,
  fingerprint text not null check (fingerprint ~ '^[a-f0-9]{64}$'),
  created_at timestamptz not null default now()
);
alter table chambers_private.consultation_email_attempts enable row level security;
create index consultation_email_attempts_created on chambers_private.consultation_email_attempts(created_at);
create index consultation_email_attempts_requester on chambers_private.consultation_email_attempts(requester,created_at);

create function public.reserve_consultation_email(p_id uuid,p_requester uuid,p_fingerprint text)
returns void language plpgsql security definer set search_path = '' as $$
declare prior chambers_private.consultation_email_attempts;
begin
  if not exists(select 1 from auth.users u where u.id=p_requester and
     (not u.is_anonymous or u.created_at>now()-interval '7 days')) then
    raise exception 'Session unavailable' using errcode='42501';
  end if;
  perform pg_advisory_xact_lock(541123407::bigint);
  select * into prior from chambers_private.consultation_email_attempts where id=p_id;
  if found then
    if prior.requester<>p_requester or prior.fingerprint<>p_fingerprint or prior.created_at<now()-interval '23 hours' then
      raise exception 'Request cannot be retried with these details' using errcode='PT409';
    end if;
    return;
  end if;
  if (select count(*) from chambers_private.consultation_email_attempts
      where requester=p_requester and created_at>now()-interval '1 hour')>=4 then
    raise exception 'Please wait before trying again' using errcode='PT429';
  end if;
  if (select count(*) from chambers_private.consultation_email_attempts where created_at>now()-interval '1 hour')>=30 then
    raise exception 'Please wait before trying again' using errcode='PT429';
  end if;
  insert into chambers_private.consultation_email_attempts(id,requester,fingerprint) values(p_id,p_requester,p_fingerprint);
end $$;

revoke all on function public.chat_session_info(), public.staff_account(), public.reserve_consultation_email(uuid,uuid,text)
  from public, anon, authenticated;
grant execute on function public.chat_session_info(), public.staff_account() to authenticated;
grant execute on function public.reserve_consultation_email(uuid,uuid,text) to service_role;
commit;
