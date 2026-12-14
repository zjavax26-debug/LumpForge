# Third-party notices — libADLMIDI companion

## libADLMIDI

This companion statically links libADLMIDI from the upstream project:

- Project: https://github.com/Wohlstand/libADLMIDI
- Version: 1.6.2.1
- Tag: `v1.6.2.1`
- Exact source commit: `99c5e03a5cf9b4fdf35b53efddb853c96320d50f`

The upstream project is multi-license. Its README documents GPL-3.0-or-later, GPL-2.0-or-later, LGPL, MIT, BSD-3-Clause, Boost, public-domain components and separately licensed embedded FM banks. This Android build selects the DosBox OPL3 emulator and disables the other emulator implementations. It sets `BUILD_NO_GREY_BANKS=ON`; applicable notices for the remaining embedded banks are preserved in the upstream source checkout.

The companion and its Android wrapper are distributed under GPL-3.0-or-later; the full GPL text is included in LICENSE. The corresponding-source archives shipped with the APK contain the complete LumpForge source tree and the exact pinned libADLMIDI source tree, including upstream license and bank notices.

Do not remove or alter upstream copyright and license notices when rebuilding or redistributing this companion.
