begin;
alter default privileges in schema chambers_private revoke execute on functions from public, anon, authenticated;
create function chambers_private.staff(p_roles text[])
returns uuid language sql stable security definer set search_path = ''
as $$
  select e.id from public.employees e
  where e.user_id=(select auth.uid()) and e.active
    and (select auth.jwt()->>'aal')='aal2'
    and exists (select 1 from public.employee_roles r where r.employee_id=e.id and r.role=any(p_roles))
$$;
create function chambers_private.can_read(p_conversation uuid)
returns boolean language sql stable security definer set search_path = ''
as $$
  select exists (
    select 1 from public.conversations c where c.id=p_conversation
    and (c.client_id=(select auth.uid()) or exists (
      select 1 from public.conversation_assignments a where a.conversation_id=c.id
      and a.unassigned_at is null and a.employee_id=chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN'])
    ))
  )
$$;
create function chambers_private.sync_profile()
returns trigger language plpgsql security definer set search_path = ''
as $$
begin
  insert into public.profiles(id,email) values(new.id,new.email)
  on conflict(id) do update set email=excluded.email, updated_at=now();
  return new;
end $$;
create trigger chambers_profile after insert or update of email on auth.users
  for each row execute function chambers_private.sync_profile();
insert into public.profiles(id,email) select id,email from auth.users on conflict(id) do nothing;

revoke all on all functions in schema chambers_private from public, anon, authenticated;
grant execute on function chambers_private.staff(text[]), chambers_private.can_read(uuid) to authenticated;
grant select on public.practice_areas to anon, authenticated;
grant select on public.chatbot_questions, public.profiles, public.conversations, public.chatbot_answers,
  public.conversation_assignments, public.messages, public.conversation_reads, public.appointment_requests,
  public.notification_preferences, public.employees, public.employee_roles, public.audit_events to authenticated;

create policy profile_self on public.profiles for select to authenticated using (id=(select auth.uid()));
create policy area_enabled on public.practice_areas for select to anon, authenticated using (enabled);
-- Retain question labels for authorised historical summaries.
create policy question_authenticated on public.chatbot_questions for select to authenticated using (true);
create policy conversation_participant on public.conversations for select to authenticated
  using (chambers_private.can_read(id));
create policy answer_participant on public.chatbot_answers for select to authenticated
  using (chambers_private.can_read(conversation_id));
create policy assignment_participant on public.conversation_assignments for select to authenticated
  using (chambers_private.can_read(conversation_id));
create policy message_participant on public.messages for select to authenticated
  using (chambers_private.can_read(conversation_id));
create policy reads_self on public.conversation_reads for select to authenticated
  using (user_id=(select auth.uid()) and chambers_private.can_read(conversation_id));
create policy appointment_scope on public.appointment_requests for select to authenticated
  using (client_id=(select auth.uid()) or (select chambers_private.staff(array['SUPERVISOR','ADMIN'])) is not null);
create policy preferences_self on public.notification_preferences for select to authenticated using (user_id=(select auth.uid()));
create policy staff_self_admin on public.employees for select to authenticated
  using (id=(select chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN']))
      or (select chambers_private.staff(array['ADMIN'])) is not null);
create policy staff_role_scope on public.employee_roles for select to authenticated
  using (employee_id=(select chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN']))
      or (select chambers_private.staff(array['ADMIN'])) is not null);
create policy audit_admin on public.audit_events for select to authenticated
  using ((select chambers_private.staff(array['ADMIN'])) is not null);

create function chambers_private.actor()
returns uuid language plpgsql stable set search_path = ''
as $$
begin
  if auth.uid() is null or coalesce((auth.jwt()->>'is_anonymous')::boolean,false) then
    raise exception 'Sign in required' using errcode='42501';
  end if;
  return auth.uid();
end $$;
create function chambers_private.rate(p_action text,p_limit integer,p_minutes integer)
returns void language plpgsql set search_path = ''
as $$
declare v_count integer; v_now timestamptz := clock_timestamp();
begin
  insert into chambers_private.rate_limits as r(user_id,action,bucket,count)
  values(chambers_private.actor(),p_action,v_now,1)
  on conflict (user_id,action) do update
  set bucket=case when r.bucket <= v_now-make_interval(mins=>p_minutes) then v_now else r.bucket end,
      count=case when r.bucket <= v_now-make_interval(mins=>p_minutes) then 1 else r.count+1 end
  returning count into v_count;
  if v_count > p_limit then raise sqlstate 'PT429' using message='Please wait before trying again'; end if;
end $$;
create function chambers_private.audit(p_action text,p_type text,p_id uuid)
returns void language sql set search_path = '' as $$
  insert into public.audit_events(actor_id,action,resource_type,resource_id)
  values(auth.uid(),p_action,p_type,p_id)
$$;
commit;
