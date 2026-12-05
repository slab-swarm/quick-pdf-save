# QuickPDF – One-Tap PDF Downloader & Converter

**Version:** 1.0.0 (`com.quickpdf.android`)  
**Platform:** Android 10+ (`minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`)  
**Architecture:** 100% local, privacy-focused, free, open-source Kotlin + Jetpack Compose + Material 3

QuickPDF eliminates the repetitive multi-step Android Chrome print/save workflow (Print → Wait → Select Save as PDF → Expand Paper Size → Change Letter to A4 → Save → Navigate Folder → Rename → Confirm) and saves PDFs directly to your device's Downloads folder with A4 Portrait defaults and automatic **Official Document Protection**.

---

## Key Capabilities

- **One-Tap Android Sharesheet Integration (`QuickPDF – Save as PDF`)**: Accepts direct PDF streams (`ACTION_SEND`, `ACTION_SEND_MULTIPLE`, `ACTION_VIEW`), direct HTTPS PDF URLs, accessible HTML webpages, shared images, and plain text.
- **Official Android Virtual PDF Printer (`QuickPDF – Save to Downloads`)**: Real `PrintService` advertising A4 Portrait as the default paper size so authenticated, JavaScript-rendered, or Chrome `blob:` documents can be printed directly to Downloads without an extra file-picker dialog.
- **Official Document Protection (ON by default)**: Detects digitally signed PDFs (`/ByteRange`, `/Type /Sig`, `/SubFilter`, `/DocMDP`, `/SigFlags`), encrypted/password-protected PDFs, interactive forms (`/AcroForm`, `/XFA`), annotations/hyperlinks, and already-matching A4 PDFs, preserving them **byte-for-byte** with SHA-256 verification.
- **Four Operation Modes**:
  1. **Instant Save (Default)**: Zero dashboard flash; saves immediately with your defaults and returns you to your previous app.
  2. **Quick Settings**: Compact Material 3 bottom sheet for one-tap overrides (paper size, orientation, margins, scaling, quality, destination, filename).
  3. **Always Ask**: Shows only the specific parameters you checkmarked in Settings.
  4. **Original Document**: Always saves incoming PDFs byte-for-byte with SHA-256 verification.
- **Optional In-App Document Browser**: Hardened, isolated WebView with one-shot origin-checked `blob:` capture bridge, explicit session-cookie warning, Save PDF, System Print, and Clear Session Data.
- **Images-to-PDF Combiner**: Zero-permission Android Photo Picker (`PickMultipleVisualMedia`) with page reordering, EXIF orientation correction, and A4 aspect-preserving layout.
- **Built-In PDF Preview & Local Download History**: Room-backed history with search, sort, filter, live file availability checking, rename, delete (with confirmation), and DataStore preferences with non-sensitive JSON preset export/import.

---

## Privacy & Offline Architecture

- **Zero accounts, zero login, zero ads, zero telemetry, zero analytics.**
- **Zero Firebase, zero Firestore, zero Gemini/LLM APIs, zero external API keys, zero cloud uploads.**
- Network access (`INTERNET`, `ACCESS_NETWORK_STATE`) is used strictly when downloading a user-shared HTTPS document URL or browsing inside the optional Document Browser.
- Temporary staging files are deleted automatically after completion, cancellation, or failure, and swept on startup.

---

## Documentation Index

- [`CAPABILITY_MATRIX.md`](CAPABILITY_MATRIX.md) — Honest classification of every document acquisition method (A–H) and feature verification status.
- [`PRIVACY.md`](PRIVACY.md) — Local-only privacy policy, lock-screen notification protection, and PII filename stripping.
- [`SECURITY.md`](SECURITY.md) — Threat model, TLS/SSRF hardening, HTML sanitization, WebView isolation, and cryptographic integrity checks.
- [`TEST_REPORT.md`](TEST_REPORT.md) — Automated unit test results, Robolectric environment notes, and physical-device verification checklist.
- [`BUILD_INSTRUCTIONS.md`](BUILD_INSTRUCTIONS.md) — How to compile and verify QuickPDF locally with Gradle.
- [`INSTALLATION.md`](INSTALLATION.md) — How to obtain and install the APK on Android 10–16 devices (including Samsung One UI).
- [`CHANGELOG.md`](CHANGELOG.md) — Release history.
- [`DEVELOPMENT_STATUS.md`](DEVELOPMENT_STATUS.md) — Current implementation and verification ledger.
- [`LICENSE`](LICENSE) — MIT License.
