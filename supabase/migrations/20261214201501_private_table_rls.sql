begin;
alter table chambers_private.rate_limits enable row level security;
alter table chambers_private.push_outbox enable row level security;
commit;
