# Pulse Project Structure Map

## 1. Gradle Modules / Root Folders

| Module | Path | Purpose |
|--------|------|---------|
| **`:app`** | `app/` | Main Android application (com.pulse.music). Contains all UI, data, playback, and DI logic. |
| **`:audio:decent-usb-audio-driver`** | `audio/decent-usb-audio-driver/` | C++/CMake USB audio driver library (`com.decent.usbaudio`). Provides bit-perfect USB DAC exclusive output. Built with native C++ code (JNI). |

**Root `settings.gradle.kts`** includes only these two modules. Additional plugin dependencies are resolved via `pluginManagement` (Hilt, R8, etc.) and `dependencyResolutionManagement` (Google, Central, JitPack).

---

## 2. Main Application Module (`com.pulse.music`)

### 2a. Themes, Colors, Material You & Liquid Glass

| Folder/File | Description |
|-------------|-------------|
| `ui/theme/` | Compose Material3 theme configuration. Contains `ExpressivePillShape.kt` (custom pill/shape), `MaterialTheme.kt` (color/typography), and integration with Kyant Liquid Glass (`kyant-backdrop`, `kyant-shapes`). |
| `libs.kyant.backdrop` | Jetpack Compose Backdrop refraction shaders (dynamic refraction effect). |
| `libs.kyant.shapes` | Custom Compose shapes for rounded corners, pill indicators, etc. |
| `libs.fletchmckee.liquid` | Fletchmckee's Liquid Glass library — additional Liquid UI effects. |
| `ui/theme/ExpressivePillShape.kt` | `ExpressivePillShape` used in About screen and other surfaces. |
| `app/src/main/res/values/themes.xml` | XML-style themes: `Theme.PulseMusic`, `ThemeOverlay.PulseMusic.BottomSheetDialog`, `Theme.PulseMusic.Splash`. Parent: `Theme.Material3.DayNight.NoActionBar`. |
| `compose_compiler_config.conf` | Compiler stability configuration file. |

### 2b. Navigation, Main Screen, Search, Library & Settings

| Folder/File | Description |
|-------------|-------------|
| `ui/navigation/NavGraph.kt` | Navigation Compose graph — defines all screen routes. |
| `ui/navigation/Screen.kt` | `Screen` enum / route definitions used by the nav graph. |
| `ui/shell/MainShell.kt` | Hosts 3-tab `HorizontalPager`: <br>• `FEED` → `FeedScreen` <br>• `STATS` → `HomeScreen` <br>• `PLAYLISTS` → `PlaylistScreen` <br>Also wraps `PulseNavHost` inside the mini/full player overlay `PlayerHost`. |
| `ui/home/` | Home screen (`HomeScreen`, `HomeViewModel`, etc.). |
| `ui/feed/` | Feed screen (`FeedScreen`, related ViewModels). |
| `ui/playlist/` | Playlist screen and detail views. |
| `ui/search/` | Search functionality and results. |
| `ui/settings/` | Settings screen hierarchy: <br>• `SettingsAboutSection.kt` — "About" card with version, made-by, GitHub links <br>• `SettingsScreen.kt` — main settings host <br>• Sub-screens: AutoEQ, Last.fm, donations, source code, updates, desktop app, diagnostics. |

### 2c. Fullscreen Player, Mini-Player & Playback/Sources

| Folder/File | Description |
|-------------|-------------|
| `playback/MusicPlaybackService.kt` | `MediaBrowserServiceCompat` — system-level service for playback, notifications, Android Auto, lockscreen controls. |
| `playback/MusicPlayer.kt` | Core `MusicPlayer` class plus companions: <br>• `MusicPlayerQueue` — queue management <br>• `MusicPlayerCast` — Google Cast integration <br>• `MusicPlayerAutomix` — smooth crossfade/transition <br>• `MusicPlayerUsb` / `ExclusiveUsbOutput` — bit-perfect USB DAC output <br>• `MusicPlayerSession` — MediaSessionCompat bridge |
| `playback/resolve/` | Stream resolution logic: InnerTubeX / NewPipe extractor fallback, URL handling, cipher decoding. |
| `playback/automix/` | Automix/transition engine for gapless crossfade between tracks. |
| `playback/usb/` | USB exclusive output implementation using Oboe/ native C++ pipeline. |
| `data/music/` | Local music library data model. |
| `data/ytmusic/` | YouTube Music API / InnerTube integration. |
| `data/spotify/` | Spotify import / Canvas extraction. |
| `service/MediaScrobbleListenerService.kt` | Last.fm scrobbling service. |
| `playback/analysis/` | Audio analysis (EQ bands, etc.). |

