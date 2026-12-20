<div align="center">

<img src="docs/app-icon.jpg" alt="FoxHunt SDR App Icon" width="108" height="108" style="border-radius: 26px;" />

# FoxHunt SDR

**Track the Signal. Find the Source.**

*A native Kotlin + Jetpack Compose Android hub for RF foxhunting, live SDR spectrum power tracking, bearing triangulation, and AR spatial target guidance — built for real RTL-SDR V3 hardware over USB-OTG and `rtl_tcp`.*

<p>
  <img src="https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024--37)-1E98E8?style=for-the-badge&logo=android&logoColor=white" alt="Android API 24-37" />
  <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.4.21" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3" />
</p>
<p>
  <img src="https://img.shields.io/badge/Hardware-RTL--SDR%20V3-0F172A?style=flat-square&logo=raspberrypi&logoColor=white" alt="RTL-SDR V3" />
  <img src="https://img.shields.io/badge/Maps-Google%20Maps%20%7C%20OSMDroid-10B981?style=flat-square&logo=openstreetmap&logoColor=white" alt="Maps Fallback" />
  <img src="https://img.shields.io/badge/Database-Room%20%2B%20DataStore-3B82F6?style=flat-square&logo=sqlite&logoColor=white" alt="Room Database" />
  <img src="https://img.shields.io/badge/AR-ARCore%20%7C%20Sensor--Fused-F59E0B?style=flat-square&logo=google&logoColor=white" alt="ARCore Optional" />
  <img src="https://img.shields.io/badge/CI%2FCD-GitHub%20Actions-2088FF?style=flat-square&logo=githubactions&logoColor=white" alt="GitHub Actions CI" />
</p>

