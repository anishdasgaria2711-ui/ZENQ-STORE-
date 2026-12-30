<div align="center">
  <img src="app/src/main/res/drawable/zenq_icon_fg_1798626827065.jpg" width="96" alt="ZENQ STORE App Icon" />

  <h1>ZENQ STORE</h1>

  <p><strong>Your Open-Source Android App Store, Direct from the Source</strong></p>

  <p>
    Discover, verify, download, and update open-source Android apps straight from GitHub, GitLab, and Codeberg —
    with live ABI matching, SHA-256 verification, companion dependency detection, Sentinel APK scanning, and Orbit tracking.
  </p>

  <p>
    <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk">
      <img src="https://img.shields.io/badge/DOWNLOAD-LATEST%20APK-7C3AED?style=for-the-badge&logo=android&logoColor=white" alt="Download Latest APK" />
    </a>
    <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases">
      <img src="https://img.shields.io/badge/RELEASES-HISTORY-10B981?style=for-the-badge&logo=github&logoColor=white" alt="Complete Release History" />
    </a>
    <a href="https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/actions">
      <img src="https://img.shields.io/badge/CI-GITHUB%20ACTIONS-2563EB?style=for-the-badge&logo=githubactions&logoColor=white" alt="GitHub Actions CI" />
    </a>
  </p>

  <p>
    <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 7.0+" />
    <img src="https://img.shields.io/badge/Kotlin-2.x-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.x" />
    <img src="https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20M3-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose + M3" />
    <img src="https://img.shields.io/badge/License-GPL--3.0-F59E0B?style=flat-square" alt="GPL-3.0" />
    <img src="https://img.shields.io/badge/Package-com.zenq.store-6366F1?style=flat-square" alt="com.zenq.store" />
  </p>

  <br />

  <img src="app/src/main/res/drawable/img_zenq_hero_1798626828051.jpg" width="760" alt="ZENQ STORE Hero Banner" />
</div>

---

### Download ZENQ STORE

- **[Download ZENQ STORE (`Zenq-Store-latest.apk` via Releases)](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/Zenq-Store-latest.apk)** — Rolling latest release built by GitHub Actions CI.
- **[Download Direct Raw APK (`main` branch fallback)](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/raw/main/release-apks/Zenq-Store-latest.apk)** — Direct raw branch download link (ensures zero 404 errors before first release tag).
- **[Complete Release History & Checksums](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases)** — Browse all historical versioned releases and SHA-256 verification manifests.

---

## What You Can Do with ZENQ STORE

| Capability | Experience | Status |
| :--- | :--- | :--- |
| **Live Open-Source Catalogue** | Syncs curated `Orion-Data` apps, star counts, categories, spotlights, and release notes across GitHub, GitLab, Codeberg, and jsDelivr mirrors | Available |
| **Live Upstream Resolution** | Resolves stable releases per forge, selects the exact compatible ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`), and verifies SHA-256 | Available |
| **Resumable Download Manager** | Multi-queue `DownloadEngine` with instant Pause, Resume (`Range` HTTP 206), Cancel cleanup, and foreground notification progress | Available |
| **Persistent Update Centre** | Tracks ZENQ-installed & catalogue-matched apps, checks updates via `WorkManager`, and supports `Update All` + auto-fetch & install | Available |
| **Companion Dependency Guard** | Detects and one-tap installs required companions such as **MicroG-RE**, **ReVanced GmsCore**, and **Shizuku** | Available |
| **Sentinel Security Scanner** | Inspects APKs for SHA-256/SHA-1 hashes, signing certs, manifest permissions, risk scores, and optional VirusTotal v3 checks | Available |
| **Orbit Repository Tracker** | Follow arbitrary GitHub, GitLab, and Codeberg repos with Obtainium JSON import/export | Available |
| **AI Discovery Assistant** | Built-in app discovery assistant powered by Firebase AI Logic | Available |

---

## Project Structure

```text
├── .github/workflows/android-build.yml   # CI build, tests, APK signing & latest/versioned releases
├── app/
│   ├── build.gradle.kts                  # App module dependencies, dynamic versioning & signing config
│   ├── google-services.json              # Firebase project configuration
│   └── src/
│       ├── main/java/com/example/
│       │   ├── MainActivity.kt           # Edge-to-edge host, nav dock/rail & deep links
│       │   ├── branding/BrandConfig.kt   # ZENQ STORE identity constants
│       │   ├── data/
│       │   │   ├── download/             # DownloadEngine with HTTP Range resume, pause/cancel & SHA-256
│       │   │   ├── local/                # Room database (v4), DAOs & DataStore preferences
│       │   │   ├── network/              # ForgeReleaseResolver & CatalogueRepository
│       │   │   ├── orion/                # OrionCatalogProcessor & search/filter scoring
│       │   │   └── updates/              # UpdateRepository, UpdateChecker, UpdateNotifier & UpdateWorker
│       │   ├── domain/                   # Models & VersionUtils (Semver/pre-release/ABI comparison)
│       │   ├── platform/                 # PackageInstaller, SentinelScanner, AppCheck, InstalledAppsManager
│       │   └── ui/                       # Compose screens, ZenqViewModel, components, icons & themes
│       └── test/java/com/example/        # Robolectric & JVM unit/UI test suites
├── gradle/libs.versions.toml             # Centralized version catalog
├── LICENSE                               # GNU General Public License v3.0
└── NOTICE.md                             # Upstream attributions & license notice
```

---

## Building & Testing Locally

### Prerequisites
- **JDK 21** (Eclipse Temurin recommended)
- **Android SDK** (`compileSdk` / `targetSdk 37`, `minSdk 24`)

### Commands

```bash
# Run all unit & Robolectric tests
./gradlew test
./gradlew :app:testDebugUnitTest

