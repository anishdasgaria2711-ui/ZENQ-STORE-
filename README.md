<div align="center">

<img src="docs/assets/zenq-store-banner.jpg" alt="ZENQ STORE — Open-Source Android App Store" width="100%" />

<br /><br />

<img src="app/src/main/res/drawable/zenq_icon_fg_1798626827065.jpg" width="84" alt="ZENQ STORE Icon" />

<h1>ZENQ STORE</h1>

<p><strong>An open-source Android app store that delivers apps directly from their source repositories.</strong></p>

<p>
  Discover, verify, download, install, and update open-source Android apps straight from
  <strong>GitHub</strong>, <strong>GitLab</strong>, and <strong>Codeberg</strong> —
  with live ABI matching, SHA-256 checksum verification, resumable downloads,
  Sentinel APK inspection, and Orbit repository tracking.
</p>

<p>
  <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk">
    <img src="https://img.shields.io/badge/DOWNLOAD%20LATEST%20APK-Zenq--Store--latest.apk-6366F1?style=for-the-badge&logo=android&logoColor=white" alt="Download Latest APK" />
  </a>
  &nbsp;
  <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases">
    <img src="https://img.shields.io/badge/ALL%20RELEASES-HISTORY-1E293B?style=for-the-badge&logo=github&logoColor=white" alt="All Releases" />
  </a>
</p>

<p>
  <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/actions/workflows/android-build.yml">
    <img src="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/actions/workflows/android-build.yml/badge.svg?branch=main" alt="Android CI & Release Build" />
  </a>
  <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest">
    <img src="https://img.shields.io/github/v/release/anishdasgaria2711-ui/ZENQ-STORE-?style=flat-square&label=Latest%20Release&color=10B981" alt="Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024--37)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 7.0+ (API 24-37)" />
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.4" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPL--3.0-F59E0B?style=flat-square" alt="GPL-3.0 License" />
  </a>
</p>

<p>
  <a href="#download">Download</a> &bull;
  <a href="#features">Features</a> &bull;
  <a href="#installation">Installation</a> &bull;
  <a href="#updating">Updating</a> &bull;
  <a href="#requirements">Requirements</a> &bull;
  <a href="#building-from-source">Build</a> &bull;
  <a href="#contributing">Contributing</a> &bull;
  <a href="#license">License</a>
</p>

</div>

---

## Download

| Release Channel | Link | Notes |
| :--- | :--- | :--- |
| **Latest Stable APK** | **[Download `Zenq-Store-latest.apk`](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk)** | Always resolves to the newest passing, release-signed build published from `main`. |
| **Latest Release Notes** | [View Latest Release & Checksums](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest) | Includes version name, monotonic `versionCode`, commit SHA, release date, file size, and SHA-256 checksum. |
| **Release History** | [Browse All Releases](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases) | Historical versioned releases (`v1.0.x`) are preserved alongside their own checksums. |

