# Build TypeDot for Android

Open the repository root in Android Studio with compatible AGP support or use the included Gradle wrapper. Install a JDK 21, Android Platform 37.2 and Build Tools 37.0.0. Set ANDROID_HOME or use Android Studio's local.properties. No Firebase files, model weights, API keys or signing secrets are needed.

```sh
sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "platform-tools"
./gradlew :engine:test :app:testDebugUnitTest
./gradlew :app:lintDebug
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
./gradlew :app:assembleRelease :app:bundleRelease
```

On Windows, use gradlew.bat. Android device checks require an attached device or emulator. Use a fresh test profile and run `./gradlew :app:connectedDebugAndroidTest`. The test suite includes setup, Compose navigation, Keystore tamper detection, Room and native text editing. CI runs on a push or pull request. No repository is published by the build.

| Output | Location |
|---|---|
| Installable development APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Instrumentation APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` |
| Unsigned release APK | `app/build/outputs/apk/release/app-release-unsigned.apk` |
| Unsigned Android App Bundle | `app/build/outputs/bundle/release/app-release.aab` |
| Lint | `app/build/reports/lint-results-debug.html` |
| Unit tests | `engine/build/reports/tests/test/index.html` and `app/build/reports/tests/testDebugUnitTest/index.html` |

The development and instrumentation APKs use the local debug identity. Both local release outputs are unsigned. The release configuration enables R8 and resource shrinking. Production signing belongs to the owner. Use Android Studio’s Generate Signed Bundle / APK with a private key outside this repository. Test the actual signed variant before distribution. Do not use the debug signing identity for production.

## Render and layout checks

After the Android host tests run, the Compose renders are in `app/build/reports/render`. On Linux with ICU and Pillow installed, run the following checks from the repository root.

```sh
python3 tools/check_android_regex.py
python3 tools/check_portrait_layout.py
```

The keyboard check measures 34 key centers, four row bounds and the clearance reserved for system controls. The review example uses a fixed synthetic response. It never contacts a provider.

## Optional real model test

The desktop LiteRT JNI binary requires Java 25 for this test only. Make Java 25 discoverable as a Gradle toolchain. Keep the build JVM on 21. Download an authorized model outside the project, review its license, verify the digest from Models.kt and point the test at it. Without the variable the optional test is skipped.

```sh
AUTOKEYBOARD_TEST_MODEL=/absolute/path/to/model.litertlm ./gradlew :engine:test --tests '*LocalTest*'
```

## Code map

| Path | Purpose |
|---|---|
| engine/src/main | Testable Kotlin editing, privacy, language, prompt, HTTP and routing logic |
| app/src/main | Android service and activity, Compose controls, Room, DataStore, Android Keystore, model installation and inference |
| app/src/test | Android framework and Compose host tests |
| app/src/androidTest | Device-only tests |
| app/schemas | Room schema snapshots |
| .github | Build checks and dependency updates |
| docs | [Architecture](ARCHITECTURE.md), [threat model](SECURITY.md), [privacy](PRIVACY.md), [provider notes](PROVIDERS.md) and [user guide](USER_GUIDE.md) |

## Pinned toolchain and direct dependencies

| Component | Version |
|---|---|
| JDK / Gradle / Android Gradle Plugin | 21 (tested on 21.0.13) / 9.9.4 / 9.5.3 |
| Kotlin, Compose compiler and serialization plugins | 2.4.21 |
| KSP / Hilt and compiler | 2.3.15 / 2.61 |
| Android minimum, target, compile / Build Tools | 26, 37, 37.2 / 37.0.0 |
| Compose BOM for UI, Material 3 and UI tests | 2026.12.00 |
| Activity Compose / Lifecycle Compose | 1.13.0 / 2.11.1 |
| Room runtime, compiler and testing / DataStore / WorkManager | 2.8.5 / 1.3.0 / 2.12.0 |
| LiteRT-LM Android and desktop test binary | 0.20.1 |
| Kotlinx serialization JSON / coroutines | 1.13.0 / 1.11.0 |
| Retrofit / OkHttp and MockWebServer | 3.0.0 / 5.5.1 |
| JUnit / MockK / Robolectric | 4.13.2 / 1.14.13 / 4.18.1 |
| AndroidX test runner / test JUnit | 1.7.0 / 1.3.0 |

The wrapper verifies the distribution SHA-256. Exact plugin and dependency declarations are in the Gradle Kotlin DSL files. For the resolved graph run `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`. The chosen Compose libraries require a recent Android 17 minor platform for compilation.

## Third-party notices

The 38,228-word English subset comes from the [LibreOffice English dictionary](https://github.com/LibreOffice/dictionaries/tree/master/en), based on SCOWL. The build includes the [original attribution and licenses](../app/src/main/assets/SCOWL.txt). Lowercase alphabetic stems of 3–20 characters were extracted, sorted and deduplicated. Common chat words, next-word rules, transliteration and typo maps are maintained in Language.kt. The original dot alphabet is drawn with Compose. The project uses no proprietary Nothing artwork and has no affiliation with Nothing Technology or Google. Separate terms apply to cloud providers and model downloads.
