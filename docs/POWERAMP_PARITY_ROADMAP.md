# Poweramp-class feature roadmap for CAR TUNING KZ

This document defines a feature-parity target inspired by publicly documented Poweramp capabilities. CAR TUNING KZ must retain its own automotive brand identity and implementation. Do not copy Poweramp source code, logos, proprietary assets, or reproduce protected screens pixel-for-pixel. The visualizer experience should be closely comparable in richness, responsiveness, preset variety, and presentation.

## Product target

A landscape-first Android local music player for 9-inch head units (Android 8–15), with a responsive hi-fi audio pipeline, genuine audio-reactive MilkDrop-style visualizations, configurable equalization, and a complete local music library.

## Core visual identity and visualizer requirement (locked product foundation)

The visualizer is a core feature of CAR TUNING KZ, not an optional decorative screen or a later cosmetic extra. Its visual quality and behavior must aim for a close Poweramp-class experience.

- Full-screen immersive landscape visualizer, optimized for a 9-inch automotive display.
- Rich, continuously changing MilkDrop-style scenes: fractal tunnels, kaleidoscopic geometry, liquid/plasma fields, luminous waves, particles, nebula/cosmic scenes, and beat-reactive radial forms.
- Real-time response to the currently playing local track: bass transients, mids, highs, FFT bands, amplitude envelope and beat/onset detection must drive the animation.
- Smooth morphing/transitions between presets; no abrupt blank frames or static wallpaper-like scenes.
- Preset gallery with preview, names/categories, favorites, random, previous/next, automatic rotation and configurable interval.
- Spectrum mode with up to 128 bands, logarithmic frequency mapping, smoothing and peak-hold/decay.
- Additional waveform and oscilloscope modes.
- User preset import where format and licensing permit.
- Touch controls should be unobtrusive and suitable for driving: tap to reveal controls, swipe/change preset, easy return to player.
- Quality/FPS controls and low-power fallback for weaker head units.
- A real shader/MilkDrop-compatible rendering engine is required. Simple Canvas bars, static images, or random decorative animation do not satisfy this requirement.
- Evaluate a maintained, license-compatible MilkDrop/projectM renderer for Android/NDK. If it cannot be integrated safely, implement an OpenGL ES shader renderer with a compatible extensible preset system.
- MilkDrop-compatible .milk presets and any bundled preset count must be license-reviewed. Do not claim 252 presets unless the actual preset pack is included and licensed.
- Visualization analyzes only audio from CAR TUNING KZ's own local playback. No protected-stream extraction or Spotify audio capture.

## 1. Visualization system (highest priority)

- Integrate a maintained, license-compatible MilkDrop/projectM renderer if Android/NDK integration and the selected license are suitable; otherwise build an OpenGL ES shader renderer with an extensible preset format.
- Real playback-derived FFT/amplitude data, not decorative-only animation. Separate audio analysis from rendering.
- Spectrum analyzer with up to 128 bars, peak hold/decay, smoothing, logarithmic frequency mapping.
- OpenGL ES rendering, frame pacing based on display refresh rate, quality and low-power settings, pause rendering when not visible.

## 2. Equalizer and DSP (high priority)

- Graphic EQ with selectable 5/10/15/31-band layouts; target 32-band graphic mode.
- Parametric EQ mode with configurable frequency, gain, Q, and filter type; target up to 64 bands as an aspirational software-DSP goal.
- Preamp/headroom, peak limiter, clipping indication, presets, custom preset save/import/export.
- Separate Bass and Treble controls with adjustable center frequency/Q.
- Balance, stereo width/expansion, mono, tempo/pitch where supported, reverb.
- Output-specific profiles (built-in speaker, wired, Bluetooth, USB DAC) and per-track overrides.
- DSP must audibly process the player output. Android Equalizer/BassBoost effects are device-dependent; do not present them as a universal 32-band DSP. Prefer a software DSP path in the player's PCM pipeline for consistent behavior.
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

- CAR TUNING KZ identity: carbon-black surfaces, red highlights, subtle metal, optional cyan/violet visualization accents.
- Large landscape touch targets, high contrast, low clutter, configurable player layout.
- Full-cover and compact player layouts, swipe/gesture navigation, theme and animation settings.
- Player, library, queue, equalizer, visualizer gallery, output/audio info, settings.
- Responsive performance and reduced-motion/low-power options.

## 6. Integrations and restrictions

