# Rebranding Report: → Orbit Music

## 1. Brand replacement

| Old | New |
|-----|-----|
| `AELOKIA` / `Aelokia` / `aelokia` | `ORBIT` / `Orbit` / `orbit` |
| `Margy Music` / `Margy` / `margy` | `Orbit Music` / `Orbit` / `orbit` |
| `Pulse Music` | `Orbit Music` (no occurrences were left in source; only build artifacts held it) |

Applied across Kotlin/Java sources, C++/CMake, resources (all locales), manifests,
Gradle scripts, CI workflows, docs (`README`, `CHANGELOG`, `AGENTS`, `DESIGN`,
`SECURITY`, `CONTRIBUTING`, `STRUCTURE_MAP`), `.env.example`, `.gitignore` and the
baseline profile.

## 2. Package / identifiers

- `namespace`: `com.aelokia.music` → **`com.orbit.music`** (`app/build.gradle.kts`)
- `applicationId`: `com.aelokia.music` → **`com.orbit.music`**; the vivo build keeps
  its deliberate `com.tencent.qqmusic` (OriginOS allowlist is a system setting).
- Source trees moved: `app/src/{main,test,androidTest}/java/com/aelokia` →
  `com/orbit`; every `import`/`package`/FQN updated.
- Native: CMake project/target `aelokia_audio` → `orbit_audio` (so file is now
  `liborbit_audio.so`), `namespace aelokia::…` → `orbit::…`, and all JNI entry
  points `Java_com_aelokia_music_*` → `Java_com_orbit_music_*` so symbol lookup
  matches the new package.
- Renamed classes/files: `AelokiaApplication` → `OrbitApplication`,
  `AelokiaLyricsApi` → `OrbitLyricsApi`, `AelokiaCastOptionsProvider` →
  `OrbitCastOptionsProvider`, `AelokiaJam{Sheet,ViewModel}` → `OrbitJam*`,
  `MargyAccount{Screen,ViewModel}` → `OrbitAccount*`, `MargyProfilePreferences` →
  `OrbitProfilePreferences`.
- Renamed resources/assets: `ic_aelokia_logo_mono` → `ic_orbit_logo_mono`,
  `margy_logo` → `orbit_logo`, `assets/aelokia_*` → `assets/orbit_*`,
  `Theme.MargyMusic*` → `Theme.OrbitMusic*`, `settings_aelokia_theme` →
  `settings_orbit_theme`, `R.drawable.margy_logo` → `R.drawable.orbit_logo`.
- Deep-link scheme: `aelokia://auth-callback|jam|sync` → `orbit://…`
  (OAuth redirect URIs registered with Last.fm/Spotify must be updated to match).
- Env/buildConfig keys: `AELOKIA_LYRICS_TOKEN|URL` → `ORBIT_LYRICS_TOKEN|URL`
  (`app/build.gradle.kts`, `.env.example`, CI secrets).
- Release artifacts: `Margy Music-*.apk` → `Orbit-Music-*.apk` (no spaces, so the
  download URLs in `README.md` actually resolve).

## 3. Authorship

- `about_made_by` in `values`, `values-it`, `values-vi`: now `By @pushistoe`
  (was `@pushistoe & @narezany` / localized equivalents).
- `CHANGELOG.md`: removed the third-party author lines (`Author: musaibbhat120605`,
  the "steps down as developer" notice, `Fix by [@musaibbhat120605]` credits, and
  the name in the `2026-09-02` heading).
- `.github/FUNDING.yml`: `github: [pushistoe]`.

## 4. `trigxon` removal

- `.github/FUNDING.yml`, `README.md` (download badges/links, sponsor link, clone
  command), `CONTRIBUTING.md`, `.github/ISSUE_TEMPLATE/config.yml` and
  `STRUCTURE_MAP.md` no longer mention it. Repository links now point at
  `github.com/pushistoe/Orbit-Music` (placeholder owner — adjust if the repo moves).

## 5. Verification

- `./gradlew :app:compileDebugKotlin --offline` — **BUILD SUCCESSFUL**
- `./gradlew :app:compileDebugUnitTestKotlin --offline` — **BUILD SUCCESSFUL**
- `./gradlew :app:processDebugMainManifest --offline` — **BUILD SUCCESSFUL**
- `./gradlew :app:externalNativeBuildDebug --offline` — **BUILD SUCCESSFUL**
  (`liborbit_audio.so` linked; stale `audio/decent-usb-audio-driver/.cxx`
  fingerprint cache had to be deleted first, it was corrupt before the rename).
- `:app:compileDebugAndroidTestKotlin` cannot run offline: its
  `androidx.compose.ui:ui-test-junit4:1.11.4`, `androidx.test.ext:junit:1.2.1`
  and `androidx.test:runner:1.6.2` artifacts are not in the local Gradle cache.

## 6. Not changed / caveats

- `local.properties` (gitignored, machine-local) still points at
  `~/.android/margy-release.keystore`; rename the file and the property together
  if you want the last trace gone.
- Changing `applicationId` makes this a new install: existing app data, the old
  package's signing history and any provider-side OAuth setup do not carry over.
- Nothing was run on a device, so runtime behaviour of the renamed JNI symbols,
  the `orbit://` scheme and the `liborbit_audio.so` load path is verified by
  build only.
