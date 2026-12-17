begin;

select cron.schedule(
  'westminster-finished-guest-logins',
  '* * * * *',
  'select chambers_private.retire_finished_guest_logins();'
);

commit;