### 2d. Resources, Strings, Icons & Build Configuration

| Folder/File | Description |
|-------------|-------------|
| `app/src/main/res/values/strings.xml` | **Central strings file** — contains `app_name`, `about_made_by`, all UI strings, and their translations (ru, en, es, zh, vi, it, de, pt, tr, etc.). Key strings: <br>• `R.string.app_name` → "Pulse Music" <br>• `R.string.about_made_by` → "By @pushistoe" <br>• `R.string.details_about` → "About" |
| `app/src/main/res/values/themes.xml` | XML theme items (see above). |
| `app/src/main/res/mipmap-*/` | Adaptive launcher icon layers (foreground + background). |
| `app/build.gradle.kts` | **Build configuration**: <br>• `versionCode = 1`, `versionName = "BETA 1.0.0"` <br>• `applicationId = "com.pulse.music"` (or `com.tencent.qqmusic` if `-PvivoOrigin=true`) <br>• `minSdk` / `targetSdk` <br>• Signing configs (release vs debug) <br>• ProGuard / R8 rules <br>• Dependency versions |
| `gradle.properties` | **Signing credentials** (no hardcoded passwords): <br>• `RELEASE_STORE_FILE=release.keystore` <br>• `RELEASE_KEY_ALIAS=release_key` <br>• Passwords read from environment / `.env` / gradle properties via `resolveSecret()` <br>• Debug signing uses Android SDK default; release fails if no key provided (intentional). |
| `local.properties` | Local SDK path, ndk path, and optional `RELEASE_STORE_FILE` override. |
| `.env.example` | Template for local development: <br>• `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` <br>• `PULSE_LYRICS_TOKEN`, `PULSE_LYRICS_URL` |
| `proguard-rules.pro` / `r8-rules.pro` | Keeping rules for Hilt, Compose, OkHttp, InnerTubeX, etc. |

### 2e. Key Java/Kotlin Packages (under `com/pulse/music`)

| Package | Primary Responsibility |
|---------|------------------------|
| `data/` | Room databases, repositories, Room DAOs, data sources (network/local). Sub-packages: `music/`, `ytmusic/`, `playlist/`, `spotify/`, `download/`, `localmusic/`, `lyrics/`, `canvas/`, `lossless/`, `addon/`, `autoeq/`, `generate/`, `discover/`, `genre/`, `newreleases/`, `podcast/`, `jam/`, `recommend/`, `search/`, `network/`, `repository/`, `backup/`, `update/`. |
| `playback/` | Playback service, player companions, USB/audio engine, resolve, automix, haptics, cast. |
| `ui/` | All Jetpack Compose UI: `shell/` (MainShell, HorizontalPager), `navigation/`, `home/`, `feed/`, `playlist/`, `player/`, `search/`, `settings/`, `theme/`, `common/`, detail/import/auth/discover/genres/generate/podcast/jam. |
| `di/` | Hilt dependency injection (`AppModule`, `DatabaseModule`, `DataStoreModule`, `NetworkModule`). |
| `presence/` | Discord Rich Presence management. |
| `widget/` | Glance widgets + wave visualizer. |
| `diagnostics/` | Diagnostics, crash recorder, tombstone summary, traffic logging. |
| `util/` | Utility functions and extensions. |
| `diagnostics/core/` | Core traffic/stream logging infrastructure. |

---

## 3. Where Brand, Author, Version & Signing Config Live

