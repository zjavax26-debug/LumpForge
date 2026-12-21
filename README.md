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
- Android's “Manage all files” access is required. On first launch, LumpForge explains why it needs the permission and opens Android Settings to grant it; the archive browser remains blocked until access is enabled.
- The single Home browser lists primary and mounted storage volumes, then navigates folders and WAD/PK3/ZIP files directly.
- The phone's Back button moves to the parent filesystem folder. Inside a PK3/ZIP virtual folder it moves up one archive folder; at the archive root it returns to the physical folder that contains the archive. At the storage root, Back asks before exiting.
- The Home tab remains fixed while archive tabs scroll independently. PK3/ZIP indexes and their source backing files are cached by tab, so returning to an unchanged archive restores its list without rereading or reindexing the whole file. The cache is invalidated when the source's size or modification time changes. The interface uses compact Material 3 rows, file-type glyphs, selected-surface states and a denser tab strip, following Prism File Explorer's visual language without importing its unrelated tools.
- PK3/ZIP browsing includes current-folder and whole-archive search, file-type filters, sorting, multi-selection ZIP export, a fast-scroll rail, and a collapsible preview panel. Resource rows show category, detected format and size (for example, Imagen · PNG · 357 B).
- WAD rows also show category, detected binary format and size, plus duplicate occurrence chips for map-aware duplicate groups. PK3/ZIP rows show each duplicate occurrence as `Duplicado n/total`.
- The shared image editor supports PNG graphics and classic Doom Patch columns in WADs. Doom Patch editing uses the WAD's PLAYPAL palette, or a loaded base IWAD palette when the WAD has no local palette, and preserves the patch's X/Y offsets when saving.
- WAD resources retain the existing Doom-specific preview, MIDI, sound and map-editing tools. PK3/ZIP resources can preview text, images and common audio files; audio playback uses Android's built-in media codecs and stages only the selected entry (up to 64 MB) in cache.
- WAD and PK3/ZIP resources can be exported or replaced individually while preserving unrelated entries and their order. PK3/ZIP also shows duplicate occurrences and unsafe-path warnings; replacing duplicates asks whether to keep or remove other occurrences. Edits accumulate per tab and are rebuilt together when saved. Save copy uses Android's destination picker; overwriting a writable original creates a collision-safe .bk backup first.
- PK3/ZIP rebuilding copies the compressed byte ranges of untouched entries verbatim and recompresses only modified entries. It retains entry timestamps, comments, extra fields, attributes and the archive comment while regenerating offsets and ZIP64 data as needed.
- If the ZIP central directory is missing or damaged, the reader attempts bounded local-header recovery for stored and deflated entries with data descriptors. A valid central directory remains the preferred index source.

See `docs/ARCHIVE_WORKSPACE_IMPLEMENTATION.md` for archive limits, safety rules and current stage status.

## Build
The GitHub Actions workflow builds and signs a Release APK on pushes to `main` and on manual dispatch. Debug builds are disabled. Download the APK from the workflow run's Artifacts section.
