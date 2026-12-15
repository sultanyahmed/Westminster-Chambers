# Realtime messaging

Subscribe with an authenticated access token and the private channel option. A client uses `client:<auth user UUID>`. An AAL2 staff session with an active database role uses `staff:changes`. The Realtime policy permits receiving Broadcast hints for the matching topic and grants no client broadcast write policy.

The `changed` event contains an empty JSON object. The app fetches current records under RLS. Staff should refresh their waiting queue, assigned conversation list and any open thread after each hint. Confidential application rows are not published through Supabase Postgres Changes. On reconnect or app resume, fetch missed records and reconcile by database ID. The app also polls as a fallback. Duplicate hints are expected. Use the database acknowledgement to report a message as saved. [Supabase Realtime authorisation](https://supabase.com/docs/guides/realtime/authorization)

When a worker closes an enquiry, a private change hint triggers the client app to refresh the inbox and clear the open thread. Client policies hide the closed enquiry immediately. Its assigned worker can still access the retained record.

A closure also marks the affected client session for sign-out. The app clears its conversation data and locally signs out when the change is received or picked up on the next refresh. A fresh login starts a new session and an older closure does not sign it out.
