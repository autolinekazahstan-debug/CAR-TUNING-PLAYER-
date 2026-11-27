# Cartoonic Player

Native Android music player for landscape car head units.

## Features in the starter build
- Kotlin + Jetpack Compose interface designed for landscape displays.
- Local audio playback through Android Media3.
- Pick audio files from internal storage or USB using Android's Storage Access Framework.
- System audio equalizer integration when supported by the head unit.
- GitHub Actions workflow builds a debug APK and uploads it as an artifact.

## Build
The GitHub Actions workflow runs `assembleDebug` on pushes and pull requests.
Download the `CartoonicPlayer-debug-apk` artifact from the workflow run.

## Compatibility
- Minimum Android: 8.0 (API 26)
- Target Android: 15 (API 35)
- Audio effects and supported equalizer bands depend on the device firmware/hardware.

## Spotify
Spotify playback is not extracted or re-streamed. Official Spotify control/SDK integration is a separate phase and requires compliance with Spotify's current developer requirements.


## Visual experience
The playback screen follows a Poweramp-level visual ambition while keeping Cartoonic's own black/red automotive identity. Animated visualizer scenes (Spectrum, Cosmos, Galaxy, Pulse, Waves) are selectable and the chosen mode is persisted locally. The target experience is continuous motion with real audio-reactive behaviour wherever supported; decorative looping animation alone is not considered complete.

See [Visual Experience Specification](docs/VISUAL_EXPERIENCE.md) for requirements and acceptance criteria.


## Live audio-reactive visualizer
The five visualizer scenes now consume FFT frequency data from Android's playback audio session through the platform Visualizer effect. The app requests the Android audio-recording permission before enabling capture; availability and capture policy can vary by head-unit firmware. If the device denies playback capture, the visualizer falls back to its ambient animation. The implementation does not upload or store captured audio.