[Screenshots](#-screenshots) • [Features](#-features) • [Hardware](#-supported-hardware) • [Architecture](#-system-architecture) • [Project Structure](#-project-structure) • [Tech Stack](#-tech-stack) • [How to Build](#-how-to-build) • [How to Deploy](#-how-to-deploy)

</div>

---

## 📱 Screenshots

<div align="center">

| Home Hub | Sweep & Lock | Triangulation Map | Proximity & AR |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshot-home.jpg" alt="FoxHunt SDR Home Screen" width="210" /> | <img src="docs/screenshot-sweep.jpg" alt="Sweep & Lock Screen" width="210" /> | <img src="docs/screenshot-map.jpg" alt="Triangulation Map Screen" width="210" /> | <img src="docs/screenshot-ar.jpg" alt="Proximity & AR Screen" width="210" /> |
| Mission control, frequency presets, hardware & antenna selector | Real-time RSSI gauge, peak/null hold, RF gain, Geiger audio & lock | Bearing wedges, bidirectional rays, GPS trail & TX CEP estimate | CameraX + ARCore/sensor-fused compass reticle & RSSI history |

</div>

> *All UI screens follow a clean, borderless ice-blue design system (`#F4F7FA` background, `#FFFFFF` elevated cards, `#1E98E8` sky-blue accents) with tabular numerals (`tnum`) for live RF telemetry.*

---

## ✨ Features

- **Real RF Telemetry Pipeline (Zero Mock Data)** — Streams live 8-bit unsigned I/Q samples via USB-OTG (`0x0BDA:0x2838` RTL-SDR V3) and an osmocom-compatible `rtl_tcp` binary socket client with AGC forced **OFF**.
- **Zero-Allocation DSP Engine** — DC-offset subtraction, 1024-point Hann-windowed FFT, direct linear magnitude integration, channel power (dBm/dBFS), noise floor, SNR, peak/null hold, and ADC overload detection.
- **Interactive Hardware & Antenna Setup** — Mutual-exclusion antenna selector (**Yagi 3-El** directional beamwidth vs. **Dipole / Loop** bidirectional null/peak ray) plus inline **RF Attenuator** step compensation (`0 / 3 / 6 / 10 / 20 dB`).
- **Live Geiger Proximity Audio** — `AudioTrack`-synthesized acoustic clicks scaled to live signal strength for hands-free field hunting.
- **Geodetic Triangulation (ENU Frame)** — Exact 2-bearing intersection and 3+ bearing weighted least-squares solver with CEP confidence radius and crossing-angle geometry warnings.
- **Dual Map Engine with Free Fallback** — Uses **Google Maps Compose** when `MAPS_API_KEY` is configured; automatically falls back to native **OpenStreetMap (`OSMDroid`)** with **CartoDB Positron Light** and **OSM Mapnik** tile toggle (zero API key required).
- **Resilient AR Guidance** — CameraX live feed with ARCore availability guard (no crashes or Play Store binding loops when ARCore is absent), seamlessly falling back to a **Sensor-Fused Horizon** compass reticle.
- **Offline Mission Logs & Export** — Room persistence for missions, locked bearings, and GPS breadcrumbs, plus CSV/JSON export via `FileProvider`.

---

## 📡 Supported Hardware

<div align="center">

| RTL-SDR Blog V3 | Yagi 3-Element | Dipole / Loop Antenna | Inline RF Attenuator |
| :---: | :---: | :---: | :---: |
| <img src="docs/hw-rtlsdr-v3.png" alt="RTL-SDR Blog V3" height="115" /> | <img src="docs/hw-yagi-3el.png" alt="3-Element Yagi Antenna" height="115" /> | <img src="docs/hw-dipole-loop.png" alt="Dipole / Loop Antenna" height="115" /> | <img src="docs/hw-rf-attenuator.png" alt="Inline RF Attenuator" height="115" /> |
| `0x0BDA:0x2838` USB-OTG / `rtl_tcp` | Unidirectional lobe wedge | Bidirectional 180° dashed ray | Passive `0–20 dB` RSSI offset |

</div>

---

## 🏗 System Architecture

FoxHunt SDR follows a clean **MVVM + Unidirectional Data Flow (UDF)** architecture separating hardware ingestion, real-time DSP, geodetic math, local persistence, and Jetpack Compose UI.

```mermaid
flowchart TB
    subgraph HW["Hardware & Sensors"]
        SDR["RTL-SDR V3 Dongle<br/>(USB-OTG / rtl_tcp)"]
        GPS["Fused Location Provider<br/>(High-Accuracy GPS)"]
        IMU["Rotation Vector / Mag<br/>(True North Heading)"]
        CAM["CameraX + ARCore<br/>(Optional AR Anchor)"]
    end

    subgraph CORE["Core Processing Layer"]
        USB["RtlSdrUsbManager<br/>+ RtlSdrNativeBridge (JNI)"]
        DSP["DspEngine<br/>(1024-pt FFT, DC Removal, SNR)"]
        AUDIO["GeigerAudioEngine<br/>(AudioTrack Synthesis)"]
        TRI["TriangulationEngine<br/>(ENU Least-Squares & CEP)"]
    end

    subgraph DATA["Persistence & Export"]
        ROOM["Room Database<br/>(Missions, Bearings, Breadcrumbs)"]
        DS["DataStore Preferences<br/>(Freq, Gain, Antenna, Attenuator)"]
        EXP["MissionExporter<br/>(CSV / JSON via FileProvider)"]
    end

    subgraph VM["State Management"]
        FOXV["FoxHuntViewModel<br/>(StateFlow&lt;FoxHuntUiState&gt;)"]
    end

    subgraph UI["Jetpack Compose UI (Material 3)"]
        HOME["HomeScreen"]
        SWEEP["SweepScreen"]
        MAP["MapScreen<br/>(Google Maps | OSMDroid)"]
        AR["ArScreen<br/>(ARCore | Horizon Fallback)"]
        LOGS["LogsScreen"]
    end

    SDR --> USB --> DSP
    DSP --> FOXV
    DSP --> AUDIO
    GPS --> FOXV
    IMU --> FOXV
    FOXV --> TRI --> FOXV
    FOXV <--> ROOM
    FOXV <--> DS
    ROOM --> EXP
    FOXV --> HOME & SWEEP & MAP & AR & LOGS
    CAM --> AR
```

### Data Flow Highlights
- **Backpressure Protection:** Raw I/Q byte streams use `BufferOverflow.DROP_OLDEST` and `conflate()` so slow frames never stall the USB socket or UI thread.
- **Native Bridge Readiness:** `app/src/main/cpp/` provides the CMake/JNI interface (`rtlsdr_jni.cpp`) ready to link prebuilt `librtlsdr.so` + `libusb-1.0.so` while defaulting cleanly to real `rtl_tcp` streaming.
- **Automatic Map Fallback:** `MapScreen` checks `BuildConfig.MAPS_API_KEY`; blank or placeholder values render `OsmTriangulationMap` with offline-cached tiles automatically.

---

## 📂 Project Structure

```text
.
├── .github/
│   └── workflows/
│       └── android-ci.yml            # CI/CD: Unit tests, Debug/Release APK & AAB, GitHub Release
├── app/
│   ├── build.gradle.kts              # Module config, Secrets plugin, signingConfigs, deps
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # Permissions, USB filter, FileProvider, Maps & AR metadata
│       │   ├── cpp/
│       │   │   ├── CMakeLists.txt
│       │   │   └── rtlsdr_jni.cpp    # Native librtlsdr JNI bridge
│       │   ├── java/com/example/
│       │   │   ├── MainActivity.kt   # Edge-to-edge host & Compose navigation
│       │   │   ├── data/
│       │   │   │   ├── Daos.kt
│       │   │   │   ├── Entities.kt
│       │   │   │   ├── FoxHuntDatabase.kt
│       │   │   │   ├── FoxHuntRepository.kt
│       │   │   │   ├── MissionExporter.kt
│       │   │   │   └── SettingsRepository.kt
│       │   │   ├── sdr/
│       │   │   │   ├── DspEngine.kt          # Zero-alloc FFT, RSSI, noise floor, SNR
│       │   │   │   ├── GeigerAudioEngine.kt  # AudioTrack proximity clicks
│       │   │   │   ├── RtlSdrNativeBridge.kt
│       │   │   │   ├── RtlSdrUsbManager.kt   # USB-OTG permissions & rtl_tcp socket client
│       │   │   │   └── SdrModels.kt          # Antenna types, presets, connection states
│       │   │   ├── sensor/
│       │   │   │   ├── LocationProvider.kt
│       │   │   │   └── OrientationSensorProvider.kt
│       │   │   ├── triangulation/
│       │   │   │   └── TriangulationEngine.kt # ENU intersection & weighted least-squares
│       │   │   └── ui/
│       │   │       ├── FoxHuntViewModel.kt
│       │   │       ├── components/
│       │   │       │   └── FoxHuntComponents.kt
│       │   │       ├── screens/
│       │   │       │   ├── ArScreen.kt
│       │   │       │   ├── Dialogs.kt
│       │   │       │   ├── HomeScreen.kt
│       │   │       │   ├── LogsScreen.kt
│       │   │       │   ├── MapScreen.kt
│       │   │       │   ├── OsmTriangulationMap.kt # Free OpenStreetMap fallback
│       │   │       │   └── SweepScreen.kt
│       │   │       └── theme/
│       │   │           ├── Color.kt
│       │   │           ├── Theme.kt
│       │   │           └── Type.kt
│       │   └── res/
│       │       ├── drawable/         # Transparent hardware PNGs & adaptive launcher icon
│       │       ├── font/             # Local Plus Jakarta Sans & Inter TTF fonts
│       │       ├── mipmap-*/         # Adaptive launcher icons
│       │       ├── values/           # strings.xml, colors.xml, themes.xml
│       │       └── xml/              # device_filter.xml (RTL-SDR V3), file_paths.xml
│       └── test/                     # JUnit & Robolectric unit tests
├── docs/                             # README screenshots, app icon & hardware visuals
├── gradle/
│   └── libs.versions.toml            # Centralized Gradle Version Catalog
├── .env.example                      # Template for optional MAPS_API_KEY
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

---

## 🛠 Tech Stack

| Category | Technology | Version | Purpose |
| :--- | :--- | :--- | :--- |
| **Language & Build** | Kotlin / AGP / KSP | `2.4.21` / `9.1.1` / `2.3.14` | Modern Android toolchain (Java 11 target, JDK 21 build) |
| **UI Framework** | Jetpack Compose BOM + Material 3 | `2026.06.01` | Borderless light UI, adaptive layouts, Canvas gauges |
| **Navigation & State** | Navigation Compose / Lifecycle ViewModel | `2.8.9` / `2.8.7` | Type-safe routing & `StateFlow` lifecycle collection |
| **Async / Concurrency** | Kotlin Coroutines | `1.10.2` | Non-blocking socket I/O, DSP pipeline & Room flows |
| **Persistence** | Room / DataStore Preferences | `2.7.0` / `1.1.7` | Offline mission records & SDR radio settings |
| **Maps (Primary)** | Google Maps SDK & Maps Compose | `19.0.0` / `6.2.1` | Minimalist light map tiles (requires `MAPS_API_KEY`) |
| **Maps (Fallback)** | OSMDroid | `6.1.20` | Free OpenStreetMap tiles (Positron Light & Mapnik) |
| **Location** | Play Services Location | `21.3.0` | High-accuracy fused GPS coordinates & uncertainty |
| **Camera & AR** | CameraX / ARCore | `1.5.0` / `1.46.0` | Live viewfinder + optional spatial target guidance |
| **Secrets Mgmt** | Maps Secrets Gradle Plugin | `2.0.1` | Injects `.env` keys into `BuildConfig` & manifest |
| **Testing** | JUnit 4 / Robolectric / Coroutines Test | `4.13.2` / `4.16.1` / `1.10.2` | Fast local JVM unit & resource verification |

---

## 🔧 How to Build

### 1. Prerequisites
- **JDK 21** (Temurin recommended)
- **Android SDK** (`compileSdk = 37`, `targetSdk = 37`, `minSdk = 24`)
- **Gradle Wrapper** (included as `./gradlew`)

### 2. Configure Optional API Key (`.env`)
Copy `.env.example` to `.env`:
```bash
cp .env.example .env
```
- **Free mode (default):** Leave `MAPS_API_KEY=MY_MAPS_API_KEY` (or blank). The app automatically uses **OpenStreetMap (`OSMDroid`)** with zero setup.
- **Google Maps mode:** Replace with your real restricted Android Maps API key:
  ```env
  MAPS_API_KEY=your_google_maps_api_key_here
  ```
> **Security:** Never commit `.env` or `*.jks` files to version control (already ignored via `.gitignore`).

### 3. Run Unit Tests & Build APKs
```bash
# Run local JVM unit & Robolectric tests
./gradlew :app:testDebugUnitTest --no-daemon

# Build Debug APK
./gradlew :app:assembleDebug --no-daemon
# Output: app/build/outputs/apk/debug/app-debug.apk

# Build Release APK & App Bundle (requires KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD)
export KEYSTORE_PATH=/path/to/my-upload-key.jks
export STORE_PASSWORD=your_store_password
export KEY_PASSWORD=your_key_password
./gradlew :app:assembleRelease :app:bundleRelease --no-daemon
# Outputs:
#   app/build/outputs/apk/release/app-release.apk
#   app/build/outputs/bundle/release/app-release.aab
```

### 4. Connecting an RTL-SDR V3 in the Field
1. Connect your **RTL-SDR Blog V3** dongle using a **USB-OTG** cable/adapter (or start an `rtl_tcp` server on Android/Linux/Raspberry Pi).
2. Grant the Android USB host permission prompt when requested.
3. For `rtl_tcp` streaming, open **Settings** inside the app and point it to your server host & port (default `127.0.0.1:1234`), then tune frequency, manual RF gain, and attenuation offset.

---

## 🚀 How to Deploy

Deployment is fully automated via **GitHub Actions** (`.github/workflows/android-ci.yml`):

### Trigger Conditions
- **Push / Pull Request** to `main` or `master` → runs `build-debug` (tests, builds, signs v1/v2/v3, zipaligns, uploads `foxhunt-sdr-debug-apk` artifact).
- **Push to `main`/`master` or `workflow_dispatch`** → also runs `build-release` (builds, signs, uploads `foxhunt-sdr-release-apk` & `foxhunt-sdr-release-aab`).
- **Git tag `v*`** (e.g., `git tag v1.0.0 && git push origin v1.0.0`) → publishes a **GitHub Release** with both signed APK and AAB attached and auto-generated release notes.

### Required & Optional GitHub Secrets
Add these under **Repository Settings → Secrets and variables → Actions**:

| Secret Name | Required | Description |
| :--- | :---: | :--- |
| `RELEASE_KEYSTORE_BASE64` | Optional* | Base64-encoded upload keystore (`my-upload-key.jks`, alias `upload`). Falls back to `KEYSTORE_BASE64`. |
| `STORE_PASSWORD` | Optional* | Keystore password for release signing. |
| `KEY_PASSWORD` | Optional* | Key password for alias `upload`. |
| `MAPS_API_KEY` | Optional | Google Maps API key. If omitted, builds automatically fall back to free **OpenStreetMap (`OSMDroid`)**. |

<sub>\* If release keystore secrets are not provided, CI generates a temporary keystore so the build still succeeds (note: uninstall previous builds signed with a different key before installing).</sub>

### Encode Your Release Keystore
```bash
base64 -w 0 my-upload-key.jks > keystore.b64
# Copy the contents of keystore.b64 into the RELEASE_KEYSTORE_BASE64 GitHub Secret
```