- Spotify: use only official Spotify-supported APIs/SDK capabilities for metadata and remote controls; no audio interception, DRM bypass, or claims that CAR TUNING KZ DSP/visualizer processes Spotify's protected audio.
- Android Auto/Chromecast are later milestones and depend on platform requirements and testing.
- Third-party visualizer presets and DSP libraries must be license-reviewed before inclusion.

## Delivery sequence and acceptance gates

### Milestone A — reliable playback foundation
- MediaSession foreground service, notification controls, audio focus, repeat/shuffle, queue, metadata/artwork.
- Build and install on Android 8–15 test matrix where devices are available.

### Milestone B — real visualizer engine
- Audio-derived FFT/amplitude data verified while local tracks play.
- Full-screen immersive landscape visualizer with smooth preset transitions.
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


## Locked acceptance brief — visualizer, audio engine, player UI

The following requirements are explicitly approved as the product foundation for CAR TUNING KZ. They are mandatory product targets, not optional ideas.

### A. Visual engine — Poweramp-class visual quality

- Full-screen landscape visualizer designed for a 9-inch car head unit.
- MilkDrop-style rendering with fractal tunnels, kaleidoscopes, plasma/liquid fields, neon waves, particles, cosmic/nebula scenes, radial pulses and shader-driven transformations.
- Target library: **256 built-in visual presets**. This is a product target, not a claim that 256 presets are already present. Every included preset and asset must have compatible licensing/redistribution rights. If 256 legally redistributable presets cannot be sourced, ship only the cleared set and continue expanding it; never bundle unlicensed presets.
- Evaluate projectM/MilkDrop-compatible rendering first, subject to Android integration, maintenance and license review. Use OpenGL ES shader rendering if projectM is unsuitable.
- Smooth crossfades/morphing between presets; gallery with preview, category, favorites, random, next/previous, automatic rotation and adjustable interval.
- Spectrum visualization up to 128 bands with logarithmic mapping, smoothing and peak hold/decay; waveform and oscilloscope modes.
- Do not substitute static images, canned video, or simple Canvas bars for the actual audio-reactive shader engine.

### B. Genuine music-reactive behavior

- Analyze only CAR TUNING KZ local playback audio.
- Extract FFT/spectral bands and amplitude envelope from the real playback signal; add beat/onset detection and smoothing.
- Bass drives large pulses, tunnel depth, radial expansion and major impacts.
- Mid frequencies influence geometry, movement and scene deformation.
- High frequencies drive fine particles, sparks, highlights and fine detail.
- Overall loudness and beat intensity control scene energy and transitions.
- Verify behavior using real tracks and test signals. Animation must visibly change with the music, not merely run on a timer.
- No protected Spotify stream capture, DRM bypass, or claim that local DSP/visualizer processes Spotify's protected audio.

### C. Sound engine and DSP

- Real software DSP in the player audio path; device-dependent Android system effects alone do not satisfy the requirement.
- 32-band graphic EQ target, selectable layouts where practical, plus parametric EQ target up to 64 filters/bands.
- Bass Boost, Treble, preamp/headroom, limiter and clipping protection.
- Balance, stereo width/expansion, mono and reverb where supported.
- Presets, custom preset save/rename/import/export and per-output profiles where feasible.
- Gapless, crossfade, ReplayGain/track loudness and queue-aware playback.
- Validate audible processing and frequency response with test signals; avoid false claims about hi-res, bit-perfect or unsupported formats/output paths.

### D. Complete player and automotive interface

- Use the supplied CAR TUNING KZ concept image as the visual direction: premium carbon-black cockpit, red illuminated accents, metallic CAR TUNING KZ wordmark, left-side album-art/track panel, central immersive visualizer, right-side live spectrum/DSP status and visualizer mode selectors, large bottom transport controls.
- The concept is a design reference, not an already implemented screen. Build a functional responsive UI in the app; do not simply place the generated image as a static background.
- Landscape-first layout for a 9-inch head unit, large touch targets and minimal driving distraction.
- Album artwork, track title/artist, progress/seek, play/pause, previous/next, stop where supported, repeat, shuffle, queue/library, EQ, visualizer gallery and settings.
- Local library scanning from device storage and user-selected USB folders, search, albums/artists/genres/folders, playlists and M3U/M3U8 support.
- Background playback, MediaSession, notification/lockscreen and Bluetooth/headset controls.

### Definition of done

A requirement is complete only after implementation, a successful build, and the relevant runtime/device test. A roadmap entry or mockup does not mean the feature exists in the APK. The 256-preset target is met only when 256 legally cleared presets are bundled and selectable in the working app.
