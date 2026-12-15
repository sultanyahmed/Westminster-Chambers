# Westminster Chambers staff workspace

The React app connects to the existing project `mchyrpiryedhqftgqoyk`. It shows waiting enquiries, assigned conversations and replies. The client name is available after assignment. Supervisors and admins also see the transfer directory and existing appointment records. New in-app requests route to the Chambers email inbox.

Copy `.env.example` to `.env.local` and set the project’s public publishable key. Run `npm ci` and `npm run dev`. Use `npm run build` to produce the static website. Serve that build over HTTPS for staff use. No service key belongs in the browser.

Provision a Chambers-approved Auth user with a confirmed email and managed password, then assign a verified display name in `employees` and the least-privilege role in `employee_roles`. Use a trusted Supabase admin workflow for these steps. Ask the worker to enrol an authenticator through the dashboard. Staff data APIs require a current AAL2 session and database membership. The dashboard keeps the browser session in memory.

Only the assigned employee can read the private message thread. The staff queue includes the waiting summary. Supervisors can transfer a conversation, which removes access for the previous assignee. See the [API contract](../shared-contracts/STAFF_DASHBOARD_INTEGRATION.md).
