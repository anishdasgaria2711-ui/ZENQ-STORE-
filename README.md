# ZENQ STORE

**ZENQ STORE** (`com.zenq.store`) is a native Kotlin & Jetpack Compose Android storefront for open-source Android applications, derived from **Orion Store** architecture and catalogue processing with independent **ZENQ** branding, live forge release resolution, persistent update tracking, and CI automation.

### Download Latest APK

- **[Download Current APK (`ZENQ-STORE-latest.apk`)](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest/download/ZENQ-STORE-latest.apk)** — always points to the newest APK automatically built from the latest push to `main`.
- **[View Latest Release & Checksums](https://github.com/anishdasgaria2711-ui/ZENQ-STORE-/releases/latest)**

---

## Key Features

- **Live Open-Source Catalogue (`Orion-Data`)**: Syncs apps, star counts, storefront spotlights, curated bundles, and release notes directly from public data sources (`GitHub`, `GitLab`, `Codeberg`, and verified direct APK mirrors) with smart Room caching.
- **ZENQ Icon Engine (`ZenqIconEngine`)**: Supports SVG, PNG, WebP, GIF, and inline base64 data URIs with ordered upstream fallback chains, Wikimedia/GitHub blob normalization, and connectivity-aware retries.
- **Latest-Version Downloads & Home Quick Actions**:
  - Live upstream resolution compares GitHub, GitLab, and Codeberg releases to pick the newest stable non-prerelease version matching the device ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`).
  - Strictly filters out source archives and checksum files; verifies SHA-256 checksums when provided by upstream releases.
  - Every Home discovery card features live action states (`Download` / `Download Latest`, live `%` progress, `Install`, `Open`, `Update`, `Retry`) plus duplicate-download protection and companion dependency warnings.
- **Persistent Installed-App Update Tracking & Notifications**:
  - Tracks apps installed via ZENQ's `PackageInstaller` upon verified `STATUS_SUCCESS`, plus best-effort matching for externally installed apps against the catalogue.
  - Automatic checks run on launch, app resume (cooldown-throttled), manual refresh, post-install, and periodically via `WorkManager` (`UpdateWorker`, every 6 hours on connected networks).
  - Dedicated **`Updates`** screen & shared **`My Apps → Updates`** tab showing last-checked time, inline download/install progress, `Update All`, per-app `Update` / `Ignore`, and Android notification actions (`Update`, `Later`, `Update All`) on channel `zenq_updates`.
- **Companion Dependency Awareness**: Detects and offers one-tap upstream companion installs for **MicroG-RE**, **ReVanced GmsCore**, and **Shizuku**.
- **Orbit Tracker**: Follow arbitrary GitHub, GitLab, and Codeberg repositories with Obtainium JSON import/export support.
- **Sentinel Security**: Inspects local & downloaded APKs for SHA-256/SHA-1 hashes, signing certificates, manifest permissions, risk scores, and optional user-supplied VirusTotal API v3 lookups.
- **Power Ecosystems & Extras**: Built-in `awesome-shizuku` catalogue, read-only Magisk Alt Repo browser, Shizuku / Dhizuku / Wireless ADB environment inspector, custom local bundles, Material 3 Expressive themes & palettes, Lottie feedback, Dino Run mini-game, and Gemini AI Discovery Assistant via Firebase AI Logic.

---

## Project Structure

```text
├── .github/workflows/android-build.yml   # CI build, test, APK artifacts & tagged releases
├── app/
│   ├── build.gradle.kts                  # App module dependencies & signing config
│   ├── google-services.json              # Firebase project configuration
│   └── src/
│       ├── main/java/com/example/
│       │   ├── MainActivity.kt           # Edge-to-edge host, nav dock/rail & deep links
│       │   ├── branding/BrandConfig.kt   # ZENQ STORE identity constants
│       │   ├── data/
│       │   │   ├── download/             # DownloadEngine with resume, deduplication & SHA-256 check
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
- **Android SDK** (compileSdk / targetSdk `37`, minSdk `24`)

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

> **Note:** Local builds use a non-committed `debug.keystore` at the repository root (generated automatically by AI Studio or `keytool` in CI). Never commit `.env`, `local.properties`, `*.keystore`, or `*.jks` files.

---

## GitHub Actions CI & Release Signing

`.github/workflows/android-build.yml` runs on every push/PR to `main`/`master`, manual dispatch, and `v*` tags:
1. Validates Gradle setup & compiles Debug Kotlin (`:app:compileDebugKotlin`)
2. Runs full JVM & Robolectric test suites (`./gradlew test`, `./gradlew :app:testDebugUnitTest`)
3. Generates an ephemeral CI `debug.keystore` (ignored by Git) and builds `app-debug.apk`
4. Conditionally builds a signed Release APK (`:app:assembleRelease`) when all three repository secrets are configured:
   - `RELEASE_KEYSTORE_BASE64`: Base64-encoded upload `.jks` keystore (`upload` alias)
   - `STORE_PASSWORD`: Keystore password
   - `KEY_PASSWORD`: Key alias password
5. Uploads `ZENQ-STORE-latest.apk`, versioned APKs, and `SHA256SUMS.txt` both as workflow artifacts and directly into the repository's **Latest** GitHub Release on every push to `main`/`master`, `v*` tags, and manual dispatch.

---

## Upstream Attribution & License

**ZENQ STORE** is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [`LICENSE`](LICENSE) and [`NOTICE.md`](NOTICE.md).

- **Orion Store** (`RookieEnough/Orion-Store`) — Upstream native Kotlin / Jetpack Compose storefront architecture, palettes (`Palettes.kt`), dependency awareness, and catalogue logic ([Docs](https://rookieenough.github.io/Orion-Docs/index.html)).
- **Orion-Data** (`RookieEnough/Orion-Data`) — Public open-source app catalogue and sharded release metadata.
- **awesome-shizuku**, **Magisk Modules Alt Repo**, and **microG / GmsCore Wiki**.
