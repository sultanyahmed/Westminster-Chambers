-- Run after a Realtime socket has connected and initialised today's broadcast partition.
\set ON_ERROR_STOP on
begin;
insert into auth.users(id, is_anonymous, email, email_confirmed_at)
values ('00000000-0000-4000-8000-000000000001',false,'wc-realtime-a@example.invalid',now()),
       ('00000000-0000-4000-8000-000000000002',false,'wc-realtime-b@example.invalid',now());
do $$
declare
  owner text := '00000000-0000-4000-8000-000000000001';
  other text := '00000000-0000-4000-8000-000000000002';
  claims text := json_build_object('sub',owner,'role','authenticated','aal','aal1')::text;
  can_read boolean[];
  can_write boolean[];
begin
  if to_regprocedure('realtime.authorize(text,text,text,text,text,text[],text[])') is not null then
    select read_allowed,write_allowed into can_read,can_write
      from realtime.authorize('authenticated','client:'||owner,claims,owner,'[]',array['broadcast'],array['broadcast']);
    if can_read is distinct from array[true] or can_write is distinct from array[false] then
      raise exception 'Realtime must allow owner reads and deny client writes';
    end if;
    select read_allowed into can_read
      from realtime.authorize('authenticated','client:'||other,claims,owner,'[]',array['broadcast'],array[]::text[]);
    if can_read is distinct from array[false] then
      raise exception 'Realtime allowed a foreign user to join';
    end if;
  end if;
end $$;
select realtime.send('{"synthetic":true}'::jsonb,'chambers_test','client:00000000-0000-4000-8000-000000000001',true);
select realtime.send('{"synthetic":true}'::jsonb,'chambers_test','client:00000000-0000-4000-8000-000000000002',true);
set local role authenticated;
select set_config('request.jwt.claims','{"sub":"00000000-0000-4000-8000-000000000001","role":"authenticated","aal":"aal1"}',true);
select set_config('realtime.topic','client:00000000-0000-4000-8000-000000000001',true);
do $$
begin
  if not exists(select 1 from realtime.messages where event='chambers_test'
      and topic='client:00000000-0000-4000-8000-000000000001') then
    raise exception 'Own topic probe not visible';
  end if;
  if exists(select 1 from realtime.messages where event='chambers_test'
      and topic='client:00000000-0000-4000-8000-000000000002') then
    raise exception 'Other account probe unexpectedly visible';
  end if;
end $$;
select set_config('realtime.topic','client:00000000-0000-4000-8000-000000000002',true);
do $$
begin
  if exists(select 1 from realtime.messages where event='chambers_test') then
    raise exception 'Foreign topic authorised';
  end if;
end $$;
reset role;
select 'Own topic allowed and foreign topics denied by database policy' as result;
rollback;
