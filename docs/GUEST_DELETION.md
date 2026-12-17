# Guest account deletion and 90-day retention

The guest account is a Supabase anonymous identity created when a visitor starts private chat. The 90-day retention period for guest records starts when the identity is created. Guest chat access normally expires sooner.

## In-app requests

Guests can open **Privacy, regulation and complaints** from Settings, select **Delete guest account and data**, and submit a request. The authenticated guest ID comes from the session. Retrying returns the original receipt. The app stores the receipt in a dedicated Android Keystore-backed vault or the iOS Keychain. Users can also copy it and check the status after signing out. The status endpoint returns only the random receipt and a coarse outcome.

An MFA-verified supervisor or administrator can open **Deletion requests** in the staff dashboard. Assign an operator to check the queue and respond to requesters. Follow the approved retention process for consultations delivered to the Chambers inbox, exports, backups and any records needed for legal obligations or claims. Update the guest with the verified outcome. [ICO right to erasure guidance](https://ico.org.uk/for-organisations/uk-gdpr-guidance-and-resources/individual-rights/individual-rights/right-to-erasure/)

For an authorised early deletion, a database operator checks the guest ID against the request, verifies any off-platform copies, and reviews any records that legally require retention. Transfer required records to approved restricted storage before removing the live records. Use the private `chambers_private.purge_guest(uuid)` function only for the identified guest whose removal has been approved. A return value of `false` means it performed no deletion. Normal dashboard or mobile credentials cannot execute it. The dashboard can record completion once the original Supabase identity has been removed.

## Daily Supabase job

The three retention migrations were recorded on the Westminster Chambers project on 16 December 2026. The job was active at 03:15 GMT. At activation, no existing guest was eligible. A separate hosted test created a synthetic guest and verified linked-record removal and receipt preservation inside a rolled-back transaction.

Apply the three migrations in order using the existing project `mchyrpiryedhqftgqoyk`. The first creates the deletion request workflow, the second creates the private retention operations, and the last enables `pg_cron` and schedules `westminster-guest-account-retention` at 03:15 daily in the scheduler’s time zone. Supabase projects use UTC by default. Check the project's scheduler configuration and monitor job execution in the Supabase Cron dashboard. [Supabase Cron](https://supabase.com/docs/guides/cron)

Each run processes up to 500 anonymous users created 90 or more days ago. It removes their Supabase Auth identities, app conversations, messages, chatbot answers, read receipts, assignments, linked appointment data, profiles and push registrations. Consultation emails already delivered to the Chambers inbox and data in provider backups follow their own retention process. Staff accounts are outside the purge. A subject with a lawful preservation requirement can be placed on a private database hold with a review date before the account becomes eligible. The review date is for the operator to review the hold. Remove the hold after the obligation ends or after the required records have been archived.

Some open requests may still require an outcome after the automatic job removes the account. The case receipt remains pending in the dashboard until a human verifies the outcome. Completed receipts expire after another 90 days.

## Finished guest chats

`westminster-finished-guest-logins` runs every minute. It removes an anonymous login, its Auth sessions and its app profile after staff have closed all its chats and at least two minutes have passed. Staff accounts, accounts with a newer session, held records and accounts with pending deletion requests stay outside this early cleanup.

Closed enquiries and messages are retained under their existing staff access permissions. A private record keeps the original guest creation date so the daily 90-day job still purges the remaining app data. Deleting the login does not mark a formal data deletion request as complete. The new workflow is covered by [finished guest login tests](../supabase/tests/finished_guest_logins.sql).

Before enabling the scheduler, review the number of guest accounts already eligible and check for any approved holds. Verify `cron.job` shows the expected job, active flag and schedule. Inspect `cron.job_run_details` after the first scheduled run. A foreign-key failure rolls back that guest’s purge and emits a warning so the operator can investigate. The job can be paused in Supabase Cron without removing the deletion request flow.

Run the local SQL verification scripts `supabase/tests/guest_deletion.sql` and `supabase/tests/guest_retention.sql` against an isolated database with synthetic fixtures. Before submitting to App Review, demonstrate the account creation, deletion request, receipt and status on the build installed on real hardware.
