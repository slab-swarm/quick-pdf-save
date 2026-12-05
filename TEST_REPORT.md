# QuickPDF Test Report

**Build Date:** December 5, 2026  
**Version:** 1.0.0 (`com.quickpdf.android`)  
**Build Tooling:** Android Gradle Plugin `9.1.1`, Kotlin `2.4.21`, KSP `2.3.14`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 29`

---

## 1. Build & APK Verification

| Check | Result | Details |
| :--- | :--- | :--- |
| `:app:compileDebugKotlin` | **PASS** | 0 errors, 0 warnings |
| `:app:packageDebug` (`app-debug.apk`) | **PASS** | `app/build/outputs/apk/debug/app-debug.apk` |
| Debug APK Size | **28.07 MB** (`29,437,170` bytes) | Reduced from 59 MB after replacing `material-icons-extended` with native `QuickPdfIcons` vectors and removing unused dependencies. Within Acceptable (< 30 MB) tier even unminified. |
| Debug APK SHA-256 | `6358f15fa61019692ee3acc37496c9f07d5115cec9998ed6658158aa8543d64f` | Measured directly from compiled artifact via `sha256sum`. |

---

## 2. Automated JVM Unit Test Results

Command executed:
```bash
gradle :app:testDebugUnitTest --tests "com.example.QuickPdfEngineUnitTest" --tests "com.example.ExampleUnitTest"
```

- **Total Executed:** 17
- **Passed:** 17
- **Failed:** 0
- **Skipped:** 0

### Verified Test Cases (`QuickPdfEngineUnitTest` — 16/16 Passed)
1. `filename generator follows 6-level priority and strips sensitive PII` — **PASS**
2. `filename generator neutralizes path traversal and double extensions` — **PASS**
3. `filename generator parses RFC 5987 international Content-Disposition` — **PASS**
4. `duplicate filename numbering increments cleanly without overwriting` — **PASS**
5. `filename templates apply date formatting` — **PASS**
6. `document type detector classifies PDF, images, login, CAPTCHA, and error HTML accurately` — **PASS**
7. `official document protection preserves digitally signed Letter PDF byte-for-byte` — **PASS**
8. `official document protection preserves encrypted and already-matching A4 PDFs` — **PASS**
9. `pdf transformation geometry preserves exact aspect ratio and detects actual-size overflow` — **PASS**
10. `page range parser parses complex ranges safely` — **PASS**
11. `custom paper dimensions convert accurately from mm, cm, and inches` — **PASS** *(caught and fixed a real pre-conversion clamping bug during development)*
12. `html sanitizer strips script, iframe, inline handlers, and javascript URIs` — **PASS**
13. `color mode check prevents silent bypass of grayscale transformation` — **PASS**
14. `synthetic PDF fixture validation verifies valid, signed, encrypted, truncated, and fake-HTML files` — **PASS**
15. `secure download handler blocks loopback, link-local, RFC1918, CGNAT, and unique-local IPv6 hosts` — **PASS**
16. `custom margins and all standard paper sizes resolve to expected PDF point dimensions` — **PASS**

### Baseline Test (`ExampleUnitTest` — 1/1 Passed)
17. `addition_isCorrect` — **PASS**

---

## 3. Robolectric Test Suite Status (Environment Limitation)

Files authored and compiled cleanly:
- `app/src/test/java/com/example/QuickPdfRobolectricTest.kt`
- `app/src/test/java/com/example/ExampleRobolectricTest.kt`

**Observed Result in Cloud Build Sandbox:** **Blocked by Maven Central HTTP 429**.  
When `:app:testDebugUnitTest` executes Robolectric tests in this container, Robolectric attempts to download `https://repo1.maven.org/maven2/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7/android-all-instrumented-16-robolectric-13921718-i7.jar`, and Maven Central returns `java.io.IOException: Server returned HTTP response code: 429`. No pre-cached `android-all-instrumented*.jar` files exist in the container. On a standard developer workstation without Maven Central rate-limiting, `gradle :app:testDebugUnitTest` runs the Robolectric suite normally.

---

## 4. Physical Device Verification Checklist (Android 10–16 / Samsung Galaxy M53 5G / One UI)

Because no Android Emulator or ADB is available inside the cloud build container, verify the following journeys directly on your Android device after installing the APK:

1. **Launcher & First Launch**: Confirm custom QuickPDF adaptive icon appears, Home screen loads with zero login/account prompt, and `Downloads/` destination is pre-selected with `A4 Portrait` + `Instant Save` + `Official Document Protection ON`.
2. **Method A (Direct PDF Share)**: Share a local PDF from Files / Gmail / WhatsApp to `QuickPDF – Save as PDF` → verify Instant Save writes to Downloads, shows notification with Open/Share, and returns immediately to the previous app.
3. **Method B (Direct HTTPS PDF URL)**: Share a public `https://.../sample.pdf` URL from Chrome → verify direct download, PDF validation, and saving.
4. **Method B Security & Honest Failure**: Share an authenticated portal URL or Chrome `blob:` page → verify QuickPDF refuses to save a login HTML page as a fake PDF and offers **Use Virtual PDF Printer** and **Open in QuickPDF Browser**.
5. **Method F (Virtual PDF Printer in Chrome)**: Enable `QuickPDF – Save to Downloads` in Android Settings → Printing. In Chrome, open any authenticated/receipt page → Menu → Share → Print → select **QuickPDF – Save to Downloads** → confirm **A4** is pre-selected by default → tap Save/Print → verify PDF lands directly in Downloads with zero file-picker prompt.
6. **Official Document Protection**: Share a digitally signed Letter-sized PDF → verify QuickPDF preserves original bytes (SHA-256 identical) and displays the protection notice instead of rasterizing.
7. **Operation Modes**: Switch to **Quick Settings** and **Always Ask**, share a document, and verify the bottom sheet applies per-job overrides without breaking saved defaults.
8. **Method H (Images to PDF)**: Open **Images to PDF**, select 3+ images via Android Photo Picker (verify zero storage permission prompt), reorder pages, and verify multi-page A4 PDF output.
9. **History, Preview & Cleanup**: Open **History**, search/filter/sort, preview a saved PDF in-app, rename an entry, and delete an entry with confirmation.
