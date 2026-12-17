# Supabase setup

Project reference `mchyrpiryedhqftgqoyk`. Project URL `https://mchyrpiryedhqftgqoyk.supabase.co`. The Codex MCP registration is `supabase-westminster` because the pre-existing `supabase` registration points at a different project. The scoped OAuth connection was verified with `get_project_url` before changes.

Eleven migration files in `supabase/migrations` use the version IDs recorded by MCP. The project contained no application relations, buckets, recorded migrations or Edge Functions on initial inspection. Use `list_migrations` to confirm applied versions. Use `apply_migration` for new migrations. The CLI alternative is `supabase link --project-ref mchyrpiryedhqftgqoyk`, `supabase migration list`, then `supabase db push --dry-run`. Apply a reviewed pending migration with `supabase db push`. Keep committed versions aligned with the actual remote history. Do not replay already recorded migrations.

## Auth and consultation settings

Enable **Anonymous Sign-ins** in [Auth Providers](https://supabase.com/dashboard/project/mchyrpiryedhqftgqoyk/auth/providers). The app uses Supabase Auth to issue a unique guest identity without asking the visitor for an email or a password. Keep the hosted anonymous signup rate limit enabled. Review bot protection and sign-up volume before public release. Supabase Auth and database policy require a current guest session and limit guest conversation access to seven days from signup. Legacy authenticated clients can still access their existing records. [Supabase guest authentication](https://supabase.com/docs/guides/auth/auth-anonymous)

Build 6 opens the official Chambers contact form in a browser inside the app. The website controls its CAPTCHA, confirmation and email routing. No Supabase mail secrets are needed for this flow. Confirm the website’s email action routes to `info@westminsterchambers.co.uk` before relying on email delivery. [Official Chambers contact page](https://westminsterchambers.com/contact-us/)

The `submit-consultation` Edge Function remains for older builds that used Supabase to send consultation emails. That endpoint requires `RESEND_API_KEY` and `CONSULTATION_FROM_EMAIL` for an approved, verified sender. [Supabase email dispatch guide](https://supabase.com/docs/guides/functions/examples/send-emails)

Use only the publishable key for mobile and staff browser builds. Use HTTPS and synthetic accounts in development. Local SMTP testing can be done independently of hosted client sign-in.

## Realtime and project administration

Database triggers and Realtime RLS are recorded in the migration history. In Realtime Settings, enable Realtime and turn off **Allow public access** for defence in depth. The application subscriptions are private. Confirm region, backups and retention in the project dashboard before processing client information. [Supabase Realtime settings](https://supabase.com/docs/guides/realtime/settings)

Provision employee identities through trusted Auth administration. Use the process in [staff integration](../shared-contracts/STAFF_DASHBOARD_INTEGRATION.md). Notification activation is described in [deployment](DEPLOYMENT.md).
