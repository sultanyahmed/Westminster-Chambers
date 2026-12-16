-- Exercises the request and completion paths with synthetic users only.
\set ON_ERROR_STOP on
begin;
insert into auth.users(id,is_anonymous,email,email_confirmed_at)
values ('00000000-0000-4000-8000-000000000121',true,null,null),
       ('00000000-0000-4000-8000-000000000122',true,null,null),
       ('00000000-0000-4000-8000-000000000123',false,'wc-deletion-supervisor@example.invalid',now());
insert into auth.sessions(id,user_id,created_at,updated_at)
values ('00000000-0000-4000-8000-000000000131','00000000-0000-4000-8000-000000000121',now(),now()),
       ('00000000-0000-4000-8000-000000000132','00000000-0000-4000-8000-000000000122',now(),now());
insert into public.employees(id,user_id,display_name)
values ('00000000-0000-4000-8000-000000000133','00000000-0000-4000-8000-000000000123','Test Supervisor');
insert into public.employee_roles(employee_id,role) values ('00000000-0000-4000-8000-000000000133','SUPERVISOR');

set local role anon;
do $$
begin
  if public.guest_deletion_status(gen_random_uuid()) is not null then
    raise exception 'Unknown receipt has a status';
  end if;
  begin
    perform public.request_guest_deletion();
    raise exception 'Unauthenticated request was written';
  exception when insufficient_privilege then null; end;
end $$;

set local role authenticated;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000121","session_id":"00000000-0000-4000-8000-000000000131","aal":"aal1"}',true);
do $$
declare first_result jsonb := public.request_guest_deletion();
begin
  if first_result->>'status' is distinct from 'PENDING' or first_result->>'receipt' is null
     or public.request_guest_deletion() is distinct from first_result then
    raise exception 'Request or idempotent receipt failed';
  end if;
  perform set_config('test.guest_deletion_receipt',first_result->>'receipt',true);
  begin
    perform public.staff_guest_deletion_queue();
    raise exception 'Guest read the staff queue';
  exception when insufficient_privilege then null; end;
  begin
    perform public.complete_guest_deletion((first_result->>'receipt')::uuid,'DELETED');
    raise exception 'Guest changed the completion outcome';
  exception when insufficient_privilege then null; end;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000122","session_id":"00000000-0000-4000-8000-000000000132","aal":"aal1"}',true);
do $$
begin
  if public.request_guest_deletion()->>'receipt' = current_setting('test.guest_deletion_receipt') then
    raise exception 'Separate guests received the same request';
  end if;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000123","aal":"aal1"}',true);
do $$
begin
  begin
    perform public.staff_guest_deletion_queue();
    raise exception 'Staff queue accessible before MFA';
  exception when insufficient_privilege then null; end;
end $$;

select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000123","aal":"aal2"}',true);
do $$
declare receipt_id uuid := current_setting('test.guest_deletion_receipt')::uuid;
begin
  if not exists (select 1 from public.staff_guest_deletion_queue() r
      where r.receipt=receipt_id and r.requester='00000000-0000-4000-8000-000000000121') then
    raise exception 'Supervisor cannot find the deletion request';
  end if;
  begin
    perform public.request_guest_deletion();
    raise exception 'Permanent user used guest deletion';
  exception when insufficient_privilege then null; end;
  begin
    perform public.complete_guest_deletion(receipt_id,'DELETED');
    raise exception 'Completion allowed while guest account exists';
  exception when sqlstate 'PT409' then null; end;
end $$;

reset role;
delete from auth.sessions where user_id='00000000-0000-4000-8000-000000000121';
delete from auth.users where id='00000000-0000-4000-8000-000000000121';

set local role authenticated;
do $$
declare receipt_id uuid := current_setting('test.guest_deletion_receipt')::uuid;
begin
  perform public.complete_guest_deletion(receipt_id,'LEGAL_RECORDS_RETAINED');
  perform public.complete_guest_deletion(receipt_id,'LEGAL_RECORDS_RETAINED');
  if exists(select 1 from public.staff_guest_deletion_queue() r where r.receipt=receipt_id) then
    raise exception 'Completed request remains pending';
  end if;
  begin
    perform public.complete_guest_deletion(receipt_id,'DELETED');
    raise exception 'Completed outcome was changed';
  exception when sqlstate 'PT409' then null; end;
end $$;

set local role anon;
do $$
declare receipt_id uuid := current_setting('test.guest_deletion_receipt')::uuid;
begin
  if public.guest_deletion_status(receipt_id) is distinct from
      jsonb_build_object('receipt',receipt_id,'status','LEGAL_RECORDS_RETAINED') then
    raise exception 'Closed session cannot read its minimal outcome';
  end if;
end $$;
rollback;
