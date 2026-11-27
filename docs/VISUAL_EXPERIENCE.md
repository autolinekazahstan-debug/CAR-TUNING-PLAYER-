# Cartoonic Player — Visual Experience Specification

## Product direction

Cartoonic Player must deliver a rich, continuously animated music-player visual experience comparable in depth and responsiveness to Poweramp's visual presentation, while retaining its own distinctive Cartoonic automotive identity.

This is a visual/product-behaviour reference, not a request to copy Poweramp branding, assets, icons, or exact screen layouts.

## Non-negotiable visual requirements

- The playback screen must never feel like a static music-information page.
- Visuals must move continuously while a track is playing.
- Where audio data is available, animations must respond to the music signal (amplitude/frequency bands), not merely run through a fixed decorative loop.
- Provide multiple selectable visualizer scenes and remember the user's last selection.
- Transitions between scenes should be smooth and polished.
- Keep the visuals readable behind/around track information and controls.
- Optimize animation performance and thermal/battery use for Android car head units.
- Provide a reduced-motion / low-power fallback and pause or reduce animation when appropriate.

## Visualizer gallery

Initial selectable modes:
1. Spectrum — animated frequency bars with bass/mid/treble movement.
2. Cosmos — drifting stars and particles with music-reactive brightness/pulse.
3. Galaxy — rotating spiral/nebula particles with audio-reactive energy.
4. Pulse — expanding light rings driven by audio amplitude.
5. Waves — layered waveform ribbons reacting to the audio signal.

These modes are a starting set. The architecture should allow adding further visualizer scenes without rewriting playback.

## Cartoonic art direction

- Deep carbon/black backgrounds.
- Signature red accents with restrained cyan/violet highlights.
- Premium automotive / hi-fi equipment atmosphere.
- Metallic details, subtle glow, depth, and smooth motion.
- Landscape-first composition for 9-inch in-car displays.
- Large, high-contrast touch targets and restrained on-screen clutter.

## Functional expectations

- A clear visualizer selector accessible from the playback screen.
- Persist selected visualizer mode locally.
- Visualizer works offline for local music.
- Visualizer must not claim to be audio-reactive until connected to real playback audio data.
- For local playback, implement a proper audio-analysis path (for example, Media3 audio analytics/FFT-capable processing or a supported visualizer audio session effect), with device compatibility and permission handling.
- Spotify visualizations must respect Spotify's official playback and SDK restrictions; do not extract or re-stream protected audio.

## Acceptance criteria

- Every gallery mode visibly animates over time; no static placeholder image is accepted as the finished implementation.
- When a track is playing, spectrum/wave/pulse motion responds perceptibly to actual audio.
- Switching modes updates the scene without restarting the track.
- The selected mode survives app restart.
- Runs smoothly on supported Android 8–15 head units, with graceful fallback on devices lacking audio-analysis support.
