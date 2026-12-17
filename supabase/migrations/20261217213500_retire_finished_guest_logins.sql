begin;

-- A record owner is only an identifier. Staff can retain a closed enquiry
-- after the guest's Auth login, sessions and profile have gone.
create table chambers_private.chat_record_owners (
  id uuid primary key,
  guest_created_at timestamptz,
  retired_at timestamptz,
  check (retired_at is null or guest_created_at is not null)
);
alter table chambers_private.chat_record_owners enable row level security;
revoke all on chambers_private.chat_record_owners from public, anon, authenticated, service_role;
create index chat_record_owners_guest_age on chambers_private.chat_record_owners(guest_created_at,id)
  where guest_created_at is not null;

create function chambers_private.sync_chat_record_owner()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
  insert into chambers_private.chat_record_owners(id,guest_created_at)
    values(new.id,case when new.is_anonymous then new.created_at end)
  on conflict(id) do update set guest_created_at=excluded.guest_created_at,retired_at=null;
  return new;
end $$;
create trigger chambers_chat_record_owner after insert or update of is_anonymous,created_at on auth.users
  for each row execute function chambers_private.sync_chat_record_owner();

insert into chambers_private.chat_record_owners(id,guest_created_at)
select id,case when is_anonymous then created_at end from auth.users;

alter table public.conversations drop constraint conversations_client_id_fkey,
  add constraint conversations_client_id_fkey foreign key (client_id) references chambers_private.chat_record_owners(id);
alter table public.messages drop constraint messages_sender_id_fkey,
  add constraint messages_sender_id_fkey foreign key (sender_id) references chambers_private.chat_record_owners(id);
alter table public.appointment_requests drop constraint appointment_requests_client_id_fkey,
  add constraint appointment_requests_client_id_fkey foreign key (client_id) references chambers_private.chat_record_owners(id);
alter table chambers_private.guest_retention_holds drop constraint guest_retention_holds_guest_id_fkey,
  add constraint guest_retention_holds_guest_id_fkey foreign key (guest_id)
    references chambers_private.chat_record_owners(id) on delete cascade;
alter policy appointment_scope on public.appointment_requests using (
  client_id=(select chambers_private.current_chat_identity())
  or (select chambers_private.staff(array['SUPERVISOR','ADMIN'])) is not null
);

-- The cleanup worker and chat creation share this lock. A request that waited
-- behind retirement must validate its identity again before inserting a draft.
create or replace function public.create_conversation(p_id uuid)
returns public.conversations language plpgsql security definer set search_path = '' as $$
declare u uuid := chambers_private.actor(); c public.conversations;
begin
  perform pg_advisory_xact_lock(hashtextextended(u::text,415));
  perform chambers_private.actor();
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

create function chambers_private.finished_guest_chat(p_guest uuid,p_before timestamptz)
returns boolean language sql stable set search_path = '' as $$
  select g.last_closed_at <= p_before
    and not exists (select 1 from public.conversations c where c.client_id=p_guest and c.status<>'CLOSED')
    and not exists (select 1 from auth.sessions s where s.user_id=p_guest and s.created_at>g.last_closed_at)
    and not exists (select 1 from public.employees e where e.user_id=p_guest)
    and not exists (select 1 from chambers_private.guest_retention_holds h where h.guest_id=p_guest)
    and not exists (select 1 from chambers_private.guest_deletion_requests r where r.requester=p_guest and r.completed_at is null)
  from (select max(closed_at) as last_closed_at from public.conversations where client_id=p_guest) g
$$;

create function chambers_private.retire_finished_guest_logins()
returns integer language plpgsql set search_path = '' as $$
declare
  guest uuid;
  cutoff timestamptz := now()-interval '2 minutes';
  removed integer := 0;
begin
  for guest in
    select id from auth.users where is_anonymous and chambers_private.finished_guest_chat(id,cutoff)
    order by created_at,id limit 100
  loop
    begin
      perform pg_advisory_xact_lock(hashtextextended('guest-deletion:' || guest::text,0));
      perform pg_advisory_xact_lock(hashtextextended(guest::text,415));
      perform 1 from auth.users where id=guest and is_anonymous for update;
      if not found then continue; end if;
      perform 1 from chambers_private.chat_record_owners where id=guest for update;
      if not found or chambers_private.finished_guest_chat(guest,cutoff) is distinct from true then continue; end if;
      delete from public.conversation_reads where user_id=guest;
      delete from auth.users where id=guest and is_anonymous;
      update chambers_private.chat_record_owners set retired_at=clock_timestamp() where id=guest;
      removed := removed+1;
    exception when foreign_key_violation then
      raise warning 'A finished guest login could not be removed because it still has a protected reference';
    end;
  end loop;
  return removed;
end $$;

create or replace function chambers_private.purge_guest(p_guest uuid)
returns boolean language plpgsql set search_path = '' as $$
declare live_guest boolean;
begin
  perform pg_advisory_xact_lock(hashtextextended('guest-deletion:' || p_guest::text,0));
  perform pg_advisory_xact_lock(hashtextextended(p_guest::text,415));
  perform 1 from auth.users u where u.id=p_guest and u.is_anonymous for update;
  live_guest := found;
  perform 1 from chambers_private.chat_record_owners where id=p_guest for update;
  if (not live_guest and not exists (
        select 1 from chambers_private.chat_record_owners o where o.id=p_guest and o.retired_at is not null
      )) or exists (select 1 from public.employees e where e.user_id=p_guest)
     or exists (select 1 from chambers_private.guest_retention_holds h where h.guest_id=p_guest) then
    return false;
  end if;

  perform 1 from public.conversations where client_id=p_guest order by id for update;
  delete from public.appointment_requests where client_id=p_guest;
  delete from public.conversation_reads r where r.user_id=p_guest or r.conversation_id in
    (select id from public.conversations where client_id=p_guest);
  delete from public.chatbot_answers a where a.conversation_id in
    (select id from public.conversations where client_id=p_guest);
  delete from public.conversation_assignments a where a.conversation_id in
    (select id from public.conversations where client_id=p_guest);
  delete from public.messages m where m.conversation_id in
    (select id from public.conversations where client_id=p_guest);
  delete from public.conversations where client_id=p_guest;
  delete from auth.users where id=p_guest and is_anonymous;
  delete from chambers_private.chat_record_owners where id=p_guest;
  return found;
end $$;

create or replace function chambers_private.purge_expired_guests()
returns integer language plpgsql set search_path = '' as $$
declare
  guest uuid;
  removed integer := 0;
  failed integer := 0;
begin
  for guest in
    select o.id from chambers_private.chat_record_owners o
    where o.guest_created_at <= now()-interval '90 days'
      and (o.retired_at is not null or exists (select 1 from auth.users u where u.id=o.id and u.is_anonymous))
      and not exists (select 1 from public.employees e where e.user_id=o.id)
      and not exists (select 1 from chambers_private.guest_retention_holds h where h.guest_id=o.id)
    order by o.guest_created_at,o.id limit 500
  loop
    begin
      if chambers_private.purge_guest(guest) then removed := removed+1; end if;
    exception when foreign_key_violation then
      failed := failed+1;
    end;
  end loop;
  if failed > 0 then raise warning '% expired guest record(s) could not be purged',failed; end if;
  delete from chambers_private.guest_deletion_requests where completed_at <= now()-interval '90 days';
  return removed;
end $$;

revoke all on function chambers_private.sync_chat_record_owner(),
  chambers_private.finished_guest_chat(uuid,timestamptz), chambers_private.retire_finished_guest_logins()
  from public, anon, authenticated, service_role;

commit;