# Build Debug APK
./gradlew :app:assembleDebug

# Verify Release Kotlin compilation
./gradlew :app:compileReleaseKotlin
```

- Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`
- Test reports: `app/build/reports/tests/testDebugUnitTest/index.html`

> **Note:** Local builds use a non-committed `debug.keystore` at the repository root. Never commit `.env`, `local.properties`, `*.keystore`, or `*.jks` files.

---

## GitHub Actions CI & Release Signing

`.github/workflows/android-build.yml` runs on every push/PR to `main`, manual `workflow_dispatch`, and `v*` tags:

1. Computes a strictly increasing monotonic `versionCode` (always greater than any previously published GitHub Release) and `versionName` (`1.0.<versionCode>`).
2. Validates Gradle and compiles Debug Kotlin (`:app:compileDebugKotlin`).
3. Runs all JVM unit and Robolectric tests (`./gradlew test`, `./gradlew :app:testDebugUnitTest`) — publishing is blocked if any check fails.
4. Decodes your release keystore from GitHub Secrets (when configured) into a temporary file, assembles & signs the release APK (`:app:assembleRelease`), verifies the signature with `apksigner`, and immediately deletes the temporary keystore.
5. Publishes:
   - An immutable historical release (`v<version>`) preserved in [Releases](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases).
   - A rolling `latest` release marked **Latest** containing `Zenq-Store-latest.apk` so `releases/latest/download/Zenq-Store-latest.apk` always downloads the newest passing build.

### Required GitHub Repository Secrets

Configure these under **Settings → Secrets and variables → Actions** in GitHub:

| Secret Name | Purpose |
| :--- | :--- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded `.jks` release keystore containing the `upload` key alias |
| `STORE_PASSWORD` | Password for the `.jks` keystore file |
| `KEY_PASSWORD` | Password for the `upload` key alias inside the keystore |

---

## Upstream Attribution & License

**ZENQ STORE** is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [`LICENSE`](LICENSE) and [`NOTICE.md`](NOTICE.md).

- **Orion Store** (`RookieEnough/Orion-Store`) — Upstream native Kotlin / Jetpack Compose storefront architecture, palettes (`Palettes.kt`), dependency awareness, and catalogue logic ([Docs](https://rookieenough.github.io/Orion-Docs/index.html)).
- **Orion-Data** (`RookieEnough/Orion-Data`) — Public open-source app catalogue and sharded release metadata.
- **awesome-shizuku**, **Magisk Modules Alt Repo**, and **microG / GmsCore Wiki**.
