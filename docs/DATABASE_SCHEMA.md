# Database schema

Every public application table uses RLS. Columns, constraints and indexes are authoritative in the [core migration](../supabase/migrations/20261214194225_core.sql).

| Table | Purpose and relationships |
| --- | --- |
| profiles | One record per Auth UUID. The Auth trigger creates or synchronises the email. Profile RPC modifies name and phone. |
| employees | One trusted staff record per Auth UUID, with verified display name, active and availability flags. |
| employee_roles | Composite key on employee and role. Roles are AGENT, SUPERVISOR and ADMIN with grant attribution. |
| practice_areas | Public enabled services indexed by unique slug with a display order. |
| chatbot_questions | Configuration with unique keys, order, input types and allowed options. |
| conversations | Owned by an Auth UUID, optionally linked to a practice area. Contains lifecycle, representative and activity timestamps. One draft per client. |
| chatbot_answers | One JSON value per conversation/question pair. |
| conversation_assignments | Employee assignment history. Partial unique index allows one current assignee per conversation. |
| messages | Conversation, sender, text, server timestamp and idempotency UUID. The sender UUID and type are server-controlled. History uses a composite cursor. |
| conversation_reads | Per-user, per-conversation monotonic last-read timestamp. |
| appointment_requests | Owned consultation preference with a type, date, UK time window and status. An optional linked conversation must belong to the same client. |
| push_devices | Private registration by platform and token, tied to an Auth session and revocation timestamp. |
| notification_preferences | One opt-in preference row per Auth UUID. |
| audit_events | Actor, action, resource, metadata and timestamp. Workflow events exclude message and answer bodies. |

The private schema stores rate-limit counters and a leased push outbox. The public schema contains scoped RPCs. Paths in [chat protocol](../shared-contracts/CHAT_PROTOCOL.md) describe the client-facing operations.
