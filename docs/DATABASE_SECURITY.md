# Database permissions

Direct application writes are denied to the anonymous and authenticated database roles. Enabled practice areas are public. Profile, enquiry, conversation, message, answer, read positions and request queries are filtered by current Auth identity and role. Inexperienced or unenrolled employees authenticate as ordinary users until they have a trusted staff record, a role and an AAL2 session.

Assigned staff read their conversations and answers. The waiting-queue RPC returns subject, category, urgency and queue time. It omits free-text answers, messages and profile details. Supervisors and admins review consultation requests. Admins can read audit events. Device tokens have no mobile SELECT grant.

Elevated functions pin their search paths, validate identity and permissions, and lock the conversation row before assignment or state-changing writes. The partial unique index provides an additional one-assignee invariant. The idempotency UUID is scoped by conversation and sender. Closed conversations reject new messages. A send retry with the same ID must match the stored sender and body.

Supabase service credentials belong only in trusted operations. Treat all public key callers as untrusted. See the [rollback-only integration tests](../supabase/tests/workflows.sql) and [Realtime security notes](REALTIME_MESSAGING.md).
