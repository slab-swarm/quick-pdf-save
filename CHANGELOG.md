# Changelog

All notable changes to **QuickPDF – One-Tap PDF Downloader & Converter** are documented in this file.

## [1.0.0] - 2026-12-05

### Added
- **Android Sharesheet Target (`QuickPDF – Save as PDF`)** supporting `ACTION_SEND`, `ACTION_SEND_MULTIPLE`, and `ACTION_VIEW` for PDFs, HTTPS URLs, HTML files, images, and text.
- **Hybrid Document Acquisition Engine**:
  - Method A: Direct PDF stream staging (`content://`, `EXTRA_STREAM`, `ClipData`) before temporary URI grants expire.
  - Method B: Bounded HTTPS direct downloader (OkHttp) with strict TLS, SSRF private-IP/CGNAT/IPv6 blocking, manual redirect loop protection, HTTPS-to-HTTP downgrade blocking, and RFC 5987 `Content-Disposition` filename decoding.
  - Method C: Accessible HTML webpage-to-PDF conversion with HTML sanitization, login/CAPTCHA/error-page detection, and multi-page selectable Unicode text rendering.
  - Method D: Shared HTML, plain text, `data:` URLs, and single/multiple image conversion.
  - Method E: Hardened optional in-app WebView Document Browser with isolated session notice, one-shot origin-checked `blob:` capture bridge, Save PDF, System Print, and Clear Session Data.
  - Method F: Official Android `PrintService` (`QuickPDF – Save to Downloads`) advertising A4 Portrait default capabilities and publishing directly to Downloads without extra file-picker dialogs.
  - Method H: Zero-permission Android Photo Picker (`PickMultipleVisualMedia`) Images-to-PDF combiner with page reordering.
- **Official Document Protection**: Automatic byte-for-byte preservation + SHA-256 verification for digitally signed, encrypted, interactive-form, annotated/hyperlinked, and already-matching PDFs.
- **PDF Transformation & Validation Engine**: Aspect-ratio-preserving page geometry (A4, A3, A5, Letter, Legal, Tabloid, Custom mm/cm/in), margins, scaling modes, grayscale/high-contrast modes, page range filtering, header/EOF/page-count/SHA-256 validation.
- **Storage & Naming**: Atomic `MediaStore.Downloads` (`IS_PENDING`) writing, optional `Download/QuickPDF/` subfolder, optional SAF custom folder, 6-level filename priority, automatic PII stripping (Aadhaar, PAN, phone numbers), and non-destructive duplicate numbering (`Keep both` default).
- **Four Operation Modes**: Instant Save (default), Quick Settings bottom sheet, Always Ask, and Original Document.
- **UI & Local Persistence**: Material 3 Compose UI with custom adaptive launcher icon, Room download history (search, filter, sort, rename, delete, file-existence refresh), DataStore settings, preset JSON import/export, built-in `PdfRenderer` previewer, and privacy-aware notifications with Open/Share/Cancel actions.
- **APK Size Optimization**: Replaced 44 MB `material-icons-extended` dependency with lightweight native `QuickPdfIcons` vectors and removed all unused dependencies (Firebase, AI, Retrofit, Moshi), reducing debug APK size from 59 MB to 28.1 MB.

### Intentionally Excluded
- **Method G (Accessibility Service Automation)**: Excluded due to Android 14–16 / Samsung One UI Restricted Settings barriers, Play Store Accessibility policy restrictions, and UI fragility across Chrome updates.
- **Cloud/AI/Analytics Services**: Zero Firebase, zero Gemini/AI APIs, zero telemetry, zero ads, and zero external accounts.
