# Deployment

## Native builds

Android builds use Gradle wrapper 8.14.3 and Android SDK 36. Generate the Play bundle with `./gradlew :androidApp:bundleRelease :androidApp:lintRelease`. Sign with the Chambers-controlled Play upload key using protected CI settings or Android Studio. The supported settings are `ANDROID_UPLOAD_KEYSTORE`, `ANDROID_UPLOAD_KEY_ALIAS`, `ANDROID_UPLOAD_STORE_PASSWORD` and `ANDROID_UPLOAD_KEY_PASSWORD`. Without an upload keystore the build produces an unsigned AAB for verification. Supply the production publishable key and endpoint through the release environment.

iOS simulator build on Apple silicon:

```sh
xcodebuild -project iosApp/Westminster.xcodeproj -scheme Westminster \
  -configuration Debug -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath /tmp/westminster-ios ARCHS=arm64 build
```

The simulator build uses local signing and a simulator-only application identifier so the Keychain can restore guest sessions after a relaunch. Keep simulator signing enabled for Auth testing.

For real devices and archives, set the Chambers Apple Developer Team, register the bundle ID, and choose the matching provisioning profile. The project uses `Push.entitlements` for iOS device builds. The release configuration uses the production APNs environment. Confirm it matches the profile. Use `Config.local.xcconfig` or CI equivalents for public settings. See the [Kotlin toolchain compatibility matrix](https://kotlinlang.org/docs/multiplatform-compatibility-guide.html) for supported Xcode and Gradle combinations.

## Store submission

- **Apple** — Archive the Westminster scheme using an App Store Connect-supported Xcode and iOS SDK. Use the Chambers team and a provisioning profile for `com.westminsterchambers`. Validate the signed archive in Organizer before distributing to TestFlight. Complete App Privacy, age rating, the support URL and the privacy policy URL. See [Apple submission requirements](https://developer.apple.com/support/upcoming-requirements/) and [App Review guidelines](https://developer.apple.com/app-store/review/guidelines/).
- **Google Play** — Upload the signed AAB to an internal test track and enrol the app in Play App Signing. Complete Data safety, content rating, the privacy policy URL and the account-deletion URL if applicable. Check the account’s production access and testing requirements in Play Console. See [target API requirements](https://support.google.com/googleplay/android-developer/answer/11926878) and [account deletion requirements](https://support.google.com/googleplay/android-developer/answer/13327111).
- **Public privacy notice** — Review the [published app privacy policy](https://sultanyahmed.github.io/Westminster-Chambers/) and [account-deletion page](https://sultanyahmed.github.io/Westminster-Chambers/account-deletion/) before store submission. Both builds use the published notice by default under Privacy, regulation and complaints. To override the link, use `APP_PRIVACY_POLICY_URL` on Android and `WC_PRIVACY_POLICY_URL` on iOS. In an xcconfig value, spell the slashes as `https:/$()/` so Xcode does not treat them as a comment.
- **Guest identities and deletion** — Guest chat and consultation requests use anonymous Supabase identities. The app provides a deletion request and receipt under Privacy, regulation and complaints. The supervisor queue supports manual completion and the Supabase schedule removes eligible guest records after 90 days. Verify the project, job, staff handling and privacy notice before release. [Guest deletion operations](GUEST_DELETION.md) · [Apple’s in-app requirement](https://developer.apple.com/help/app-review/guideline-reference/5-1-1-account-deletion/)
- **Disclosure review** — Confirm treatment of consultation names, telephone numbers, email addresses and enquiry text, chat messages, profile details, temporary account IDs and optional notification tokens. Confirm the service providers and retention schedule before completing the store disclosures. Use synthetic data for review and testing.

## Push activation

The worker is deployed as `dispatch-notifications` with JWT verification enabled. It requires a separate high-entropy `WC_DISPATCH_SECRET` in Edge Function secrets. Configure a trusted scheduler to send a POST with an authorised gateway JWT and the `X-Westminster-Dispatch` header. Keep both credentials in scheduler secret storage. Grant scheduler access only to operators. A worker without provider configuration returns an unavailable status and leaves pending work untouched.

- Android requires a Firebase Android app for `com.westminsterchambers`. Set the public mobile identifiers listed in `.env.example`. Set server-only `FCM_SERVICE_ACCOUNT_JSON` in Supabase secrets, with Firebase Cloud Messaging send permission.
- iOS requires APNs provisioning and server-only `APNS_PRIVATE_KEY`, `APNS_KEY_ID`, `APNS_TEAM_ID`, `APNS_BUNDLE_ID` and `APNS_ENVIRONMENT`. The APNs environment must match the mobile build’s entitlement. Use separate environment credentials for test and release.

Test allow/deny, foreground/background delivery, notification taps, changed tokens, disabling push and signing out. Lock-screen alert text is generic. The optional conversation identifier is opaque and the destination is validated by Auth and RLS. Worker batches use leases and can retry, so generic alerts can be repeated after partial provider failure. Define monitoring, outbox retention and a support procedure before activation.
