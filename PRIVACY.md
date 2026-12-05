# QuickPDF Privacy Policy

**Effective Date:** December 5, 2026  
**Application:** QuickPDF – One-Tap PDF Downloader & Converter (`com.quickpdf.android`)

## Core Privacy Guarantee

QuickPDF is designed to handle sensitive personal and official documents (exam admit cards, government application forms, bank receipts, certificates, and IDs) **100% locally on your Android device**.

1. **Zero Data Collection**: QuickPDF collects **no** personal information, analytics, crash telemetry, advertising IDs, usage metrics, or device identifiers.
2. **Zero Cloud Uploads**: Your PDFs, images, text, filenames, history, and settings are **never** uploaded to any external server, cloud storage, or third-party AI service.
3. **Zero Accounts or Tracking SDKs**: QuickPDF includes **no** Firebase, Firestore, Google Analytics, Crashlytics, AdMob, or third-party tracking libraries.
4. **Cloud Backup Disabled**: `android:allowBackup="false"` and strict `data_extraction_rules.xml` prevent sensitive local download history or staged files from being synced automatically to cloud backups.

## Local Storage & Temporary Files

- **Saved PDFs**: Stored exclusively in the folder you select (`Downloads/`, `Downloads/QuickPDF/`, or a user-chosen SAF directory).
- **Temporary Staging**: Incoming shared streams and conversion intermediates are written to app-private cache storage (`cacheDir/staging/`) and deleted automatically upon completion, cancellation, error, or next app startup.
- **Download History**: Stored strictly in a local on-device Room SQLite database. You can delete individual items or clear all history at any time.

## Sensitive Document Protections

- **Automatic PII Filename Stripping**: QuickPDF automatically strips common sensitive numeric/ID patterns (such as 12-digit Aadhaar-like numbers, 10-character PAN-like codes, and 10-digit phone numbers) from auto-generated webpage/text filenames.
- **Lock-Screen Notification Privacy**: Notification channels default to `VISIBILITY_PRIVATE` and mask exact filenames on the lock screen by default (configurable in Settings).
- **Optional In-App Browser Isolation**: If you choose to sign into a portal using QuickPDF's optional Document Browser, session cookies stay strictly inside Android's local WebView cookie store and can be wiped at any time via **Clear Session Data**.

## Permissions Used

| Permission | Purpose |
| :--- | :--- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Used **only** when you share an HTTPS document URL for direct download or explicitly open a URL in QuickPDF's optional Document Browser. |
| `POST_NOTIFICATIONS` (optional, Android 13+) | Displays save progress and completion notifications with Open/Share/Cancel actions. |
| Android Photo Picker (`PickMultipleVisualMedia`) | Zero-permission system picker used for Images-to-PDF; QuickPDF never requests broad storage or media permissions (`MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`). |
