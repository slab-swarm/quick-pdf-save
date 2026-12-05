# Build Instructions

## Prerequisites

- **JDK:** 17 or 21 (verified with Eclipse Temurin JDK 21)
- **Android SDK:** `compileSdk = 36` (`release(36)`), Build Tools compatible with AGP `9.1.1`
- **Gradle:** Installed `gradle` command (or Android Studio Narwhal / Meerkat+)
- **Zero Secrets Required:** No API keys, no `.env` values, and no `google-services.json` are required. QuickPDF compiles and runs 100% locally.

## Build Debug APK

From the project root:

```bash
gradle :app:assembleDebug
```

Output artifact:
```text
app/build/outputs/apk/debug/app-debug.apk
```

## Build Release APK / AAB

Configure your release signing keystore environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) or use Android Studio's **Build → Generate Signed App Bundle / APK**, then run:

```bash
gradle :app:assembleRelease
# or for Play Store AAB:
gradle :app:bundleRelease
```

## Run Unit Tests

Run all pure-JVM engine, validation, PDF protection, filename, and SSRF security tests (works completely offline):

```bash
gradle :app:testDebugUnitTest --tests "com.example.QuickPdfEngineUnitTest" --tests "com.example.ExampleUnitTest"
```

Run the full unit + Robolectric test suite (requires Maven Central access for Robolectric's Android framework jar on first run):

```bash
gradle :app:testDebugUnitTest
```

## Verify Checksum

```bash
sha256sum app/build/outputs/apk/debug/app-debug.apk
```
