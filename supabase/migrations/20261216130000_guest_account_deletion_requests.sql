begin;

create table chambers_private.guest_deletion_requests (
  id uuid primary key default gen_random_uuid(),
  requester uuid unique references auth.users(id) on delete set null,
  created_at timestamptz not null default now(),
  completed_at timestamptz,
  outcome text check (outcome in ('DELETED','LEGAL_RECORDS_RETAINED')),
  check ((completed_at is null) = (outcome is null)),
  check (completed_at is null or requester is null)
);
alter table chambers_private.guest_deletion_requests enable row level security;
revoke all on chambers_private.guest_deletion_requests from public, anon, authenticated;
create index guest_deletion_pending on chambers_private.guest_deletion_requests(created_at, id)
  where completed_at is null;

create function public.request_guest_deletion()
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
  guest uuid := chambers_private.actor();
  receipt uuid;
begin
  if not exists (select 1 from auth.users u where u.id=guest and u.is_anonymous) then
    raise exception 'A current guest session is required' using errcode='42501';
  end if;

  -- Serialise retries and return the original receipt without creating another audit entry.
  perform pg_advisory_xact_lock(hashtextextended('guest-deletion:' || guest::text, 0));
  select r.id into receipt from chambers_private.guest_deletion_requests r where r.requester=guest;
  if receipt is null then
    insert into chambers_private.guest_deletion_requests(requester) values(guest) returning id into receipt;
    perform chambers_private.audit('guest_deletion_requested','guest_deletion_request',receipt);
  end if;
  return jsonb_build_object('receipt', receipt, 'status', 'PENDING');
end $$;

-- The random receipt is the only credential needed to check the outcome after the guest
-- signs out. This response intentionally contains no identity, record details or dates.
create function public.guest_deletion_status(p_receipt uuid)
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('receipt', r.id, 'status', coalesce(r.outcome, 'PENDING'))
  from chambers_private.guest_deletion_requests r
  where r.id=p_receipt
$$;

create function public.staff_guest_deletion_queue()
returns table(receipt uuid, requester uuid, created_at timestamptz)
language plpgsql stable security definer set search_path = '' as $$
begin
  if chambers_private.staff(array['SUPERVISOR','ADMIN']) is null then
    raise exception 'Supervisor access required' using errcode='42501';
  end if;
  return query select r.id,r.requester,r.created_at from chambers_private.guest_deletion_requests r
    where r.completed_at is null order by r.created_at,r.id limit 100;
end $$;

create function public.complete_guest_deletion(p_receipt uuid, p_outcome text)
returns void language plpgsql security definer set search_path = '' as $$
declare
  request chambers_private.guest_deletion_requests;
begin
  if chambers_private.staff(array['SUPERVISOR','ADMIN']) is null then
    raise exception 'Supervisor access required' using errcode='42501';
  end if;
  if p_outcome is null or p_outcome not in ('DELETED','LEGAL_RECORDS_RETAINED') then
    raise exception 'Invalid deletion outcome' using errcode='22023';
  end if;
  select * into request from chambers_private.guest_deletion_requests r where r.id=p_receipt for update;
  if not found or request.requester is not null then
    raise exception 'Confirm completion only after the guest account is removed' using errcode='PT409';
  end if;
  if request.outcome=p_outcome then return; end if;
  if request.completed_at is not null then
    raise exception 'The outcome has already been recorded' using errcode='PT409';
  end if;
  update chambers_private.guest_deletion_requests set completed_at=now(),outcome=p_outcome where id=p_receipt;
  perform chambers_private.audit('guest_deletion_completed','guest_deletion_request',p_receipt);
end $$;

revoke all on function public.request_guest_deletion(), public.guest_deletion_status(uuid),
  public.staff_guest_deletion_queue(), public.complete_guest_deletion(uuid,text) from public, anon, authenticated;
grant execute on function public.request_guest_deletion(), public.staff_guest_deletion_queue(),
  public.complete_guest_deletion(uuid,text) to authenticated;
grant execute on function public.guest_deletion_status(uuid) to anon, authenticated;

commit;
