# Testing

The seeded schema and workflow assertions were run before deployment in a rollback-only transaction against Westminster PostgreSQL, then rerun after applying the recorded migrations. The test transaction creates two synthetic client identities and one synthetic employee, sets their PostgreSQL roles and claims, and rolls back the fixtures. It verifies isolation, staff AAL2, queue visibility, handover, assignment, duplicate sends, read position, consultation updates and closed-chat enforcement. It exercises database-side authorisation. Hosted email OTP, live JWT sessions and delivery to real devices need separate verification.

Run database tests using an owner connection for a disposable database with migrations applied:

```sh
psql "$TEST_DATABASE_URL" -f supabase/tests/workflows.sql
```

Build/test commands:

```sh
./gradlew :androidApp:assembleDebug :composeApp:testDebugUnitTest
./gradlew :composeApp:iosSimulatorArm64Test
```

Before release, exercise the native screens with VoiceOver and TalkBack, font scaling, keyboard navigation and small and large safe areas. Test connectivity interruption, draft retry, reconnect, cross-account WebSocket denial with real Auth JWTs, concurrent acceptance from two staff sessions and push on signed devices. Exercise account recovery and sign-out across process restarts.

The local-only `supabase/tests/concurrent-acceptance.sh` harness holds the first staff transaction open while a second tries to accept the same conversation. Run it against a disposable loopback database with migrations applied. It requires a database-owner connection and creates and removes synthetic fixtures.

The hosted `supabase/tests/hosted-auth.mjs` harness takes approved test mailbox inputs on standard input. It supports two Auth emails, session renewal, owner-versus-other-client Data API checks and two private WebSocket joins. The synthetic draft stays in the authorised test account. Keep codes and sessions out of logs and source control.

## Verification in this workspace

- The Android debug APK built on JDK 21 with SDK 36. The same four shared unit tests also passed on the arm64 iOS simulator. Android’s home screen, four tabs and sign-in gate for a private deep link were observed in the emulator. The unsigned iOS simulator app launched to its branded home screen.
- Hosted workflow and Realtime policy assertions passed after all seven migrations. The public publishable key returned the four services. The hosted endpoints denied anonymous message reads, a private Realtime join and notification worker invocation.
- Both approved test inboxes received Supabase email, but the messages contained confirmation links. Private chat requires verification codes from the Confirm signup and Magic Link templates. The original pre-addressed mail draft has been superseded by the in-app delivery endpoint. Authenticated hosted client-to-client isolation, token renewal and live delivery remain pending that template change. The concurrent acceptance harness is ready for a disposable database. Provider credentials and signed devices are still needed to test actual push delivery.


## Guest chat and staff dashboard

Run `supabase/tests/guest_workflows.sql` after the guest migration. The rollback-only suite verifies guest ownership, cross-guest rejection, staff assignment, messages in both directions, guest expiry and service-only consultation reservations. The Chrome preview of the staff sign-in page and the unauthenticated rejection from the consultation endpoint were verified. Live guest signup depends on the project’s Anonymous Sign-ins setting. Signed-in staff UI and actual email delivery require an authorised staff account and an approved sender respectively.

After enabling hosted anonymous sign-ins, Android opened the guest enquiry screen. Two live synthetic guests confirmed that the owner could read their draft and join their private Realtime topic while the other guest was denied both. The database regression also checks the same authorisation probes that Supabase uses for channel joins.

The closure regression checks that only the affected client session must sign out and that a newer session ignores an older closure. A live synthetic guest received the sign-out flag after closure, lost access to the thread, and could no longer refresh its Auth session after logout. The isolated Android emulator stalled during startup, so the on-device closure sequence was not verified.

## iPhone simulator parity tests

Run the Westminster Xcode scheme with a bootable iPhone simulator. Use the locally signed configuration in [Deployment](DEPLOYMENT.md) to exercise Keychain-backed sessions.

```sh
xcodebuild -project iosApp/Westminster.xcodeproj -scheme Westminster \
  -destination 'platform=iOS Simulator,name=iPhone 17 Pro,OS=26.5' \
  -parallel-testing-enabled NO test
```

The suite checks service navigation, consultation form validation, complaints disclosure, guest sign-in, session restoration and session termination. Use a dedicated simulator and a configured project with anonymous sign-ins enabled for the guest test. That test creates a synthetic Auth identity and ends its session. The tests stop before submitting enquiries or consultation requests.

On 15 December 2026, the iPhone 17 Pro simulator on iOS 26.5 passed all three UI tests. The guest test signed in against the configured Westminster Supabase project, restored the session after terminating and relaunching the app, signed out and reached the guest gate when opening a private conversation link. The Android debug build and all four shared Android unit tests also passed. Real-device push, live staff replies and delivery to the consultation inbox were outside this simulator run.

## Reopening the last screen

With no saved screen, launch the app from its icon and check that it opens Home. Then open a service from Legal Services, fully close the app and reopen it. The service detail should return and Back should lead to Legal Services. Repeat with a main tab and with an authenticated enquiry. When the session has ended, the saved private screen should open Chat, where the app requires a valid session. Choose Home, fully close the app and reopen it to check that Home is saved as the current screen.

The app stores the current route and its previous destination in the platform’s protected storage. It reloads private conversation content from Supabase and does not persist unsent form fields or message drafts as part of screen restoration.

## Store release audit

- The public Westminster Chambers, BSB and Legal Ombudsman content links returned HTTP 200. The [app privacy notice](https://sultanyahmed.github.io/Westminster-Chambers/) and [public deletion request instructions](https://sultanyahmed.github.io/Westminster-Chambers/account-deletion/) are served by GitHub Pages over HTTPS.
- The hosted database workflow, guest workflow and private Realtime assertions passed in rollback-only transactions. The consultation Edge Function harness passed validation, recipient, retry and failure-handling checks with a stubbed provider. No consultation email was sent.
- The Supabase security advisor flagged intentional anonymous Auth and privileged RPCs, private tables with RLS and no direct access policies, and staff leaked-password checking. Include those findings in the production review. The reported `rls_auto_enable` function was confirmed to be an event trigger.
- Device checks still require a signed iPhone, configured APNs and Firebase environments, and an approved end-to-end delivery run. Simulator handoff and production device delivery are separate checks.

### Version 1.0.0 release checks

- The Android API 36 release bundle built and passed release lint and ZIP integrity checks. Its bundle configuration and arm64 and x86_64 native libraries were checked for 16 KB page alignment. The Android emulator opened both directions in Maps, the dialler, the email composer and the published privacy notice.
- The arm64 iOS device archive built successfully with Xcode. Its packaged privacy manifest passed plist validation and includes the app's linked contact information, enquiry and chat content, user identifiers, optional push device identifiers and required reasons for access to container file metadata and app-local preferences. No App Store Connect upload or validation was performed.
- On a clean iPhone 17 Pro simulator running iOS 26.5, the contact and complaints test, service navigation and consultation validation test, and live guest sign-in, restoration and logout test passed. The first external actions test stopped at navigation setup. After correcting the UI test to wait for navigation transitions, a separate run passed both directions, telephone and email assertions. The directions actions opened Apple Maps. The telephone and email assertions accept either native handoff or a clear message on simulators without a handler.
