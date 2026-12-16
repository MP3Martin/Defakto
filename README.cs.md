<h1><img src="docs/logo.png" alt="Defakto" width="42" align="top" /> Defakto</h1>

[![AI Assisted](https://www.aihonestybadge.com/badges/ai-assisted-large.svg)](https://www.aihonestybadge.com)

[🇬🇧 English](README.md) | 🇨🇿 Čeština

Defakto je nativní Android aplikace pro tvorbu a sledování faktur a zakázek. Funguje offline, bez telemetrie, a volitelně synchronizuje a zálohuje do složky na Google Disku, kterou si vybereš.

## Instalace

Stáhni nejnovější `.apk` z [GitHub Releases](https://github.com/MP3Martin/Defakto/releases/latest) a nainstaluj ho na Android 8.0+, nebo aplikaci sestav ze zdrojů (níže).

Synchronizace na Google Disk používá tvůj vlastní Android OAuth Client ID z Google Cloud; průvodce nastavením přímo v aplikaci tě provede jeho vytvořením během několika minut.

## Funkce

- **Faktury a zakázky:** Postupné číslování faktur (`20260001`, nastavitelná maska) vedle samostatných zakázek `JOB-001`, které lze kdykoli převést na faktury.
- **České PDF faktury ve formátu A4:** Nativní generování PDF s QR platbou, pro plátce DPH i neplátce DPH.
- **Synchronizace a obnova na Google Disku:** Automatická záloha do vybrané složky na Disku a obnova jedním klepnutím v novém telefonu.
- **ARES a IBAN:** Automatické vyhledání klienta podle IČO přes ARES a výpočet českého IBAN z čísla účtu.
- **Sledování daní a limitů:** Příjmy, nastavitelný paušál nebo vlastní výdaje, odhady daní a pojistného, ukazatele zákonných limitů a připomínky k podání.
- **Jazyky a vzhled:** České a anglické rozhraní, se systémovým, světlým a tmavým vzhledem.

```text
<Vybraná kořenová složka>/
├── defakto.db
├── Invoices/
│   ├── 2026-12-15_20260001_Client-Name/
│   │   ├── 20260001.pdf
│   │   └── attachment.jpg
│   └── 2026-12-18_JOB-001_Client-Name/
└── ... (tvoje vlastní složky/soubory, aplikace na ně nesahá)
```

<p>
  <img src="docs/screenshot-light.png" alt="Hlavní obrazovka ve světlém režimu" width="276" />
  <img src="docs/screenshot-dark.png" alt="Hlavní obrazovka v tmavém režimu" width="276" />
  <img src="docs/screenshot-documents-light.png" alt="Doklady ve světlém režimu" width="276" />
</p>

## Technologie a sestavení

Kotlin, Jetpack Compose, Material 3, Room/SQLite, Google Drive REST API, ARES API, ZXing.

Vyžaduje JDK 17 a Android SDK 35.

```bash
./gradlew testDebugUnitTest assembleDebug
```
