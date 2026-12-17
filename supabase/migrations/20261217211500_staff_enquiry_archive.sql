begin;

-- Each trigger invocation has a different NEW row type. Resolve the
-- conversation ID in that table's branch before building the outbox row.
create or replace function chambers_private.notify_change()
returns trigger language plpgsql security definer set search_path = '' as $$
declare
  recipient uuid;
  kind text;
  conversation uuid;
begin
  if tg_table_name='messages' then
    if new.sender_type <> 'EMPLOYEE' then return new; end if;
    conversation := new.conversation_id;
    select client_id into recipient from public.conversations where id=conversation;
    kind := 'MESSAGE';
  elsif tg_table_name='conversations' then
    recipient := new.client_id;
    conversation := new.id;
    if new.status='AGENT_ASSIGNED' and old.status='WAITING_FOR_AGENT' then kind := 'ASSIGNED'; end if;
  else
    recipient := new.client_id;
    if tg_op='UPDATE' and old.status is distinct from new.status then kind := 'APPOINTMENT'; end if;
  end if;
  if kind is not null and exists (
    select 1 from public.notification_preferences p where p.user_id=recipient and p.push_enabled
  ) then
    insert into chambers_private.push_outbox(user_id,kind,conversation_id)
      values(recipient,kind,conversation);
  end if;
  perform realtime.send('{}'::jsonb,'changed','client:'||recipient::text,true);
  if tg_table_name='conversations' or tg_table_name='appointment_requests' then
    perform realtime.send('{}'::jsonb,'changed','staff:changes',true);
  end if;
  return new;
end $$;

alter table public.conversation_assignments add column archived_at timestamptz;

create function public.set_assigned_enquiry_archived(p_conversation uuid,p_archived boolean)
returns void language plpgsql security definer set search_path = '' as $$
declare
  employee uuid := chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN']);
  current_status text;
  assignment public.conversation_assignments;
begin
  if employee is null then
    raise exception 'Staff permission required' using errcode='42501';
  end if;
  if p_archived is null then
    raise exception 'Choose whether to archive the enquiry' using errcode='22023';
  end if;
  select status into current_status from public.conversations where id=p_conversation for update;
  select * into assignment from public.conversation_assignments
    where conversation_id=p_conversation and employee_id=employee and unassigned_at is null;
  if not found then
    raise exception 'Assigned enquiry unavailable' using errcode='42501';
  end if;
  if current_status <> 'CLOSED' then
    raise exception 'Only closed enquiries can be archived' using errcode='PT409';
  end if;
  if p_archived = (assignment.archived_at is not null) then return; end if;
  update public.conversation_assignments
    set archived_at=case when p_archived then clock_timestamp() else null end
    where id=assignment.id;
  perform chambers_private.audit(
    case when p_archived then 'archive_assigned_enquiry' else 'restore_assigned_enquiry' end,
    'conversation',p_conversation
  );
end $$;

revoke all on function public.set_assigned_enquiry_archived(uuid,boolean) from public, anon, authenticated;
grant execute on function public.set_assigned_enquiry_archived(uuid,boolean) to authenticated;

commit;
