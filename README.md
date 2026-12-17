# Westminster Chambers mobile

A Kotlin Multiplatform application for Android and iOS. Public pages are available offline. Private chat uses Westminster Chambers’ existing Supabase project, `mchyrpiryedhqftgqoyk`. Guest chat uses a temporary Supabase identity. Consultation requests use the official Chambers website form in an in-app browser. Dark mode is optional and can be changed in Settings.

| Directory | Contents |
| --- | --- |
| `composeApp` | Shared Compose UI, navigation, state, Supabase repositories and tests |
| `androidApp` | Native Android entry point, Keystore storage, links and Firebase messaging |
| `iosApp` | Xcode application, Keychain storage, links and APNs |
| `employee-dashboard` | React staff workspace, Supabase Auth and MFA |
| `supabase` | Recorded migrations, rollback-only integration tests, Auth templates and notification worker |
| `branding` | Website-derived brand values, original artwork and font licence |
| `shared-contracts` | API, database and future staff dashboard contracts |

Install JDK 17 or 21 and Android SDK 36. Set `sdk.dir` in ignored `local.properties` or use `ANDROID_HOME`. Set `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` there or in the build environment. Android API 26 and iOS 16 are the minimum app targets.

```sh
./gradlew :androidApp:assembleDebug :composeApp:testDebugUnitTest
```

For iOS, open `iosApp/Westminster.xcodeproj` and use the shared Westminster scheme. Create an ignored `iosApp/Config.local.xcconfig` with `WC_SUPABASE_HOST` and `WC_SUPABASE_PUBLISHABLE_KEY`. The Xcode build invokes the Gradle Kotlin framework task. See [deployment](docs/DEPLOYMENT.md) for the simulator build and device-signing setup. For AAPT AppleDouble errors on removable drives, build from an APFS checkout or set `WESTMINSTER_BUILD_ROOT` to an APFS path for the Android build.

- [Supabase setup](docs/SUPABASE_SETUP.md)
- [Verification](docs/TESTING.md)
- [Security and release review](docs/SECURITY.md)
- [Staff dashboard integration](shared-contracts/STAFF_DASHBOARD_INTEGRATION.md)

[Employee dashboard setup](employee-dashboard/README.md)