| Location | What's Found |
|----------|--------------|
| **`app/src/main/res/values/strings.xml:258`** | `about_made_by` = `"By @pushistoe"` <br>Translated in: `values-vi` (`"Được tạo bởi @pushistoe"`), `values-it` (`"Creato da @pushistoe"`). |
| **`app/src/main/res/values/themes.xml`** | Theme names: `Theme.PulseMusic`, `ThemeOverlay.PulseMusic.BottomSheetDialog`, `Theme.PulseMusic.Splash`. |
| **`app/build.gradle.kts`** | `versionCode = 1`, `versionName = "BETA 1.0.0"`, `applicationId = "com.pulse.music"` (or `com.tencent.qqmusic` for the vivo variant), `namespace = "com.pulse.music"`. |
| **`gradle.properties`** | `RELEASE_STORE_FILE=release.keystore`, `RELEASE_KEY_ALIAS=release_key`. |
| **`README.md`** | Release badges & download links: `github.com/vioy5536-blip/Pulse-Music/releases/download/...`. Sponsor badge: `github.com/sponsors/pushistoe`. Git clone: `github.com/vioy5536-blip/Pulse-Music`. |
| **`CONTRIBUTING.md`** | `git clone https://github.com/vioy5536-blip/Pulse-Music.git`. |
| **`.github/ISSUE_TEMPLATE/config.yml`** | Community links; discussions point at `vioy5536-blip/Pulse-Music`. |
| **`.github/FUNDING.yml`** | `github: [pushistoe]`. |
| **`AGENTS.md`** | Project-wide references: "Pulse Music is a native Android YouTube Music client... version `5.2.1` / code `33`". |
| **`settings.gradle.kts`** | `rootProject.name = "Pulse Music"`. |
| **Package name** | `com.pulse.music` — appears in every Kotlin/Java source file; changing it would break the entire codebase. |

---

## 4. Cheat Sheet: "If you need to change X — go to folder Y"

| Change needed | Go to |
|---------------|-------|
| **Update app version (versionCode / versionName)** | `app/build.gradle.kts` → `defaultConfig { versionCode 1, versionName "BETA 1.0.0" }` |
| **Change "By @pushistoe" text** | `app/src/main/res/values/strings.xml` → `<string name="about_made_by">...</string>` <br>Also translate in `values-vi/`, `values-it/`, etc. |
| **Change applicationId / package name** | **Do NOT change** without massive refactor. It's `com.pulse.music` in `build.gradle.kts` and every source file. Changing it breaks all imports, Hilt, AndroidManifest, etc. |
| **Update release signing (keystore path / passwords)** | `gradle.properties` → add `RELEASE_STORE_FILE`, `RELEASE_KEY_ALIAS`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD`. <br>Or set env vars: `RELEASE_STORE_FILE`, etc. <br>Or create `.env` file alongside `.env.example`. <br>Config read via `resolveSecret()` in `app/build.gradle.kts`. |
| **Add/remove a UI screen / feature** | Navigate to `ui/` for Compose screens, `data/` for repository/logic, `playback/` for audio. |
| **Change Liquid Glass / Material You theme** | `ui/theme/` → `ExpressivePillShape.kt`, `MaterialTheme.kt`, and the Kyant/Fetchmckee library versions in `build.gradle.kts` dependencies. |
| **Modify navigation routes** | `ui/navigation/Screen.kt` and `ui/navigation/NavGraph.kt`. |
| **Update dependencies / plugin versions** | `build.gradle.kts` (root) for plugins; `app/build.gradle.kts` for Android dependencies; `gradle/` or `libs.versions.toml` (if present) for library BOMs. |
| **Change minSdk / targetSdk** | `app/build.gradle.kts` → `defaultConfig { minSdk = 29, targetSdk = 35 }` |
| **Add/modify ProGuard / R8 rules** | `proguard-rules.pro` (or `app/proguard-rules.pro`). |
| **Update copyright/year in LICENSE/AGENTS.md** | `LICENSE`, `AGENTS.md` (top comments). |

---