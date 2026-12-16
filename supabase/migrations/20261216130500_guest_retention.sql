begin;

create table chambers_private.guest_retention_holds (
  guest_id uuid primary key references auth.users(id) on delete cascade,
  review_at timestamptz not null,
  created_at timestamptz not null default now()
);
alter table chambers_private.guest_retention_holds enable row level security;
revoke all on chambers_private.guest_retention_holds from public, anon, authenticated;

-- Database operators can use this helper for an approved early deletion. The daily
-- sweep uses the same operation. Neither app nor normal staff credentials can run it.
create function chambers_private.purge_guest(p_guest uuid)
returns boolean language plpgsql set search_path = '' as $$
begin
  perform pg_advisory_xact_lock(hashtextextended('guest-deletion:' || p_guest::text, 0));
  perform 1 from auth.users u where u.id=p_guest and u.is_anonymous for update;
  if not found or exists (select 1 from public.employees e where e.user_id=p_guest)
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
  return found;
end $$;

create function chambers_private.purge_expired_guests()
returns integer language plpgsql set search_path = '' as $$
declare
  guest record;
  removed integer := 0;
  failed integer := 0;
begin
  for guest in
    select u.id from auth.users u
    where u.is_anonymous and u.created_at <= now()-interval '90 days'
      and not exists (select 1 from public.employees e where e.user_id=u.id)
      and not exists (select 1 from chambers_private.guest_retention_holds h where h.guest_id=u.id)
    order by u.created_at,u.id limit 500
  loop
    begin
      if chambers_private.purge_guest(guest.id) then removed := removed+1; end if;
    exception when foreign_key_violation then
      -- Roll back that guest's deletes and leave the record for an operator to investigate.
      failed := failed+1;
    end;
  end loop;
  if failed > 0 then raise warning '% expired guest account(s) could not be purged', failed; end if;

  -- The status remains available after account removal for a limited period.
  delete from chambers_private.guest_deletion_requests
    where completed_at <= now()-interval '90 days';
  return removed;
end $$;

revoke all on function chambers_private.purge_guest(uuid), chambers_private.purge_expired_guests()
  from public, anon, authenticated, service_role;

commit;
