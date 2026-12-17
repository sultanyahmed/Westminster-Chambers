# Staff dashboard integration

Use Supabase project `mchyrpiryedhqftgqoyk`, URL `https://mchyrpiryedhqftgqoyk.supabase.co` and its existing Auth system. Set a browser-visible project URL and publishable key, for example `VITE_SUPABASE_URL` and `VITE_SUPABASE_PUBLISHABLE_KEY`. Use the signed-in user’s JWT for RPCs and Realtime. Keep service credentials outside the dashboard.

Provision a verified Auth identity through Chambers-administered onboarding, add the verified display name to `employees`, and assign the minimum necessary `employee_roles` through a trusted database operator. Record the grantor. Require staff MFA and ensure the session reaches AAL2 before displaying the queue. Active staff with AGENT, SUPERVISOR or ADMIN can accept and handle assigned conversations. Supervisors and admins can transfer chats, close operational conversations and review consultation requests. Admins can read workflow audit events. Deactivation withdraws database permissions immediately. Existing socket joins can retain their authorisation until refresh, and receive generic invalidation hints only.

| Workflow | Backend contract |
| --- | --- |
| Waiting queue | `waiting_queue(p_limit,p_after_time,p_after_id)` gives subject, category, urgency and queued time. |
| Accept an enquiry | `accept_conversation(p_conversation)` locks the row and creates one active assignment. Handle a conflict by refreshing the queue. |
| Assigned chats | Read `conversations`, `chatbot_answers`, `chatbot_questions` and `conversation_assignments` under RLS. |
| Reply | `send_employee_message(p_conversation,p_message,p_body)`. Reuse the message UUID on retry. |
| Transfer | `transfer_conversation(p_conversation,p_employee)` requires SUPERVISOR or ADMIN and an active, role-bearing destination. Provide the destination’s trusted employee UUID. |
| Transfer destinations | `staff_directory()` gives supervisors and admins active role-bearing employee UUIDs, names and availability. |
| Close | `close_conversation(p_conversation)` permits the assignee or supervisor/admin. The final assignee retains read access according to RLS. |
| Archive or restore | `set_assigned_enquiry_archived(p_conversation,p_archived)` requires MFA and the final assignment to the signed-in employee. It changes the assignment's `archived_at` only after closure. Each transition is audited and retries are safe. The Current list uses a null timestamp and the Archived list uses a recorded timestamp. |
| Consultations | Read `appointment_requests` as SUPERVISOR or ADMIN. `update_appointment_status(p_id,p_status)` verifies each transition. |
| Availability | `set_employee_availability(p_available)` records staff preference for workflow use. |
| Realtime | Join private `staff:changes` and refetch authorised records on `changed` and reconnect. |

See [schema](DATABASE_SCHEMA.md), [chat protocol](CHAT_PROTOCOL.md), [database tests](../supabase/tests/workflows.sql) and [Realtime details](../docs/REALTIME_MESSAGING.md).
