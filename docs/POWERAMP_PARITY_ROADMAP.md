# Poweramp-class feature roadmap for Cartoonic Player

This document defines a feature-parity target inspired by publicly documented Poweramp capabilities. Cartoonic Player must retain its own automotive UI, name, artwork, and implementation. Do not copy Poweramp source code, branding, proprietary assets, or UI pixel-for-pixel.

## Product target

A landscape-first Android local music player for 9-inch head units (Android 8–15), with a responsive hi-fi audio pipeline, genuine audio-reactive MilkDrop-style visualizations, configurable equalization, and a complete local music library.

## 1. Visualization system (high priority)

- Integrate a maintained, license-compatible MilkDrop/projectM renderer if Android/NDK integration and the selected license are suitable; otherwise build an OpenGL ES shader renderer with an extensible preset format.
- Support MilkDrop-compatible .milk presets where legally and technically possible; do not claim 252 presets until the actual preset pack is included and licensed.
- Preset browser, favorites, random, automatic rotation interval, previous/next, import user presets.
- Spectrum analyzer with up to 128 bars, peak hold/decay, smoothing, logarithmic frequency mapping.
- Visual scenes: MilkDrop/shader presets, spectrum, waveform, oscilloscope, particles, radial pulse.
- Real playback-derived FFT/amplitude data, not decorative-only animation. Separate audio analysis from rendering.
- OpenGL ES rendering, frame pacing based on display refresh rate, quality and low-power settings, pause rendering when not visible.
- Audio visualization must only analyze audio from the app's own local playback. No protected stream extraction or Spotify audio capture.

## 2. Equalizer and DSP (high priority)

- Graphic EQ with selectable 5/10/15/31-band layouts; target 32-band graphic mode.
- Parametric EQ mode with configurable frequency, gain, Q, and filter type; target up to 64 bands as an aspirational software-DSP goal.
- Preamp/headroom, peak limiter, clipping indication, presets, custom preset save/import/export.
- Separate Bass and Treble controls with adjustable center frequency/Q.
- Balance, stereo width/expansion, mono, tempo/pitch where supported, reverb.
- Output-specific profiles (built-in speaker, wired, Bluetooth, USB DAC) and per-track overrides.
- DSP must audibly process the player output. Android Equalizer/ BassBoost effects are device-dependent; do not present them as a universal 32-band DSP. Prefer a software DSP path in the player's PCM pipeline for consistent behavior.
- Protect against clipping: preamp/headroom and limiter; never boost without managing peak level.

## 3. Audio engine and playback

- Media3/ExoPlayer baseline, with evaluation of native audio engine/AAudio/Oboe for low-latency and advanced DSP.
- Supported formats according to decoder/device capability; report actual codec, sample rate, bit depth and output path.
- Gapless playback, crossfade, ReplayGain/track loudness, queue, repeat modes, shuffle.
- Background playback service, MediaSession, lockscreen and notification controls, audio focus, headset/Bluetooth controls, recovery after audio route changes.
- Hi-Res/USB DAC output only where the Android device and driver genuinely support it. Never advertise bit-perfect, DSD, or 768 kHz without device-path verification.

## 4. Library and metadata

- Scan media store and SAF-selected folders/USB drives, incremental rescans and persistent permissions.
- Library categories: tracks, albums, artists, album artists, genres, folders, years, composers.
- Search, sorting, filtering, A-Z navigation, queue management.
- Playlist creation/editing and M3U/M3U8 import/export.
- Read embedded tags and album art; support local folder covers. Optional online cover lookup can be added later.
- Track details/audio info. Tag editing only after safe write support is implemented and tested.

## 5. UI and automotive interaction

- Original Cartoonic visual identity: carbon-black surfaces, red highlights, subtle metal, optional cyan/violet visualization accents.
- Large landscape touch targets, high contrast, low clutter, configurable player layout.
- Full-cover and compact player layouts, swipe/gesture navigation, theme and animation settings.
- Player, library, queue, equalizer, visualizer gallery, output/audio info, settings.
- Responsive performance and reduced-motion/low-power options.

## 6. Integrations and restrictions

- Spotify: use only official Spotify-supported APIs/SDK capabilities for metadata and remote controls; no audio interception, DRM bypass, or claims that Cartoonic DSP/visualizer processes Spotify's protected audio.
- Android Auto/Chromecast are later milestones and depend on platform requirements and testing.
- Third-party visualizer presets and DSP libraries must be license-reviewed before inclusion.

## Delivery sequence and acceptance gates

### Milestone A — reliable playback foundation
- MediaSession foreground service, notification controls, audio focus, repeat/shuffle, queue, metadata/artwork.
- Build and install on Android 8–15 test matrix where devices are available.

### Milestone B — real visualizer engine
- Audio-derived FFT/amplitude data verified while local tracks play.
- At least Spectrum + one genuine shader/MilkDrop-style renderer.
- Preset selection changes the scene without interrupting playback.
- Frame pacing, lifecycle, permission and low-power behavior verified.

### Milestone C — software EQ/DSP
- 10/15/31-band graphic EQ and saved presets.
- Parametric filters, bass/treble, preamp and limiter.
- Confirm frequency response with test signals and verify no unintended clipping.
- Show unsupported features as unavailable, not simulated.

### Milestone D — complete library and polish
- Categories, metadata, album art, search/sort, playlists, gapless/crossfade/ReplayGain.
- Output profiles and audio information.
- Performance, compatibility and regression testing.

## Release rule

A GitHub Actions green build and APK integrity check prove only that the package builds and is structurally valid. They do not prove audio quality, EQ effectiveness, visualization responsiveness, or compatibility on the user's head unit. Do not call a milestone complete until its acceptance checks have been performed on a real Android device.
