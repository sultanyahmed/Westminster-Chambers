# Chat and consultation protocol

All calls use the current Supabase Auth access token. Parameters follow the migration names.

| RPC | Parameters and result |
| --- | --- |
| `create_conversation` | `p_id` UUID. Returns the matching request or the owner's existing draft. |
| `submit_chatbot_answer` | `p_conversation`, `p_question`, `p_answer`. Validates the enabled question and upserts an answer in an owned draft. |
| `request_agent_handover` | `p_conversation`, `p_immediate`. Submits full answers, or permits an explicitly requested direct handover. Returns current conversation. |
| `conversation_inbox` | Optional `p_limit`, `p_before_time` and `p_before_id`. Returns subject, state, unread flag and latest preview. |
| `message_page` | `p_conversation` and optional `p_before_time`, `p_before_id`. Maximum 40 rows in descending order. Treat timestamps as UTC. |
| `send_client_message`, `send_employee_message` | `p_conversation`, client-generated `p_message`, `p_body`. Returns the persisted row. Retry with identical parameters. |
| `mark_conversation_read` | `p_conversation`, `p_message`. Moves the caller’s read boundary upward to the saved message time. |
| `create_appointment_request` | `p_id`, `p_practice`, `p_type`, `p_date` (ISO date), `p_window` (MORNING/AFTERNOON), `p_notes`, optional `p_conversation`. Returns the request starting at PENDING. |

The server permits BOT_ACTIVE → WAITING_FOR_AGENT → AGENT_ASSIGNED → ACTIVE. Staff may close waiting, assigned or active conversations. CLOSED is terminal. A representative may transfer subject to the staff role rules. The first saved response in an assigned conversation moves it to ACTIVE. The inbox and thread contain records relevant to the authorised identity. See [Realtime](../docs/REALTIME_MESSAGING.md) for subscription and reconciliation.
