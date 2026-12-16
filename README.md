<h1><img src="docs/logo.png" alt="Defakto" width="42" align="top" /> Defakto</h1>

[![AI Assisted](https://www.aihonestybadge.com/badges/ai-assisted-large.svg)](https://www.aihonestybadge.com)

🇬🇧 English | [🇨🇿 Čeština](README.cs.md)

Defakto is a native Android app for creating and tracking invoices and jobs. It is offline-first with no telemetry, and optionally syncs/backs up to a Google Drive folder you choose.

## Installation

Download the latest `.apk` from [GitHub Releases](https://github.com/MP3Martin/Defakto/releases/latest) and install it on Android 8.0+, or build from source (see below).

Google Drive sync uses your own Google Cloud Android OAuth Client ID; the in-app setup wizard guides you through creating one in a few minutes.

## Features

- **Invoices & jobs:** Sequential invoice numbering (`20260001`, configurable mask) alongside separate `JOB-001` work orders that can be promoted to invoices anytime.
- **Czech A4 PDF invoices:** Native PDF generation with QR Platba, supporting both VAT payers and non-VAT payers.
- **Google Drive sync & restore:** Automatic backup to your chosen Drive folder and one-tap restore on a new phone.
- **ARES & IBAN:** Automatic client lookup by IČO via ARES and Czech IBAN calculation from account numbers.
- **Tax & threshold tracking:** Revenue, configurable flat-rate or custom expense calculations, tax/insurance estimates, statutory limit bars, and filing reminders.
- **Languages & themes:** Czech and English UI, with system, light, and dark themes.

```text
<Selected Folder Root>/
├── defakto.db
├── Invoices/
│   ├── 2026-12-15_20260001_Client-Name/
│   │   ├── 20260001.pdf
│   │   └── attachment.jpg
│   └── 2026-12-18_JOB-001_Client-Name/
└── ... (your own folders/files, untouched)
```

<p>
  <img src="docs/screenshot-light.png" alt="Main screen in light mode" width="276" />
  <img src="docs/screenshot-dark.png" alt="Main screen in dark mode" width="276" />
  <img src="docs/screenshot-documents-light.png" alt="Documents screen in light mode" width="276" />
</p>

## Tech Stack & Build

Kotlin, Jetpack Compose, Material 3, Room/SQLite, Google Drive REST API, ARES API, ZXing.

Requires JDK 17 and Android SDK 35.

```bash
./gradlew testDebugUnitTest assembleDebug
```
