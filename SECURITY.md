# QuickPDF Security Architecture

QuickPDF handles untrusted URLs, untrusted HTML/PDF inputs, and sensitive official documents. Every boundary is hardened defensively.

## 1. Network & Download Hardening (`SecureDownloadHandler`)

- **HTTPS Only**: `android:usesCleartextTraffic="false"` in `AndroidManifest.xml` and `res/xml/network_security_config.xml` block cleartext HTTP globally. `SecureDownloadHandler` additionally rejects `http://`, `file://`, `javascript:`, `content://`, and `blob:` schemes on network fetches.
- **Strict TLS**: Uses Android system trust anchors with no custom trust-all `TrustManager` and no hostname verifier bypasses.
- **SSRF Protection**: Resolves target hostnames before connecting and blocks:
  - `localhost`, `*.local`, `*.internal`
  - Loopback (`127.0.0.0/8`, `::1`)
  - RFC 1918 private networks (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`)
  - Link-local & cloud metadata (`169.254.0.0/16`, `fe80::/10`)
  - Carrier-Grade NAT (`100.64.0.0/10`)
  - IPv6 Unique Local Addresses (`fc00::/7`) and multicast addresses
- **Manual Redirect Control**: Automatic redirects are disabled in OkHttp (`followRedirects(false)`, `followSslRedirects(false)`). Redirects are followed manually up to a maximum of 6 hops with cycle detection and strict HTTPS-to-HTTP downgrade rejection.
- **Bounded Streaming**: Hard download cap (60 MB default) enforced both on declared `Content-Length` and during streaming reads to prevent OOM or disk exhaustion.

## 2. File & Filename Security (`FilenameGenerator`, `TemporaryFileManager`, `PdfValidationEngine`)

- **Content Verification**: Never trusts `.pdf` extensions or server `Content-Type` headers alone. Inspects magic bytes (`%PDF-`, PNG, JPEG, WebP, HTML) and rejects login pages, CAPTCHA gates, error pages, zero-byte files, and truncated files missing `%%EOF`.
- **Path Traversal & Double-Extension Neutralization**: Strips `../`, `/`, `\`, control characters, reserved filesystem characters, and dangerous double extensions (e.g., `.pdf.exe`) before writing.
- **Atomic Writes**: Uses `MediaStore.Downloads` with `IS_PENDING = 1` until writing and validation succeed, ensuring partial or corrupted files are never exposed in Downloads.
- **Scoped File Sharing**: Uses a dedicated `FileProvider` restricted to `file_paths.xml` paths with temporary `FLAG_GRANT_READ_URI_PERMISSION`. Exported broadcast receivers are avoided (`QuickPdfActionReceiver` is `android:exported="false"`).

## 3. Official Document Integrity (`OfficialDocumentProtection`, `PdfMetadataReader`)

- **Byte-for-Byte Preservation**: Digitally signed PDFs (`/ByteRange`, `/Type /Sig`, `/SubFilter /adbe.pkcs7`, `/ETSI.CAdES`, `/DocMDP`, `/SigFlags`), encrypted PDFs (`/Encrypt`), interactive forms (`/AcroForm`, `/XFA`), annotated/hyperlinked PDFs, and PDFs already matching the requested geometry are copied without re-rendering so cryptographic signatures remain valid.
- **SHA-256 Verification**: Every preserved PDF's SHA-256 digest is verified against the staged source file prior to publication; any mismatch aborts publication.

## 4. HTML & Optional WebView Isolation (`HtmlConversionEngine`, `DocumentBrowserScreen`)

- **HTML Sanitization**: Strips `<script>`, `<iframe>`, `<object>`, `<embed>`, `<applet>`, inline `on*=` event handlers, and `javascript:`/`vbscript:` URIs before local HTML rendering.
- **Hardened WebView**:
  - `allowFileAccess = false`, `allowContentAccess = false`, `allowFileAccessFromFileURLs = false`, `allowUniversalAccessFromFileURLs = false`
  - Safe Browsing enabled (`safeBrowsingEnabled = true` on API 26+)
  - Strict scheme allowlist (`https://` only for external navigation; `blob:` handled via origin-checked one-shot token bridge)
  - One-shot `blob:` capture bridge requires a freshly generated per-request nonce (`UUID`), validates page origin, and enforces payload size caps
  - Dedicated **Clear Session Data** control wipes cookies, WebStorage, and WebView cache on demand.
