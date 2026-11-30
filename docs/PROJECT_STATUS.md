# CAR TUNING KZ Player — verified project status

Last updated: 2026-11-30

## Current implementation

- Kotlin / Jetpack Compose landscape player UI; visible interface text is Russian.
- Media3 ExoPlayer is owned by a MediaSessionService, not by the Activity.
- MediaSession exposes track metadata and standard transport controls.
- Audio focus handling and pause-on-becoming-noisy are enabled.
- Local file and folder selection use Storage Access Framework.
- Folder scans and multi-file metadata queries run on Dispatchers.IO.
- The selected track list and last selected track are stored locally, subject to persisted URI grants.
- The original 10-band biquad DSP is connected to Media3 through a custom PCM AudioProcessor and renderer factory.
- DSP supports PCM 16-bit and PCM float, sample-rate-aware coefficients, smoothed band changes, preamp and soft clipping protection.
- The EQ UI controls the app-owned DSP, not the device Equalizer.
- Band gains and preamp are persisted in private app preferences.
- A dedicated queue view is available; shuffle and repeat-off/all/one modes are persisted and exposed to the MediaSession player.
- M3U import/export is available for content/file URI entries; cross-device portability is limited by Android URI permissions.
- The visualizer still uses Android's session Visualizer effect and therefore depends on RECORD_AUDIO permission and device support.

## Automated validation

- GitHub Actions runs testDebugUnitTest on pushes and pull requests.
- APK assembly and upload are reserved for a manual workflow_dispatch, to avoid repeatedly building APKs during development.
- DSP unit tests cover flat-chain signal energy, a selected-band boost, output bounds, safe gain limits and preamp smoothing.
- A green CI run proves compilation and the tested software properties only; it does not prove real-device audio behavior.

## Remaining work

1. Test playback, audio focus, headset/Bluetooth routing, screen-off playback and USB removal on real Android devices.
2. Remove the microphone permission dependency from the music visualizer by analyzing the PCM stream in the DSP path.
3. Add named playlist management and queue reordering; basic M3U import/export, queue display and repeat/shuffle are now present.
4. Add album/artist metadata, artwork, sorting and library search.
5. Expand DSP with parametric filters, bass processing, stereo controls and more advanced dynamics, each with automated signal tests.
6. Measure latency, CPU, clipping, dropouts and thermal behavior on representative car head units.
7. Build one final APK only after the acceptance checks above are complete.

## Release discipline

Do not call the player finished because the APK compiles. Do not deliver intermediate APKs as final. Do not claim that physical USB, Bluetooth, visualizer or sound-quality behavior has been tested until the corresponding device tests are performed and recorded.
