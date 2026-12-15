begin;
create schema chambers_private;
revoke all on schema chambers_private from public, anon, authenticated;

create table public.profiles (
  id uuid primary key references auth.users on delete cascade,
  full_name text check (char_length(full_name) <= 120),
  email text, phone text check (char_length(phone) <= 40),
  created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table public.employees (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null unique references auth.users,
  display_name text not null check (char_length(btrim(display_name)) between 1 and 120),
  active boolean not null default true, available boolean not null default false,
  created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table public.employee_roles (
  employee_id uuid not null references public.employees,
  role text not null check (role in ('AGENT','SUPERVISOR','ADMIN')),
  granted_by uuid references auth.users,
  created_at timestamptz not null default now(), primary key (employee_id,role)
);
create table public.practice_areas (
  id uuid primary key default gen_random_uuid(), slug text not null unique,
  title text not null, description text not null,
  display_order integer not null default 0, enabled boolean not null default true,
  created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table public.chatbot_questions (
  id uuid primary key default gen_random_uuid(), question_key text not null unique,
  question_text text not null, input_type text not null check (input_type in ('CATEGORY','TEXT','CHOICE')),
  options jsonb not null default '[]' check (jsonb_typeof(options) = 'array'),
  display_order integer not null, enabled boolean not null default true,
  created_at timestamptz not null default now()
);
create table public.conversations (
  id uuid primary key default gen_random_uuid(), client_id uuid not null references auth.users,
  practice_area_id uuid references public.practice_areas, subject text not null default 'General enquiry',
  status text not null default 'BOT_ACTIVE' check (status in ('BOT_ACTIVE','WAITING_FOR_AGENT','AGENT_ASSIGNED','ACTIVE','CLOSED')),
  representative text, last_message_at timestamptz, last_employee_message_at timestamptz,
  created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
  closed_at timestamptz, check ((status = 'CLOSED') = (closed_at is not null)),
  unique (id,client_id)
);
create unique index conversations_one_draft on public.conversations(client_id) where status='BOT_ACTIVE';
create index conversations_client_recent on public.conversations(client_id,updated_at desc,id desc);
create index conversations_waiting on public.conversations(updated_at,id) where status='WAITING_FOR_AGENT';
create table public.chatbot_answers (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations,
  question_id uuid not null references public.chatbot_questions,
  answer jsonb not null, created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
  unique (conversation_id,question_id)
);
create table public.conversation_assignments (
  id uuid primary key default gen_random_uuid(), conversation_id uuid not null references public.conversations,
  employee_id uuid not null references public.employees, assigned_at timestamptz not null default now(),
  unassigned_at timestamptz, assigned_by uuid not null references auth.users,
  check (unassigned_at is null or unassigned_at >= assigned_at)
);
create unique index assignments_one_active on public.conversation_assignments(conversation_id) where unassigned_at is null;
create index assignments_employee on public.conversation_assignments(employee_id,conversation_id) where unassigned_at is null;
create table public.messages (
  id uuid primary key default gen_random_uuid(), conversation_id uuid not null references public.conversations,
  sender_id uuid references auth.users,
  sender_type text not null check (sender_type in ('CLIENT','BOT','EMPLOYEE','SYSTEM')),
  body text not null check (char_length(btrim(body)) between 1 and 4000),
  client_message_id uuid, created_at timestamptz not null default clock_timestamp(),
  check ((sender_type in ('CLIENT','EMPLOYEE')) = (sender_id is not null and client_message_id is not null)),
  unique (conversation_id,sender_id,client_message_id)
);
create index messages_history on public.messages(conversation_id,created_at desc,id desc);
create table public.conversation_reads (
  conversation_id uuid not null references public.conversations, user_id uuid not null references auth.users,
  last_read_at timestamptz not null, primary key (conversation_id,user_id)
);
create table public.appointment_requests (
  id uuid primary key default gen_random_uuid(), client_id uuid not null references auth.users,
  conversation_id uuid, practice_area_id uuid not null references public.practice_areas,
  consultation_type text not null check (consultation_type in ('TELEPHONE','VIDEO','IN_PERSON')),
  preferred_date date not null, preferred_time_window text not null check (preferred_time_window in ('MORNING','AFTERNOON')),
  notes text check (char_length(notes) <= 1000), status text not null default 'PENDING'
    check (status in ('PENDING','UNDER_REVIEW','CONFIRMED','DECLINED','CANCELLED')),
  created_at timestamptz not null default now(), updated_at timestamptz not null default now(),
  foreign key (conversation_id,client_id) references public.conversations(id,client_id)
);
create index appointments_client on public.appointment_requests(client_id,created_at desc);
create index appointments_work on public.appointment_requests(status,created_at);
create table public.push_devices (
  id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users on delete cascade,
  platform text not null check (platform in ('ANDROID','IOS')),
  device_token text not null check (char_length(device_token) between 20 and 4096),
  session_id uuid not null, created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(), revoked_at timestamptz, unique (platform,device_token)
);
create index devices_owner on public.push_devices(user_id) where revoked_at is null;
create table public.notification_preferences (
  user_id uuid primary key references auth.users on delete cascade,
  push_enabled boolean not null default false, updated_at timestamptz not null default now()
);
create table public.audit_events (
  id uuid primary key default gen_random_uuid(), actor_id uuid references auth.users on delete set null,
  action text not null, resource_type text not null, resource_id uuid not null,
  metadata jsonb not null default '{}', created_at timestamptz not null default now()
);
create index audit_resource on public.audit_events(resource_type,resource_id,created_at desc);

create table chambers_private.rate_limits (
  user_id uuid not null references auth.users on delete cascade,
  action text not null, bucket timestamptz not null, count integer not null,
  primary key(user_id,action)
);
create table chambers_private.push_outbox (
  id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users on delete cascade,
  kind text not null check (kind in ('ASSIGNED','MESSAGE','APPOINTMENT')),
  conversation_id uuid, created_at timestamptz not null default now(),
  retry_at timestamptz not null default now(), attempts integer not null default 0,
  lease uuid, completed_at timestamptz
);
create index push_pending on chambers_private.push_outbox(retry_at) where completed_at is null;

do $$
declare t text;
begin
  foreach t in array array['profiles','employees','employee_roles','practice_areas','chatbot_questions','conversations',
      'chatbot_answers','conversation_assignments','messages','conversation_reads','appointment_requests',
      'push_devices','notification_preferences','audit_events'] loop
    execute format('alter table public.%I enable row level security',t);
    execute format('revoke all on table public.%I from public, anon, authenticated',t);
  end loop;
end $$;
commit;
