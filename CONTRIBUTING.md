# Contributing to BattAlert

Thanks for helping. This guide covers building, the project's conventions, and what a change needs before it's merged. For how the app works inside (layers, LAN protocol, pairing, sync, background execution), read [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) first.

## Requirements

- **JDK 21**
- **Android SDK** with platform **37.1** and build-tools **36 or newer**
- A `local.properties` file in the project root with `sdk.dir=...`. Android Studio creates it when you open the project.

The Gradle wrapper (`./gradlew`) downloads the right Gradle version. All dependency versions are in `gradle/libs.versions.toml`.

## Build and test

```sh
./gradlew :app:assembleDebug              # dev build
./gradlew :app:testDebugUnitTest          # JVM unit tests
./gradlew :app:connectedDebugAndroidTest  # instrumented tests (device or emulator)
./gradlew spotlessCheck                   # formatting, lint, license headers
./gradlew :app:assembleRelease            # R8-minified release APK
./gradlew :app:bundleRelease              # release App Bundle for Google Play
```

With more than one device connected, choose the target for instrumented tests, e.g. `ANDROID_SERIAL=<serial> ./gradlew :app:connectedDebugAndroidTest` (PowerShell: `$env:ANDROID_SERIAL='<serial>'`).

### Build types

| Build | Package | Launcher name | Version | Signing |
|---|---|---|---|---|
| `debug` | `dev.battalert.mrsluffy.dev` | BattAlert Dev | `x.y.z-dev` | debug key |
| `release` | `dev.battalert.mrsluffy` | BattAlert | `x.y.z` | your release key, see below |

The dev build installs next to the release app, so you can test without disturbing a real pairing. Each install is a separate device on the network; pair it like any other phone if you want it in a group.

### Release signing

Release builds read the keystore from `local.properties`, falling back to environment variables of the same names (for CI):

```properties
RELEASE_STORE_FILE=/path/to/battalert-release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

If these aren't set, release builds are produced **unsigned** rather than failing. Never commit a keystore or these values; `local.properties` and `*.jks` are git-ignored.

## Code style

Formatting and lint run through **Spotless**:

- **Kotlin:** ktlint 1.8.0 (Android Studio style, base rules in `.editorconfig`) plus the [Compose rules](https://github.com/mrmans0n/compose-rules) for ktlint.
- **Java:** google-java-format (AOSP style).
- **License header:** every `.kt`, `.kts` and `.java` file must start with the Apache 2.0 notice in `spotless/copyright.txt`.

Run `./gradlew spotlessApply` before committing. It fixes formatting and adds the license header to new files. `spotlessCheck` must pass.

Compose rules worth knowing, since the check enforces them:

- Composables that emit UI take a `modifier: Modifier = Modifier` parameter and apply it to their root.
- Lambdas used inside `LaunchedEffect` and similar go through `rememberUpdatedState`.
- Callback parameters are named in the present tense: `onScan`, not `onScanned`.

## Project conventions

- **Layers:** `domain` is pure Kotlin with no Android imports. `data` coordinates storage and networking. `platform` wraps Android APIs. `feature/*` holds screens and ViewModels. ViewModels never touch Room, sockets or `Context`. Details are in the architecture doc.
- **Reuse before you copy.** Shared building blocks already exist:
  - `common`: `stateInWhileSubscribed`, `tickerFlow`
  - `designsystem`: `LargeTitleScaffold`, `GroupedSection`, `GroupDivider`, `BackButton`, `CenteredProgress`, `rememberUrlOpener`
  - `platform.permission`: `rememberNotificationPermissionRequest`, `openAppNotificationSettings` and the other settings shortcuts
  - `domain.model`: `DeviceIdentifiers` (ID and fingerprint checks), `FieldLimits` (text limits for peer input)
  - `data.mapper`: `toPeerEntity` (building a paired device row)
  - `OutboxFactory.control(...)`: replicated control messages
- **Validate peer input.** Anything from the network, a QR code or a deep link is untrusted. Check IDs with `DeviceIdentifiers` and clamp text with `FieldLimits`.
- **Strings** go in `res/values/strings.xml`. Don't hard-code user-visible text.
- **Tests:** pure logic gets JVM unit tests in `app/src/test`; Room, TLS and anything that needs Android goes in `app/src/androidTest`. New behavior needs a test.

## Things that can bite

- **Room schema.** `DeviceEntity`'s field order defines the table's column order and schema hash. Don't reorder fields, and add a migration for any schema change. The exported schema in `app/schemas` must only change on purpose.
- **Kotlin is pinned to 2.4.x.** Hilt 2.61 can't read Kotlin 2.5 metadata. Upgrade Kotlin once a newer Hilt supports it.
- **Compose rules are pinned to 0.6.10.** Version 0.7.x needs ktlint 2.x and crashes on ktlint 1.8.0.
- **R8 and reflection.** Release builds shrink code. Libraries that load classes by name need keep rules in `app/proguard-rules.pro`. ML Kit's component registrars are kept there; without that rule, the Scan code tab crashes in release builds only. Always try a release build after adding a dependency.
- **KSP "Storage corrupted" errors** after interrupted builds: stop Gradle (`./gradlew --stop`) and delete `app/build/kspCaches`.

## Dependency licenses

[Licensee](https://github.com/cashapp/licensee) checks every dependency's license at build time against the allowlist in `app/build.gradle.kts` (Apache-2.0, BSD-3-Clause, MIT, plus the Android SDK and ML Kit terms for Google's libraries). A dependency with any other license fails the build. Don't add an exception without a written reason (`because(...)`). The report ships in the app as `assets/licenses.json` and is shown in **Settings → Open source licenses**.

## Permissions

Don't add a permission without updating this table and explaining why in the pull request.

| Permission | Why | When |
|---|---|---|
| `POST_NOTIFICATIONS` | Show alerts | Runtime, Android 13+ |
| `ACCESS_LOCAL_NETWORK` | All LAN traffic (NSD and TCP, inbound and outbound) for apps targeting API 37 | Runtime, Android 17+ (Nearby devices group) |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Sockets; Wi-Fi and hotspot change callbacks. No internet traffic is made | Install |
| `CHANGE_WIFI_MULTICAST_STATE` | Short mDNS discovery windows; prerequisite for the `connectedDevice` service type | Install |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` | Background connection service | Install |
| `RECEIVE_BOOT_COMPLETED` | Restart monitoring after reboot and app update | Install |
| `WAKE_LOCK` | Timed (at most 20 s) locks around one network exchange | Install |
| `CAMERA` | Scan the pairing QR code; used only on that screen | Runtime, optional |

BattAlert never requests `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; it only links to the system settings screen.

## Testing on real phones

Emulators can't reproduce Doze, phone makers' background killers or Wi-Fi power saving. Changes to battery monitoring, delivery or background behavior need the three-device scenarios in [docs/TESTING.md](docs/TESTING.md).

## Pull requests

1. Keep each pull request to one topic.
2. Before opening it, run:
   ```sh
   ./gradlew spotlessCheck :app:testDebugUnitTest :app:assembleRelease
   ```
   and the instrumented tests if you touched storage, networking or pairing.
3. Describe what changed, why, and how you tested it, including which phones and Android versions.
4. Screenshots for UI changes, in light and dark theme.

## License

By contributing, you agree that your contributions are licensed under the [Apache License 2.0](LICENSE).
