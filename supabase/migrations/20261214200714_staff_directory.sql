begin;
alter policy chambers_private_hints on realtime.messages
using (
  extension='broadcast' and private and topic=(select realtime.topic()) and (
    topic = 'client:' || (select auth.uid())::text
    or (topic='staff:changes'
      and (select chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN'])) is not null)
  )
);
create function public.staff_directory()
returns table(id uuid,display_name text,available boolean)
language sql stable security definer set search_path = '' as $$
  select e.id,e.display_name,e.available
  from public.employees e
  where e.active and (select chambers_private.staff(array['SUPERVISOR','ADMIN'])) is not null
    and exists (select 1 from public.employee_roles r where r.employee_id=e.id)
  order by e.display_name,e.id
$$;
revoke all on function public.staff_directory() from public, anon, authenticated;
grant execute on function public.staff_directory() to authenticated;
commit;
