# LumpForge libADLMIDI companion

Optional, launcher-less Android audio-engine companion for LumpForge.

- Package: `com.lumpforge.addon.libadlmidi`
- Engine ID: `libadlmidi`
- Engine protocol: Messenger API v1
- Minimum Android: 11 (API 30)
- ABI: `arm64-v8a`
- Audio output: 44.1 kHz, stereo, signed PCM 16-bit through Android AudioTrack
- SoundFont: not required; the engine uses embedded FM instrument banks
- Upstream engine: libADLMIDI 1.6.2.1, commit `99c5e03a5cf9b4fdf35b53efddb853c96320d50f`

The Android build enables the built-in MIDI sequencer and embedded non-grey-zone banks, and includes only the DosBox OPL3 emulator. The upstream libADLMIDI documentation recommends DosBox for mobile devices because it has comparatively low CPU requirements. The native worker renders PCM blocks and writes them to Android AudioTrack; pause, resume, stop and completion use the shared LumpForge companion protocol.

## Build

The candidate CI workflow checks out the exact upstream commit into `src/main/cpp/third_party/libADLMIDI`, then builds a signed, R8-minified Release APK. The upstream source is pinned by commit, not by a floating branch.

For a local build, place that upstream checkout at the path above, install Android NDK 27.2.12479018 and CMake 3.22.1, configure the release signing properties used by the other companions, and run:

```sh
gradle :libadlmidi-addon:assembleRelease
```

The corresponding-source archive published with the release contains both this Android wrapper and the exact upstream source checkout. See THIRD_PARTY_NOTICES.md and LICENSE.
