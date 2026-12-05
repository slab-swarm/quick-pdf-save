# QuickPDF Capability Matrix & Verification Ledger

This document classifies every document acquisition method (Methods A–H) and major feature using honest, verifiable engineering statuses.

**Environment Context:** Built and compiled on Linux with Android Gradle Plugin `9.1.1`, Kotlin `2.4.21`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 29`. No live Android Emulator, Chrome instance, or physical Samsung One UI device is directly accessible to the build agent; all runtime Android-framework flows must therefore be classified as **Implemented and compile verified / runtime unverified** until tested on an Android device.

---

## Status Legend

- **Implemented and verified in runtime tests** — Code compiled and behavior verified via executed automated JVM unit tests.
- **Implemented and compile verified / runtime unverified** — Full production Android implementation written and compiled with zero errors/warnings, pending on-device Android 10–16 / Chrome / Samsung One UI verification.
- **Intentionally excluded for security/reliability reasons** — Evaluated against Android 14–16 / One UI platform constraints and intentionally omitted.

---

## Document Acquisition Methods (A–H)

| Method | Mechanism | Status | Notes & Android Platform Reality |
| :--- | :--- | :--- | :--- |
| **Method A** | Direct PDF Stream (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`, `ACTION_VIEW` with `content://` / `EXTRA_STREAM` / `ClipData`) | **Implemented and compile verified / runtime unverified** | Immediately stages stream into app cache before temporary URI read permissions expire; passes through `OfficialDocumentProtection` and `PdfValidationEngine`. |
| **Method B** | Direct HTTPS PDF URL (`SecureDownloadHandler` via OkHttp) | **Implemented and compile verified / runtime unverified** (SSRF/host blocking **verified in runtime tests**) | Strict HTTPS-only, manual redirect loop & downgrade protection, 60 MB streaming cap, RFC 5987 `Content-Disposition` parsing, login/CAPTCHA/error HTML rejection. Cannot access Chrome's private session cookies. |
| **Method C** | Accessible Public HTML Webpage → Multi-Page PDF (`HtmlConversionEngine`) | **Implemented and compile verified / runtime unverified** (HTML sanitizer & login/CAPTCHA/error classification **verified in runtime tests**) | Strips `<script>`, `<iframe>`, inline handlers, `javascript:` URIs; rejects login/CAPTCHA/error pages honestly; generates multi-page selectable Unicode PDFs via `PdfDocument`. |
| **Method D** | Shared HTML Files, Plain Text, `data:` URLs, Single/Multiple Images | **Implemented and compile verified / runtime unverified** | Handles `text/html`, `text/plain`, `data:` base64 payloads, and `image/*` shares into validated A4 PDFs. |
| **Method E** | Optional In-App Document Browser (`DocumentBrowserScreen`, Hardened WebView) | **Implemented and compile verified / runtime unverified** | Isolated WebView with explicit session notice, Safe Browsing, `file://`/`content://` disabled, one-shot UUID-authenticated origin-checked `blob:` bridge, Save PDF, System Print, and Clear Session Data. |
| **Method F** | Official Android Virtual PDF Printer (`QuickPdfPrintService`) | **Implemented and compile verified / runtime unverified** | Real `android.printservice.PrintService` (`QuickPDF – Save to Downloads`) advertising A4 Portrait 300 DPI default capabilities and saving printed PDFs directly to Downloads with zero extra file-picker dialog. Primary reliable path for authenticated or `blob:` Chrome documents. |
| **Method G** | Guided Accessibility Service Automation | **Intentionally excluded for security/reliability reasons** | Android 14–16 and Samsung One UI enforce Restricted Settings blocking sideloaded Accessibility Services; Play Policy prohibits non-accessibility UI automation; Chrome print UI trees change frequently. Replaced by Method F (`PrintService`) + Method E. |
| **Method H** | Images-to-PDF Combiner (`ImagesToPdfScreen` + `ImageToPdfEngine`) | **Implemented and compile verified / runtime unverified** | Uses zero-permission Android Photo Picker (`PickMultipleVisualMedia`), supports reordering pages, EXIF rotation handling, and aspect-preserving A4 layout. |

---

## Core Engine & Feature Verification Status

| Component / Feature | Status | Verification Evidence |
| :--- | :--- | :--- |
| **Official Document Protection** (signed, encrypted, AcroForm/XFA, annotations/links, matching A4, Mode 4) | **Implemented and verified in runtime tests** | Verified in `QuickPdfEngineUnitTest` against synthetic signed, encrypted, matching A4, A3, and grayscale scenarios. |
| **PDF Structural & Integrity Validation** (`%PDF-`, `%%EOF`, page count, SHA-256 match/mismatch, truncated, fake HTML, 0-byte) | **Implemented and verified in runtime tests** | Verified in `QuickPdfEngineUnitTest` (`synthetic PDF fixture validation...`). Native `PdfRenderer` visual blank-page sampling is compile-verified and pending device test. |
| **Aspect-Preserving Page Geometry & Custom Units** (A4/A3/A5/Letter/Legal/Tabloid, mm/cm/in, overflow detection, page range parsing) | **Implemented and verified in runtime tests** | Verified in `QuickPdfEngineUnitTest` (caught and fixed a real pre-conversion custom-dimension clamping bug). |
| **6-Level Filename Generation, RFC 5987, PII Stripping, Path Traversal & Duplicate Numbering** | **Implemented and verified in runtime tests** | Verified in `QuickPdfEngineUnitTest` (Aadhaar/PAN/phone stripping, `../` & `.pdf.exe` neutralization, `Application (2).pdf`). |
| **SSRF & Private Network Host Blocking** (`localhost`, RFC1918, `169.254.x.x`, CGNAT, `::1`, `fc00::/7`) | **Implemented and verified in runtime tests** | Verified in `QuickPdfEngineUnitTest`. |
| **HTML XSS/Script Sanitization & Login/CAPTCHA/Error Detection** | **Implemented and verified in runtime tests** | Verified in `QuickPdfEngineUnitTest`. |
| **Atomic `MediaStore.Downloads` (`IS_PENDING`) & SAF Custom Folder** | **Implemented and compile verified / runtime unverified** | Requires live Android MediaStore / SAF provider on device. |
| **Four Operation Modes** (Instant Save, Quick Settings, Always Ask, Original Document) | **Implemented and compile verified / runtime unverified** | Full state machine and Compose UI compiled cleanly; pending device UI interaction check. |
| **Notifications** (Channels, lock-screen privacy, Open/Share/Cancel actions) | **Implemented and compile verified / runtime unverified** | Uses non-exported `QuickPdfActionReceiver` and `FileProvider`; pending Android 13–16 notification runtime test. |
| **Local Room History, DataStore Settings & JSON Preset Import/Export** | **Implemented and compile verified / runtime unverified** | KSP Room codegen and DataStore preferences compiled cleanly; pending device persistence test. |
| **Built-In `PdfRenderer` Previewer** | **Implemented and compile verified / runtime unverified** | Pending device test with real rendered pages. |
| **Custom Adaptive Launcher Icon & Local Bundled Fonts** | **Implemented and compile verified / runtime unverified** | Adaptive XML + 5-density PNG fallbacks + local `Plus Jakarta Sans` & `JetBrains Mono` `.ttf` bundled in APK. |
