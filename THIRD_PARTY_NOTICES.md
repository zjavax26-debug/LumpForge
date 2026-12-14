# Third-party notices

## Android system MIDI playback

The default MIDI playback path uses Android's built-in media framework. LumpForge does not bundle FluidSynth, TinySoundFont, libADLMIDI, a MIDI synthesizer binary, or a SoundFont bank in the main APK.

## Optional audio add-ons

External audio engines are user-selected packages. Each add-on includes its own license and third-party notices. Optional add-ons and user-provided SoundFont (.sf2) files are not bundled in the main LumpForge APK.

- FluidSynth: LGPL-2.1 components; see the FluidSynth companion notices.
- TinySoundFont: MIT; TinyMidiLoader: Zlib; see the TinySoundFont companion notices.
- libADLMIDI: multi-license upstream project with GPL-3.0-or-later and other components, plus embedded FM banks with separate notices. The Android companion uses only the DosBox OPL3 emulator and excludes grey-zone banks. See libadlmidi-addon/THIRD_PARTY_NOTICES.md and the corresponding-source archive.
