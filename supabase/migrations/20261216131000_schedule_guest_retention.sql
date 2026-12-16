begin;

create extension if not exists pg_cron;
select cron.schedule(
  'westminster-guest-account-retention',
  '15 3 * * *',
  'select chambers_private.purge_expired_guests();'
);

commit;
