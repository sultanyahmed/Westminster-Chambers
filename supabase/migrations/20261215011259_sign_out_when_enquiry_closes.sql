begin;

create index conversations_client_closed on public.conversations(client_id,closed_at)
  where status='CLOSED';

create or replace function public.chat_session_info()
returns jsonb language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'available', chambers_private.current_chat_identity() is not null,
    'guest', u.is_anonymous,
    'expires_at', case when u.is_anonymous then u.created_at+interval '7 days' end,
    'sign_out_required', exists (
      select 1 from auth.sessions s
      join public.conversations c on c.client_id=s.user_id and c.status='CLOSED' and c.closed_at>=s.created_at
      where s.user_id=u.id and s.id::text=(select auth.jwt()->>'session_id')
    )
  )
  from auth.users u where u.id=(select auth.uid())
$$;

commit;
