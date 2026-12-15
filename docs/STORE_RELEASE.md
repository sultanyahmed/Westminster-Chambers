# Westminster Chambers 1.0.0 store release

The Android and iOS application identifier is `com.westminsterchambers`. Android version code and iOS build number are both 1. Mobile builds use the existing Westminster Chambers Supabase project.

## Files and submission

- **Google Play** — `Westminster-Android-release-unsigned.aab` is the Play-format release bundle for Android API 36. Rebuild with the Chambers upload keystore configured in the release environment, then upload to an internal test track. The unsigned bundle is for verification before signing.
- **Apple** — `Westminster-iOS-Release-unsigned.xcarchive.zip` contains the arm64 iOS device archive, its dSYM and the bundled privacy manifest. Build and sign for the Chambers Apple Developer team using the Westminster scheme and a provisioning profile for the application identifier. Validate the signed archive in Xcode Organizer and distribute it to TestFlight before requesting review.
- **Local testing** — The debug Android APK and locally signed iPhone simulator build are for development and acceptance testing.
- **Integrity** — Run `shasum -a 256 -c Westminster-Release-SHA256SUMS.txt` in the deliverables directory.

See the [build, signing and deployment instructions](https://github.com/sultanyahmed/Westminster-Chambers/blob/main/docs/DEPLOYMENT.md).

## Public URLs for the store forms

| Field | URL |
| --- | --- |
| Privacy policy | [App privacy policy](https://sultanyahmed.github.io/Westminster-Chambers/) |
| Google Play account-deletion resource | [Account and data deletion](https://sultanyahmed.github.io/Westminster-Chambers/account-deletion/) |
| Support | [Contact Westminster Chambers](https://westminsterchambers.com/contact-us/) |
| Staff operations | [Cloudflare staff dashboard](https://westminster-chambers-staff.pages.dev/) |

## Production checks

- Confirm the authorised Apple team, Google Play account and upload key. Use signed store test tracks for physical-device acceptance.
- Check both offices’ map handoffs, dialler, default email app, guest enrolment and logout on supported devices. Use synthetic enquiries for staff and client messaging.
- Configure production APNs and Firebase and verify the notification flows. Check the remote dispatch scheduler and token invalidation.
- Validate receipt in the consultation inbox during an approved delivery test. The automated transport tests stop before sending email.
- Confirm the account-deletion workflow, operator responsibilities and legally required retention periods with Chambers. Apple requires an in-app way to initiate deletion of guest accounts. Review the current Settings support route against that requirement before submission. [Apple account deletion guidance](https://developer.apple.com/help/app-review/guideline-reference/5-1-1-account-deletion/)
- Approve the listing copy, screenshots and official artwork for distribution. Complete the store questionnaires and policy disclosures in the respective developer accounts. Generate the iOS privacy report in Xcode Organizer and compare it with the App Store Connect disclosures.

## Draft store listing

**App name**

Westminster Chambers

**App Store subtitle**

Legal services and enquiries

**Google Play short description**

Browse our legal services, start a private chat or request a consultation.

**Description**

Find out how Westminster Chambers can help with family law, children law, property and trusts, and immigration law. Browse the legal services, meet barrister Ahmed Malik and find the contact details and directions for our offices.

Start an enquiry in private guest chat for a member of Chambers to review, or submit a consultation request in the app. A consultation request is subject to confirmation from Chambers.

**Review notes**

Public information is available from Home, Legal Services and Contact. Choose Chat and Start private chat to begin a guest session. The enquiry screen collects a name and a practice area. A staff response requires a member of Chambers to pick up the enquiry. Coordinate review access through the store's private review information. Use synthetic details for any test enquiries.

Capture current-build screenshots with no personal information. Apple requires screenshots for iPhone and iPad because the iOS target supports both. Google Play requires an app icon, a feature graphic and screenshots. [Apple screenshot specifications](https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications/) · [Google Play preview assets](https://support.google.com/googleplay/android-developer/answer/9866151)