> **First-time CI note:** The `Zenq-Store-latest.apk` download link goes live automatically once the [`Android CI & Release Build`](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/actions/workflows/android-build.yml) workflow completes a successful signed release run on `main` (see [Release Signing & Automation](#release-signing--automation)).

---

## Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>Live Open-Source Catalogue</h3>
      <p>Syncs curated <code>Orion-Data</code> app listings, star counts, categories, spotlights, and release notes with automatic mirror failover across GitHub, GitLab, Codeberg, and jsDelivr.</p>
    </td>
    <td width="50%" valign="top">
      <h3>Upstream Release Resolution</h3>
      <p>Queries upstream releases directly, filters out source archives and checksum files, selects the right ABI (<code>arm64-v8a</code>, <code>armeabi-v7a</code>, <code>x86_64</code>, or <code>universal</code>), and verifies SHA-256 digests when published.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Resumable Download Engine</h3>
      <p>Downloads APKs with live byte progress and transfer speeds, instant Pause, HTTP <code>Range</code> (206) Resume, clean Cancel removal, retry handling for transient errors, and foreground notifications.</p>
    </td>
    <td width="50%" valign="top">
      <h3>Reliable APK Installer</h3>
      <p>Validates package metadata directly from the downloaded APK, filters split APK bundles to match your device ABI, displays live copy &amp; OS install progress, launches foreground confirmation prompts, and offers a system installer fallback.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Update Centre</h3>
      <p>Tracks installed apps matched against the catalogue, runs scheduled background update checks via <code>WorkManager</code>, notifies when updates are available, and provides per-app <strong>Update</strong> / <strong>Ignore</strong> plus <strong>Update All</strong> controls.</p>
    </td>
    <td width="50%" valign="top">
      <h3>Sentinel Security Scanner</h3>
      <p>Inspects downloaded APKs locally for SHA-256/SHA-1 hashes, signing certificates, manifest permissions, and risk indicators — with optional VirusTotal v3 lookups using your own API key entered inside Settings.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Orbit Repository Tracker</h3>
      <p>Follow custom GitHub, GitLab, and Codeberg repositories outside the main catalogue, with support for Obtainium JSON import and export.</p>
    </td>
    <td width="50%" valign="top">
      <h3>Ecosystem &amp; Companion Guard</h3>
      <p>Detects required companions like <strong>MicroG-RE</strong>, <strong>ReVanced GmsCore</strong>, and <strong>Shizuku</strong>, includes curated Shizuku &amp; Magisk module directories, and offers an optional Firebase AI Logic discovery assistant.</p>
    </td>
  </tr>
</table>

---

## Installation

1. Download **[`Zenq-Store-latest.apk`](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk)** on your Android device.
2. Open the downloaded file from your browser or file manager.
3. If Android asks for permission, enable **Install unknown apps** for your browser or file manager.
4. Tap **Install** and launch **ZENQ STORE**.
5. When installing apps from inside ZENQ STORE for the first time, grant **Install unknown apps** permission to ZENQ STORE when prompted.

> **Verify integrity (optional):** Compare your downloaded APK against `SHA256SUMS.txt` on the [latest release page](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest):
>
> ```bash
> sha256sum Zenq-Store-latest.apk
> ```

---

## Updating

- **In-app:** ZENQ STORE checks for updates automatically in the background and surfaces them in the **Updates** tab without unexpectedly downloading apps until you choose to update.
- **Manual:** Download the newest **[`Zenq-Store-latest.apk`](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk)** and install it over your existing version.
- **Signature continuity:** All official GitHub Releases are verified with `apksigner` using the configured release keystore (debug-signed APKs are rejected by CI), ensuring smooth in-place updates without signature conflicts.

---

## Requirements

| Specification | Value |
| :--- | :--- |
| **Application ID** | `com.zenq.store` |
| **Minimum Android** | Android 7.0 Nougat (`minSdk 24`) |
| **Compile / Target SDK** | Android 17 (`compileSdk 37.0`, `targetSdk 37`) |
| **Supported ABIs** | `arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal` |
| **Build Toolchain** | JDK 21, Gradle `9.3.1`, AGP `9.1.1`, Kotlin `2.4.21` |
| **UI Stack** | Jetpack Compose (BOM `2026.06.01`), Material 3 |
| **Optional Services** | VirusTotal v3 API (user-supplied key in app Settings); Firebase AI Logic (discovery assistant) |

---

## Architecture & Source Layout

```text
├── .github/workflows/android-build.yml   # Automated CI, tests, APK signing & GitHub Releases
├── docs/assets/zenq-store-banner.jpg     # Repository homepage hero banner
├── app/
│   ├── build.gradle.kts                  # App configuration, dependencies, versioning & signing
│   ├── google-services.json              # Firebase configuration
│   └── src/
│       ├── main/java/com/example/
│       │   ├── MainActivity.kt           # Edge-to-edge host, navigation & install dialogs
│       │   ├── branding/BrandConfig.kt   # Brand constants, repo URLs & mirror configuration
│       │   ├── data/
│       │   │   ├── download/             # DownloadEngine (Range resume, pause/cancel, SHA-256)
│       │   │   ├── local/                # Room database, DAOs & DataStore preferences
│       │   │   ├── network/              # ForgeReleaseResolver & CatalogueRepository
│       │   │   ├── orion/                # OrionCatalogProcessor & search/filter scoring
│       │   │   └── updates/              # UpdateRepository, UpdateChecker, UpdateWorker
│       │   ├── domain/                   # Domain models & VersionUtils (semver & ABI matching)
│       │   ├── platform/                 # AppInstaller, SentinelScanner & InstalledAppsManager
│       │   └── ui/                       # Compose screens, ZenqViewModel, components & themes
│       └── test/java/com/example/        # JVM unit & Robolectric tests
├── gradle/libs.versions.toml             # Centralized version catalog
├── LICENSE                               # GNU General Public License v3.0
└── NOTICE.md                             # Upstream attributions & license notice
```

---

## Building from Source

### Prerequisites

- **JDK 21** (Eclipse Temurin recommended)
- **Android SDK** with `platform-tools`, `platforms;android-37.0`, and `build-tools;37.0.0` (or `36.0.0`)

### Common Commands

```bash
# Run unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Compile Debug & Release Kotlin
./gradlew :app:compileDebugKotlin :app:compileReleaseKotlin

# Assemble Debug APK (uses local debug.keystore)
./gradlew :app:assembleDebug
```

- Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`
- Test report output: `app/build/reports/tests/testDebugUnitTest/index.html`

> **Security:** Never commit `*.jks`, `*.keystore`, `local.properties`, or `.env` files to the repository.

---

## Release Signing & Automation

The [`.github/workflows/android-build.yml`](.github/workflows/android-build.yml) workflow runs automatically on:

- **Push to `main`** and **`v*` tags** — compiles, tests, builds a verified release-signed APK, publishes a preserved versioned release (`v<version>`), and updates the rolling `latest` release (`Zenq-Store-latest.apk`).
- **Pull requests to `main`** — runs Kotlin compilation, unit/Robolectric tests, and a debug APK build check without publishing any release.
- **Manual `workflow_dispatch`** — triggers a full build and release publish on demand.

Key safeguards:

- Reuses the runner's preinstalled Android SDK and `cmdline-tools` (no deprecated `sdkmanager tools` package call).
- Computes a strictly increasing monotonic `versionCode` by checking all existing GitHub Releases (`--paginate`).
- Serializes release publishing via a dedicated `concurrency` group so parallel builds never corrupt the `latest` release.
- Refuses to publish unsigned or debug-signed APKs, verifies the signature with `apksigner`, checks APK size & SHA-256 checksums, and removes legacy duplicate assets only after the new `Zenq-Store-latest.apk` upload completes.

### Required GitHub Actions Secrets

Configure these under **Repository Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| :--- | :--- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded release `.jks` keystore containing the `upload` key alias |
| `STORE_PASSWORD` | Password for the `.jks` keystore file |
| `KEY_PASSWORD` | Password for the `upload` key alias |

---

## Contributing

Contributions, bug reports, and pull requests are welcome:

1. Fork this repository and create a branch from `main`.
2. Make focused changes and keep existing tests passing with `./gradlew :app:testDebugUnitTest`.
3. Open a pull request against `main` — GitHub Actions will automatically validate compilation and tests.
4. Report bugs or feature requests via [GitHub Issues](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/issues).

---

## License & Attributions

**ZENQ STORE** is licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See [`LICENSE`](LICENSE) and [`NOTICE.md`](NOTICE.md) for full details.

- **[Orion Store](https://github.com/RookieEnough/Orion-Store)** — Upstream native Kotlin / Jetpack Compose storefront architecture, Material 3 palettes, dependency metadata, and catalogue processing logic ([Docs](https://rookieenough.github.io/Orion-Docs/index.html)).
- **[Orion-Data](https://github.com/RookieEnough/Orion-Data)** — Public open-source app catalogue and sharded release metadata.
- **[microG / GmsCore Wiki](https://github.com/microg/GmsCore/wiki)**, **[awesome-shizuku](https://github.com/timschneeb/awesome-shizuku)**, and **[Magisk Modules Alt Repo](https://github.com/Magisk-Modules-Alt-Repo)**.
