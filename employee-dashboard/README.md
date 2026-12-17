# Westminster Chambers staff workspace

The React app connects to the existing project `mchyrpiryedhqftgqoyk`. It shows waiting enquiries, assigned conversations and replies. The client name is available after assignment. Supervisors and admins also see the transfer directory and existing appointment records. New in-app requests route to the Chambers email inbox.

Copy `.env.example` to `.env.local` and set the project’s public publishable key. Run `npm ci` and `npm run dev`. Use `npm run build` to produce the static website. Serve that build over HTTPS for staff use. No service key belongs in the browser.

Provision a Chambers-approved Auth user with a confirmed email and managed password, then assign a verified display name in `employees` and the least-privilege role in `employee_roles`. Use a trusted Supabase admin workflow for these steps. Ask the worker to enrol an authenticator through the dashboard. Staff data APIs require a current AAL2 session and database membership. The dashboard keeps the browser session in memory.

Only the assigned employee can read the private message thread. The staff queue includes the waiting summary. Supervisors can transfer a conversation, which removes access for the previous assignee. See the [API contract](../shared-contracts/STAFF_DASHBOARD_INTEGRATION.md).

In **Assigned to me**, open a closed enquiry and choose **Archive closed enquiry** to remove it from **Current**. Use **Archived** to view it or restore it. The conversation, messages and retention schedule are preserved. Apply `20261217211500_staff_enquiry_archive.sql` before deploying a dashboard version that uses the archive.

## Cloudflare Pages

The production dashboard is available at [westminster-chambers-staff.pages.dev](https://westminster-chambers-staff.pages.dev/).

Build with `npm ci` and `npm run build` from `employee-dashboard/`. Use the existing Westminster project URL and its publishable key as the Vite build variables. Deploy only `dist/`. Cloudflare Pages applies the security headers in `public/_headers`, including the HTTPS and WebSocket origins for the existing Supabase project. If the approved backend changes, update both the build variables and the header’s connection allowlist together.

A Pages Direct Upload deployment stays online independently of the development computer. The HTTPS URL serves the sign-in screen. The existing Supabase staff membership, multifactor authentication and database policies control access to enquiries and messages. For later updates, build again and run `wrangler pages deploy dist --project-name=westminster-chambers-staff --branch=main`.
