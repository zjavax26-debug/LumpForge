# LumpForge TinySoundFont Engine

Optional companion for LumpForge audio playback.

- Engine ID tinysoundfont; Messenger API 1
- Android API 30+; arm64-v8a only
- MIDI input plus a user-selected SoundFont (.sf2)
- Stereo 16-bit PCM at 44.1 kHz via Android AudioTrack
- Common note, program, controller, sustain and pitch-bend events

Uses TinySoundFont and TinyMidiLoader from upstream commit a3621a19c6504885cd9583e6e26c35bc954fc8ec. TinySoundFont is MIT-licensed; TinyMidiLoader's Zlib notice remains in tml.h.

TinyMidiLoader focuses on common channel events and does not implement arbitrary SysEx or every uncommon MIDI feature. This companion is optional and does not replace Android's built-in player or FluidSynth.

Install alongside the main LumpForge APK. Both must be signed with the same release certificate, then refresh the external-engine list in audio settings.
