# Project status — CAR TUNING KZ Player

Last reviewed: 2026-12-26. This status describes source on `main` and the open PCM-contract work on `test/pcm-bridge-contract`.

## Реализовано в main

- Media3 ExoPlayer playback with a foreground MediaSessionService.
- Ten-band graphic EQ, independent left/right filter histories, preamp and soft limiter.
- DSP coefficients are published as immutable snapshots per filter; the audio thread owns filter state and smoothing.
- JVM tests cover flat-chain response, band boost, limiter, preamp ramp, channel-state isolation and finite output at 44.1/48/96 kHz.
- GitHub Actions main run `51839298558` passed JVM tests.

## В работе — branch test/pcm-bridge-contract

- Stronger frame-level consistency: one immutable generation for all ten bands, preamp and limiter is captured once per interleaved PCM frame and reused across every channel in that frame.
- PCM bridge contract tests for PCM16 and float, mono/stereo interleaving, empty buffers and incomplete trailing frames.
- Documentation updated to reflect the exact DSP and PCM bridge guarantees.

## Запланировано

- Manual debug APK build via the existing `workflow_dispatch` gate.
- Real-device audio tests: channel separation, no clicks during EQ changes, USB/Bluetooth route changes, audio focus, background playback and visualizer.
- Profile CPU, allocation/GC rate, latency and thermal load on a lower-powered head unit.
- Explicit policy for multichannel/surround input; current DSP maps even/odd channels to left/right banks rather than implementing a surround downmix.

## Блокеры

- Latest main CI run did **not** build an APK: the manual build, verify and upload steps were skipped because the event was `push`, not `workflow_dispatch`.
- The connected GitHub action interface has no workflow-dispatch operation. Browser-based dispatch was attempted once but Browser Use returned `insufficient_credits`; no repeated retry was attempted.
- No APK artifact is available from run `51839298558`.
- Draft PR #12 CI passed on head `1b605efe81c0b0801935e6beeb573ecb6ccf3305` (run [51853599247](https://github.com/autolinekazahstan-debug/CAR-TUNING-PLAYER-/actions/runs/51853599247)); JVM tests passed. The APK steps were skipped by the manual release gate, so no artifact was produced.
- No physical-device validation has been performed in this workflow.

## Release gate

Do not call the APK ready until the manual workflow produces a downloadable artifact, its checksum/package metadata are recorded, CI is green on the intended commit, and the target device has been tested. Do not create a GitHub Release without explicit approval.
