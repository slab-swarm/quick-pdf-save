# Installation Guide (Android 10–16 & Samsung One UI)

## 1. Obtaining the APK

No GitHub account or Android Studio installation is required to obtain the compiled APK from Google AI Studio:

1. In the Google AI Studio project menu (top-right settings / export menu), select **Export APK** (or **Download ZIP** if you prefer to compile locally using `BUILD_INSTRUCTIONS.md`).
2. Transfer `app-debug.apk` (or your signed release APK) to your Android phone via USB cable, Quick Share, Nearby Share, or direct browser download.

> **Note on APK Integrity:** For the debug APK verified in this workspace (`app/build/outputs/apk/debug/app-debug.apk`), the size is **28.07 MB** (`29,437,170` bytes) and the SHA-256 checksum is:
> `6358f15fa61019692ee3acc37496c9f07d5115cec9998ed6658158aa8543d64f`

---

## 2. Installing on Android / Samsung Galaxy (One UI)

1. Tap the downloaded APK file in **My Files** (Samsung) or **Files** (Google).
2. If prompted, tap **Settings** and enable **Allow from this source** for your file manager.
3. Tap **Install** and then **Open**.
4. *(Optional, Android 13+)* Grant **Notifications** permission when prompted so QuickPDF can show completion notifications with one-tap **Open** and **Share** buttons.

---

## 3. Recommended 1-Time Setup: Enable Virtual PDF Printer (For Authenticated Chrome Pages)

To save logged-in portals, application receipts, or Chrome `blob:` PDFs directly into Downloads with **A4 Portrait** pre-selected:

1. Open **QuickPDF** → tap **Virtual Printer** (or open Android **Settings → Connections → More connection settings → Printing** on Samsung One UI, or **Settings → Connected devices → Connection preferences → Printing** on Pixel/stock Android).
2. Tap **QuickPDF – Save to Downloads** and toggle it **ON**.
3. Now, whenever you open a protected page in Chrome, tap **Menu (⋮) → Share → Print → select QuickPDF – Save to Downloads** and tap **Print/Save**. Your PDF saves directly to Downloads with zero extra file-picker prompt.

---

## 4. Using One-Tap Sharesheet Saving

1. From Chrome, Files, WhatsApp, Gmail, or any app, tap **Share**.
2. Select **QuickPDF – Save as PDF** (you can pin it to the top of your Android Sharesheet for one-tap access).
3. In default **Instant Save** mode, QuickPDF saves your PDF directly to Downloads and returns you to your previous app automatically.
