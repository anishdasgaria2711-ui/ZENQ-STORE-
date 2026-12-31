<div align="center">

<img src="docs/assets/zenq-store-banner.jpg" alt="ZENQ STORE — Open-Source Android App Store" width="100%" />

<br /><br />

<img src="app/src/main/res/drawable/zenq_icon_fg_1798626827065.jpg" width="80" alt="ZENQ STORE Logo" />

# ZENQ STORE

<p align="center">
  <b>The modern open-source Android app store that delivers apps directly from their source repositories.</b>
</p>

<p align="center">
  Discover, verify, download, and update open-source Android apps straight from<br />
  <strong>GitHub</strong>, <strong>GitLab</strong>, and <strong>Codeberg</strong> — with live ABI matching, SHA-256 verification, and resumable downloads.
</p>

<br />

<!-- PRIMARY CALL TO ACTION: SINGLE PROMINENT DOWNLOAD BUTTON -->
<p align="center">
  <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk">
    <img src="docs/assets/download-apk-button.svg" width="380" alt="Download Latest APK" />
  </a>
</p>

<!-- SECONDARY CALL TO ACTION: VERSION HISTORY -->
<p align="center">
  <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases">
    <img src="docs/assets/version-history-button.svg" width="320" alt="Browse All Release History" />
  </a>
</p>

<br />

<!-- CLEAN STATUS BADGES -->
<p align="center">
  <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/actions/workflows/android-build.yml">
    <img src="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/actions/workflows/android-build.yml/badge.svg?branch=main" alt="CI &amp; Build Status" />
  </a>
  &nbsp;
  <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest">
    <img src="https://img.shields.io/github/v/release/anishdasgaria2711-ui/ZENQ-STORE-?style=flat&label=Latest%20Version&color=6366F1" alt="Latest Version" />
  </a>
  &nbsp;
  <img src="https://img.shields.io/badge/Platform-Android%207.0%2B-3DDC84?style=flat&logo=android&logoColor=white" alt="Android 7.0+" />
  &nbsp;
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPL--3.0-F59E0B?style=flat" alt="GPL-3.0 License" />
  </a>
</p>

</div>

---

## ⚡ Quick Download & Version Options

| Option | Link | Details |
| :--- | :--- | :--- |
| **Latest Release (Recommended)** | **[Download `Zenq-Store-latest.apk`](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk)** | Always downloads the newest signed, production-ready build. |
| **All Versions & History** | **[Browse All Releases](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases)** | Access older versioned archives (`v1.0.18`, etc.), release notes, and changelogs. |
| **Latest Release Notes & Hashes** | **[View Latest Release Details](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest)** | Machine-readable `release-info.json` and official `SHA256SUMS.txt`. |

---

## 📲 3-Step Installation

1. **Download:** Tap the **[Download Latest APK](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk)** button above on your Android device.
2. **Open:** Tap the downloaded file in your browser downloads or file manager.
3. **Install:** If prompted, allow **"Install unknown apps"** for your browser, then tap **Install**.

> **Integrity Guarantee:** Every official release is signed with ZENQ STORE's permanent production release key:  
> `SHA-256: a2309a81c4bdf7b848a557dab70892fbe1818ab0731aa0f46851efcab9c3b896`

---

## ✨ Features

- **🚀 Direct Upstream Delivery:** Fetches app releases straight from official developer repositories across GitHub, GitLab, and Codeberg with automatic mirror failovers.
- **🎯 Precise Device ABI Matching:** Automatically filters and selects the optimal architecture for your device (`arm64-v8a`, `armeabi-v7a`, `x86_64`, or `universal`).
- **📥 Resumable Download Engine:** Fast downloads with live progress, real-time speed calculation, pause, HTTP `Range` (206) resume, and retry capabilities.
- **🔄 Smart Update Center:** Background update checks notify you when new versions are available, with per-app update control and bulk "Update All".
- **🛡️ Sentinel Security Scanner:** Analyzes APKs locally before installation, verifying package metadata, SHA-256 checksums, and signing certificates.
- **🛰️ Orbit Repository Tracker:** Follow any custom GitHub, GitLab, or Codeberg repository outside the curated catalogue, with Obtainium JSON import/export.
- **🧩 Ecosystem Guard:** Detects and links essential open-source companions like MicroG-RE, ReVanced GmsCore, and Shizuku.

---

## 🛠️ Building from Source

```bash
# Clone the repository
git clone https://github.com/anishdasgaria2711-ui/ZENQ-STORE-.git
cd ZENQ-STORE-

# Run unit tests
./gradlew :app:testDebugUnitTest

# Assemble Release APK
./gradlew :app:assembleRelease
```

---

<div align="center">

### Made with ❤️ in India by Anish Das

**ZENQ STORE** is free and open-source software licensed under the **[GNU General Public License v3.0](LICENSE)**.  
Includes open-source architectural foundations and catalogue processing from **[Orion Store](https://github.com/RookieEnough/Orion-Store)** and **[Orion-Data](https://github.com/RookieEnough/Orion-Data)**.

</div>
