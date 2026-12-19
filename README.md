# LumpForge

Android file explorer and game-resource editor, focused initially on Doom WAD and PK3 archives.

## Product scope
The interface takes inspiration from advanced file managers, but it is not intended to reproduce every feature or menu from MixSilver. Only features relevant to exploring, inspecting, organizing, and editing game-resource files will be included. Unrelated general-purpose actions (for example, email sharing, encryption/decryption, and similar utilities) are out of scope unless explicitly requested later.

## Platform
- Minimum Android version: 11 (API 30)
- Supported native architecture: arm64-v8a
- Language: Kotlin
- UI: Jetpack Compose
- Interface languages: English and Spanish. The app follows the device language by default; users can choose a language in Settings. Additional locales can be added with Android resource folders.
- Build: Gradle / Android Gradle Plugin

## Distribution and project scope
- Personal, non-commercial project.
- Optional audio engines will be separate APKs installed manually; they are not bundled in LumpForge.
- Not intended for publication on Google Play; APKs are built for direct/manual installation.

## Audio playback
- Android's built-in MIDI player remains the default.
- Optional FluidSynth audio engine is supplied as a separately signed companion APK.
- The FluidSynth companion requires a user-selected SoundFont 2 (.sf2) file.
- TinySoundFont remains planned as a separate optional engine.

## Current workspace
- Select a normal-mode folder once; LumpForge stores the SAF tree URI and restores it on later launches while Android retains the persistent permission.
- Change the saved folder manually from Settings. When the new provider grant is persistent, the previous stored folder grant is released.
- Large-file mode is separate and opt-in; it browses mounted storage volumes and WAD/PK3/ZIP files directly after Android all-files access is granted.
- The Home tab remains fixed while archive tabs scroll independently.
- PK3/ZIP browsing includes current-folder and whole-archive search, file-type filters, sorting, multi-selection ZIP export, a fast-scroll rail, and a collapsible preview panel.
- WAD resources retain the existing Doom-specific preview, MIDI, sound and map-editing tools.
- PK3/ZIP resources can preview text, images and common audio files; audio playback uses Android's built-in media codecs and stages only the selected entry (up to 64 MB) in cache.
- WAD and PK3/ZIP resources can be exported or replaced individually while preserving unrelated entries and their order. PK3/ZIP also shows duplicate occurrences and unsafe-path warnings; replacing duplicates asks whether to keep or remove other occurrences. Save copy is available in both modes. Overwrite original is available in normal SAF mode and large-file mode when the location is writable; it creates a collision-safe `.bk` backup first.

See `docs/ARCHIVE_WORKSPACE_IMPLEMENTATION.md` for archive limits, safety rules and current stage status.

## Build
The GitHub Actions workflow builds and signs a Release APK on pushes to `main` and on manual dispatch. Debug builds are disabled. Download the APK from the workflow run's Artifacts section.
