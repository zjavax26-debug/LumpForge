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

## Stage 2 — workspace navigation UI

- Fixed Home tab, closable archive tabs, left navigation drawer and top-right Settings menu.
- Normal mode keeps the existing SAF folder-tree permission and folder navigation unchanged.
- Large-file mode requests Android all-files access only after explicit user action; permission is rechecked on resume and revoked access disables the mode.
- Large-file browser lists storage roots, navigates folders, and shows only WAD, PK3 and ZIP files beside directories. Archive files are opened from their original paths, not copied into app cache.
- New theme preference (System / Dark / Light); Dark is the initial appearance.

## Stage 3 — archive editing UI

- Unified WAD/PK3 resource tab with archive information, duplicate reports, per-entry export/replace, duplicate-choice prompt on save, Save copy and Overwrite original.
- WAD map editing and MIDI/audio features remain available.
- Remaining format-specific editors (text, images, sound, maps, scripts) will be connected to the common archive entry model without flattening duplicate names.

## Safety invariants

- A file path inside a ZIP is archive metadata, never a destination path. ZIP entries are not extracted into arbitrary filesystem paths.
- Rebuilds never truncate the original. A validated temporary archive is installed only after a complete successful rebuild.
- Unknown/non-image files are copied through unchanged when another archive entry is replaced.
- ZIP and WAD directory ordering is retained.
- In a WAD, map-local lumps such as THINGS and LINEDEFS are duplicate-scoped by their map marker; namespace markers are not treated as duplicate content.
