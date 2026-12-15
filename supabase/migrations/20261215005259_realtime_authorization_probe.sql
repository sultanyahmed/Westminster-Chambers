begin;
-- Realtime inserts an authorisation probe without the private delivery flag.
-- The broadcast trigger still publishes only to private channels.
alter policy chambers_private_hints on realtime.messages using (
  extension='broadcast' and topic=(select realtime.topic()) and (
    topic='client:' || (select chambers_private.current_chat_identity())::text
    or (topic='staff:changes' and (select chambers_private.staff(array['AGENT','SUPERVISOR','ADMIN'])) is not null)
  )
);
commit;
