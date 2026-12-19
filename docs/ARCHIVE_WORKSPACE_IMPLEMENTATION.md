# LumpForge archive workspace — staged implementation

This document records the archive subsystem and UI migration from Sprite Offset into LumpForge.

## Source behavior reviewed

The implementation reference is `zjavax26-debug/Sprite-Offset`, especially:
- `DoomArchiveReader.kt`
- `DoomArchiveFileWriter.kt`
- `docs/LARGE_FILE_MODE_AND_ARCHIVE_INFO.md`
- the archive reader/writer tests

Sprite Offset's reader is sprite-oriented, so LumpForge does **not** reuse its sprite-only entry list. The new reader indexes every WAD lump and every PK3/ZIP file in physical order.

## Stage 1 — archive core

- WAD indexing: IWAD/PWAD headers, all lump entries including zero-length markers, byte-range validation, original directory order, map-local duplicate scoping.
- PK3/ZIP indexing: every file and directory entry in physical order; repeated names remain separately addressable.
- ZIP duplicate keys normalize backslashes to slashes and compare case-insensitively.
- Unsafe ZIP paths (absolute, traversal, control characters, too deep or too long) are flagged. They are never used as filesystem extraction destinations.
- Safety limits: 100,000 metadata entries, 256 MB per expanded ZIP entry, 8 GB aggregate expanded content, 64 MB selected-entry read limit, compression-ratio screening for large entries.
- Disk-backed WAD/ZIP rebuilding: replacement of one entry while retaining every other resource, preserving original order, optionally keeping all duplicates or retaining one per duplicate key (the edited occurrence wins).
- Safe overwrite: rebuild beside the source, validate the rebuilt archive, then install atomically. Optional `.bk` backups are never overwritten; failed installation attempts restore the original. Save-copy uses the same rebuild path without modifying the source.
- Tests ported from Sprite Offset cover ZIP duplicate retention/removal, WAD map-local duplicate scoping, backup collision handling, and safe replacement.

## Stage 2 — workspace navigation UI (implemented)
- Dark-first appearance with System / Dark / Light theme modes.
- Top-left hamburger opens the intentionally empty navigation drawer.
- Top-right overflow menu exposes Settings; the app settings dialog contains theme, language, audio and file-access settings.
- Fixed, non-closable Home tab plus closable archive tabs.
- Normal mode retains the existing SAF folder-tree picker. The selected tree URI is stored in app preferences and restored on the next launch only when Android still lists its persistent read grant. Changing folders replaces the saved URI and releases the previous tree grant when possible.
- Large-file mode is opt-in and re-checks Android's all-files access permission on resume.
- Large-file Home lists primary and mounted storage volumes, then folders and WAD/PK3/ZIP files only; archives are opened by direct path without staging the whole source archive into cache.
- Normal-mode PK3/ZIP files are staged to cache with a 64 MB input cap before indexing. Normal-mode overwrite uses the user-granted SAF write access, makes a unique sibling backup first, and validates the saved archive; if the provider write or validation fails, it attempts to restore from the backup.


## Stage 3 — archive editing UI (in progress)

- PK3/ZIP tabs now browse virtual folders, all file types, physical entry indices, duplicate occurrences, and unsafe path warnings. Entry export/replacement, duplicate-choice prompt, Save copy and protected Overwrite original are implemented.
- WAD map editing and MIDI/audio features remain available.
- WAD retains its existing Doom-specific preview, sound, MIDI, texture and map tools. PK3/ZIP supports safe entry-level export/replacement, text preview/editing, PNG editing, and playback preview for common audio files through Android's native media codecs. Dedicated audio editing and additional script-specific tools remain future work.

## Stage 5 — interface and navigation (in progress)

- PK3/ZIP browsing supports search within the current virtual folder or across the entire archive, plus filters for folders, images, text, audio, other files and unsafe paths.
- Results can be sorted by name, descending size or original archive order.
- Multi-selection exports up to 500 safe resources into a single ZIP while retaining internal folders. Case-insensitive duplicate names are renamed instead of overwritten. Export is limited to 64 MB per entry and 256 MB total.
- Long resource lists have a narrow draggable fast-scroll rail. The selected-resource preview panel can be collapsed to provide more room for browsing.
- The active archive tab is automatically brought into view when switching between tabs; Home remains fixed outside the tab scroller.

## Safety invariants

- A file path inside a ZIP is archive metadata, never a destination path. ZIP entries are not extracted into arbitrary filesystem paths.
- Rebuilds never truncate the original. A validated temporary archive is installed only after a complete successful rebuild.
- Unknown/non-image files are copied through unchanged when another archive entry is replaced.
- ZIP and WAD directory ordering is retained.
- In a WAD, map-local lumps such as THINGS and LINEDEFS are duplicate-scoped by their map marker; namespace markers are not treated as duplicate content.
