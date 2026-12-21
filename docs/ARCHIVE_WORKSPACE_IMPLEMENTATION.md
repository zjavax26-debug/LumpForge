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
- PK3/ZIP indexing: every file and directory entry in physical order; repeated names remain separately addressable. The central-directory reader retains local/central names, offsets, compression method, CRC, DOS timestamp, comments, extra fields and file attributes. Self-extracting ZIP prefixes are accounted for when resolving central and local offsets.
- ZIP duplicate keys normalize backslashes to slashes and compare case-insensitively.
- Unsafe ZIP paths (absolute, traversal, control characters, too deep or too long) are flagged. They are never used as filesystem extraction destinations.
- Safety limits: 100,000 metadata entries, 256 MB per expanded ZIP entry, 8 GB aggregate expanded content, 64 MB selected-entry read limit, compression-ratio screening for large entries. If the central directory is damaged or absent, local-header recovery is attempted for supported stored/deflated entries and data descriptors while retaining the same expansion limits.
- Disk-backed WAD/ZIP rebuilding: replacement of one entry while retaining every other resource, preserving original order, optionally keeping all duplicates or retaining one per duplicate key (the edited occurrence wins). For PK3/ZIP, untouched entries' compressed payloads are copied byte-for-byte; only edited entries are recompressed. ZIP64 fields and archive/entry comments and extra metadata are regenerated or retained as appropriate.
- Safe overwrite: rebuild beside the source, validate the rebuilt archive, then install atomically. Optional `.bk` backups are never overwritten; failed installation attempts restore the original. Save-copy uses the same rebuild path without modifying the source.
- Tests ported from Sprite Offset cover ZIP duplicate retention/removal, WAD map-local duplicate scoping, backup collision handling, and safe replacement.

## Stage 2 — workspace navigation UI (implemented)
- Dark-first appearance with System / Dark / Light theme modes.
- The hamburger drawer contains the active tab's save, pending-change review and discard controls.
- Top-right overflow menu exposes Settings; the app settings dialog contains theme, language, audio and all-files-access status.
- Fixed, non-closable Home tab plus closable archive tabs.
- Android's all-files access is mandatory. The first-launch prompt explains the requirement and opens the app-specific Android Settings page; navigation remains blocked until the permission is granted. Permission is rechecked when the activity resumes.
- Home lists primary and mounted storage volumes, then folders and WAD/PK3/ZIP files by direct path after all-files access is granted.
- Phone Back navigates up the current filesystem folder, moves up a PK3/ZIP virtual folder, returns from an archive to its containing physical folder, and asks before exiting at the storage root.
- The top bar and Home tab controls use reduced vertical dimensions. The archive heading is compact and no longer has a separate Back button.
- PK3/ZIP tabs cache their source backing file and parsed index by workspace tab. Switching back to an unchanged tab restores its list synchronously; the index is rebuilt only when no valid cache exists or source size/modification time changes.
- Save copy continues to use Android's destination picker. A document-provider destination can be overwritten with a validated temporary archive and a collision-safe sibling .bk backup.


## Stage 3 — archive editing UI (in progress)

- PK3/ZIP tabs browse virtual folders, all file types, physical entry indices, duplicate occurrences, and unsafe path warnings. Duplicate rows show their occurrence number; WAD list rows also identify WAD duplicate groups. Entry export/replacement, duplicate-choice prompt, Save copy and protected Overwrite original are implemented.
- WAD map editing and MIDI/audio features remain available.
- WAD retains its Doom-specific preview, sound, MIDI, texture and map tools. WAD PNG and classic Doom Patch (GFX) resources can be opened in the shared image editor. Doom Patch output is encoded against the WAD's PLAYPAL palette, falling back to a loaded base IWAD palette, and preserves the patch's X/Y offsets.
- PK3/ZIP supports safe entry-level export/replacement, text preview/editing, PNG editing, and playback preview for common audio files through Android's native media codecs. Dedicated audio editing and additional script-specific tools remain future work.
- Resource rows show the category, detected format and size. WAD format detection validates Doom Patch column tables and post terminators before labeling an entry as GFX.

## Stage 5 — interface and navigation (in progress)

- PK3/ZIP browsing supports search within the current virtual folder or across the entire archive, plus filters for folders, images, text, audio, other files and unsafe paths.
- Results can be sorted by name, descending size or original archive order.
- Multi-selection exports up to 500 safe resources into a single ZIP while retaining internal folders. Case-insensitive duplicate names are renamed instead of overwritten. Export is limited to 64 MB per entry and 256 MB total.
- Long resource lists have a narrow draggable fast-scroll rail. The selected-resource preview panel can be collapsed to provide more room for browsing.
- The active archive tab is automatically brought into view when switching between tabs; Home remains fixed outside the tab scroller.
- The storage browser, WAD list, PK3/ZIP list, tab strip and selected-resource surfaces use compact Material 3 styling based on Prism File Explorer's visual patterns; no unrelated Prism features were added.

## Safety invariants

- A file path inside a ZIP is archive metadata, never a destination path. ZIP entries are not extracted into arbitrary filesystem paths.
- Rebuilds never truncate the original. A validated temporary archive is installed only after a complete successful rebuild.
- Unknown/non-image files are copied through unchanged when another archive entry is replaced.
- ZIP and WAD directory ordering is retained.
- In a WAD, map-local lumps such as THINGS and LINEDEFS are duplicate-scoped by their map marker; namespace markers are not treated as duplicate content.
