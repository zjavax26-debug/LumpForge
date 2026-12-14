# LumpForge audio engine companion APKs

All companions are separate Android APKs and must be signed with the same Release key as the LumpForge main app. LumpForge discovers them through the shared Messenger API v1 service action and verifies that the package signing certificate matches. Optional engines are not bundled in the main app.

## FluidSynth companion
- Package: `com.lumpforge.addon.fluidsynth`
- Engine ID: `fluidsynth`
- Minimum Android: 11 (API 30)
- ABI: `arm64-v8a`
- Requires a user-selected `.sf2` SoundFont.
- Dependency: `dev.kotlinds:fluidsynth-kmp:1.0.0`.

## TinySoundFont companion
- Package: `com.lumpforge.addon.tinysoundfont`
- Engine ID: `tinysoundfont`
- Minimum Android: 11 (API 30)
- ABI: `arm64-v8a`
- Requires a user-selected `.sf2` SoundFont.
- Uses the native TinySoundFont/TinyMidiLoader renderer.

## libADLMIDI companion
- Package: `com.lumpforge.addon.libadlmidi`
- Engine ID: `libadlmidi`
- Minimum Android: 11 (API 30)
- ABI: `arm64-v8a`
- Does not require `.sf2` or `.sf3`; it uses its embedded FM instrument banks.
- Uses libADLMIDI 1.6.2.1 with the DosBox OPL3 emulator, one emulated chip and the built-in MIDI sequencer.
- Native audio is rendered as stereo PCM and played through Android AudioTrack.

All three companions are launcher-less and use the invisible EngineWakeActivity only as a fallback for devices whose OEM startup policy rejects a cold service bind. During playback, the live service binding owns the companion process lifetime; no activation screen or foreground notification is used.

## IPC and playback lifecycle
The companion services export `com.lumpforge.audioengine.BIND` and use Android Messenger IPC. Commands: PLAY (1), PAUSE (2), RESUME (3), STOP (4), PING (5). Events: STARTED (101), PAUSED (102), STOPPED (103), COMPLETED (104), PROGRESS (106), PONG (107), ERROR (199). LumpForge reports a local RECONNECTING (105) state while Android restores a disconnected binding.

The Messenger handler snapshots command and reply information and extracts file descriptors before returning; Android recycles incoming Message instances after handler dispatch. MIDI (and, when needed, SoundFont) data is passed with read-only ParcelFileDescriptors. Each companion copies incoming files to its own private cache. No executable library is loaded from shared storage.

## Trust and permissions
LumpForge verifies the installed companion's signing-certificate digest during discovery. Each companion service also compares the calling UID's signing certificate with its own before accepting Messenger commands. All companion APKs must therefore use the same Release signing certificate as LumpForge.

## Licensing and source
FluidSynth includes LGPL-2.1 components; TinySoundFont and TinyMidiLoader retain their upstream MIT/Zlib notices. libADLMIDI is a multi-license project with GPL-3.0-or-later and other components, plus embedded banks with separate notices. Its companion is shipped with a corresponding-source archive containing the full LumpForge source and the exact pinned upstream libADLMIDI source. See libadlmidi-addon/THIRD_PARTY_NOTICES.md.
