# Architecture — CAR TUNING KZ Player

Last verified against `main`: 2026-12-26.

This document describes the implementation visible in the repository. Product targets and unimplemented ideas belong in the roadmap, not in this architecture.

## Runtime overview

- `MainActivity` hosts the landscape-first Compose UI and binds to `PlaybackService` for app-specific controls.
- `PlaybackService` owns the ExoPlayer instance, Media3 `MediaSession`, DSP processor and optional Android `Visualizer` effect.
- `CarAudioRenderersFactory` installs `CarDspAudioProcessor` into a Media3 `DefaultAudioSink`.
- `CarDspAudioProcessor` bridges Media3 PCM buffers to the app-owned `CarDspProcessor`.
- `CarDspProcessor` implements the 10-band biquad graphic EQ, preamp and soft output limiting.
- The visualizer currently receives FFT data from Android's session `Visualizer` effect. It is not yet fed directly from the software DSP PCM buffer.

## Playback and DSP data flow

```mermaid
flowchart LR
    A[Local media / SAF URI] --> B[Media3 ExoPlayer]
    B --> C[Decoder PCM]
    C --> D[DefaultAudioSink]
    D --> E[CarDspAudioProcessor]
    E --> F[CarDspProcessor]
    F --> G[Android audio output]
    B --> H[MediaSession]
    B --> I[Audio session ID]
    I --> J[Android Visualizer]
    J --> K[FFT callback]
    K --> L[AudioReactiveVisualizer]
```

The renderer factory supplies one custom audio processor to the sink. The processor accepts PCM 16-bit and PCM float encodings and rejects other encodings. It configures the DSP with the input sample rate and processes interleaved samples, selecting the left filter bank for even channel indices and the right bank for odd indices. For multichannel input, channels are therefore folded into alternating left/right filter state; surround-specific processing is not implemented.

The PCM bridge uses native byte order. The 16-bit path converts samples to normalized float, runs the DSP, clamps and converts back to signed 16-bit PCM. The float path runs the DSP and writes float samples. Processing is sample-by-sample and does not allocate per sample.

## DSP core

`CarDspProcessor` contains:

- Ten peaking biquad filters centered at 31.25, 62.5, 125, 250, 500, 1k, 2k, 4k, 8k and 16k Hz.
- Independent filter state arrays for left and right channel processing.
- Per-band gain limits of -12 dB to +12 dB.
- Preamp range of -12 dB to +6 dB, converted to linear gain.
- A configurable soft limiter ceiling, bounded between 0.5 and 0.999.
- A 256-sample coefficient/preamp ramp mechanism.
- Filter state reset on Media3 flush/reset.

The current filter implementation uses a fixed Q of 1.0 when the UI changes a graphic-EQ band. There is no user-configurable parametric frequency/Q/filter type yet. The limiter is a soft saturation stage, not a look-ahead brickwall limiter or a multiband compressor.

## Service and Android integration

`PlaybackService` extends Media3 `MediaSessionService` and creates ExoPlayer with the custom renderer factory. It enables Media3 audio-focus handling through `setAudioAttributes(..., true)` and pause-on-audio-becoming-noisy through `setHandleAudioBecomingNoisy(true)`. The service persists EQ gains and preamp in private SharedPreferences and restores them on service creation.

The manifest declares media playback foreground-service permissions and service type. It also declares `RECORD_AUDIO` for the Android session Visualizer path. The visualizer can fail to attach, for example when the session ID is not ready or the platform effect is unavailable; the service returns a Boolean rather than treating attachment as guaranteed.

## UI and data boundaries

The current source tree is compact: the primary UI and app coordination live in `MainActivity.kt`, while playback ownership and DSP integration live in `PlaybackService.kt` and the Java audio classes. This is the existing structure, not a claim that the app already has separate domain/data/feature modules or dependency injection.

## Automated checks currently present

`CarDspProcessorTest` contains five JVM tests:

1. Flat-chain signal energy remains within a 2% tolerance for the tested 1 kHz sine wave.
2. A 6 dB boost at the 1 kHz band measurably increases the test tone.
3. Output remains within the digital range for the tested high-level sine wave and preamp setting.
4. Preamp changes ramp rather than jumping immediately.
5. Band and preamp settings are clamped to their configured ranges.

These tests exercise the DSP core, not the Media3 buffer bridge, Android service lifecycle, real device audio routing, Bluetooth, USB, or perceived sound quality.

## Engineering risks and follow-up validation

The following are code-review findings and validation targets, not claims that a runtime failure has already been observed:

- **Concurrent coefficient publication:** UI/service calls can update a filter's volatile target coefficients while the playback thread reads them and advances the ramp. The five coefficients are published as separate fields, so the audio thread can observe a partially updated coefficient set. The ramp counter is also shared. Prefer publishing one immutable coefficient snapshot atomically and letting the audio thread own all active coefficient/ramp state.
- **Sample-rate edge cases:** biquad frequency is capped at 45% of the sample rate, but the 16 kHz band at low sample rates can become a near-Nyquist filter. Add tests at 44.1, 48 and 96 kHz, plus lower supported rates.
- **Channel layouts:** current parity-based channel routing is suitable for mono/stereo assumptions but does not define a surround downmix or per-channel EQ policy. Explicitly validate accepted channel counts and document the policy.
- **PCM bridge tests:** add tests for little/native byte order, partial frames, empty buffers, both encodings, and channel interleaving. Verify the AudioProcessor contract for every input-buffer shape emitted by Media3.
- **Visualizer callback load:** the FFT callback creates a new 48-element array for each capture. Measure callback rate and allocation/GC impact on lower-powered head units; consider a reusable buffer or a bounded handoff to the render thread.
- **Permission and device coverage:** verify RECORD_AUDIO permission behavior, Visualizer availability, Bluetooth route changes, USB removal, audio focus loss, screen-off playback and service recreation on physical devices.
- **Release validation:** CI unit tests run automatically. Debug APK assembly/upload is currently gated behind manual `workflow_dispatch`; a green unit-test run alone does not prove an APK was built.

## Suggested next implementation sequence

1. Make DSP coefficient updates single-snapshot/atomic and keep active filter state owned by the audio thread.
2. Add deterministic DSP tests for stereo isolation, frequency response across sample rates, clipping/limiter behavior and reset behavior.
3. Add direct tests for the PCM bridge, including float and 16-bit buffers.
4. Add device test notes/results for Bluetooth, USB, audio focus, background playback and visualizer permissions.
5. Only then expand DSP features such as parametric EQ, bass processing and stereo controls.
