package com.cartoonic.player;

/**
 * Original, allocation-free stereo PCM graphic-EQ core.
 *
 * The UI publishes one immutable parameter snapshot containing all ten band
 * coefficient tuples. The audio processor captures that snapshot once per PCM
 * frame and uses it for every channel in that frame. Filter history and ramps
 * remain owned by the audio thread.
 */
public final class CarDspProcessor {
    public static final int BANDS = 10;
    private static final float[] CENTER_HZ = {
            31.25f, 62.5f, 125f, 250f, 500f,
            1000f, 2000f, 4000f, 8000f, 16000f
    };

    private final Biquad[] left = new Biquad[BANDS];
    private final Biquad[] right = new Biquad[BANDS];
    private volatile float[] gainsDb = new float[BANDS];
    private volatile int sampleRate = 48000;
    private volatile float targetPreamp = 1f;
    private volatile float limiterCeiling = 0.98f;
    private volatile FrameParameters parameters;

    // Audio-thread-owned ramp state. beginFrame() advances the preamp once,
    // so left and right samples in the same frame use exactly the same gain.
    private float currentPreamp = 1f;
    private float framePreamp = 1f;

    public CarDspProcessor() {
        for (int i = 0; i < BANDS; i++) {
            left[i] = new Biquad();
            right[i] = new Biquad();
        }
        publishParameters();
    }

    public static float getBandCenterFrequencyHz(int band) {
        checkBand(band);
        return CENTER_HZ[band];
    }

    public synchronized void configureSampleRate(int rate) {
        if (rate <= 0 || rate == sampleRate) return;
        sampleRate = rate;
        publishParameters();
    }

    public synchronized void setBandGainDb(int band, float db) {
        checkBand(band);
        float[] next = gainsDb.clone();
        next[band] = clamp(db, -12f, 12f);
        gainsDb = next;
        publishParameters();
    }

    public float getBandGainDb(int band) {
        checkBand(band);
        return gainsDb[band];
    }

    public synchronized void setPreampDb(float db) {
        targetPreamp = (float) Math.pow(10.0, clamp(db, -12f, 6f) / 20.0);
        publishParameters();
    }

    public float getPreampDb() {
        return (float) (20.0 * Math.log10(targetPreamp));
    }

    public synchronized void setLimiterCeiling(float ceiling) {
        limiterCeiling = clamp(ceiling, 0.5f, 0.999f);
        publishParameters();
    }

    /**
     * Captures one immutable generation for a complete interleaved PCM frame.
     * Call once before processing the frame, then pass the returned object to
     * every channel sample in that frame.
     */
    public FrameParameters beginFrame() {
        FrameParameters frame = parameters;
        float target = frame.preamp;
        if (Math.abs(target - currentPreamp) > 0.000001f) {
            currentPreamp += (target - currentPreamp) / 256f;
        }
        framePreamp = currentPreamp;
        return frame;
    }

    /** Convenience path for scalar tests and non-interleaved callers. */
    public float processSample(float input, int channel) {
        return processSample(input, channel, beginFrame());
    }

    public float processSample(float input, int channel, FrameParameters frame) {
        float value = input * framePreamp;
        Biquad[] chain = (channel & 1) == 0 ? left : right;
        for (int i = 0; i < BANDS; i++) {
            value = chain[i].process(value, frame.coefficients[i]);
        }

        float ceiling = frame.limiterCeiling;
        float magnitude = Math.abs(value);
        if (magnitude > ceiling) {
            value = Math.copySign(
                    ceiling + (1f - ceiling)
                            * (float) Math.tanh((magnitude - ceiling) / (1f - ceiling)),
                    value);
        }
        return clamp(value, -1f, 1f);
    }

    /** Called by Media3 when its audio processor is flushed or reset. */
    public void reset() {
        for (int i = 0; i < BANDS; i++) {
            left[i].reset();
            right[i].reset();
        }
    }

    private synchronized void publishParameters() {
        Coefficients[] coefficients = new Coefficients[BANDS];
        int rate = sampleRate;
        float[] gains = gainsDb;
        FrameParameters previous = parameters;
        for (int i = 0; i < BANDS; i++) {
            Coefficients calculated = calculatePeak(rate, CENTER_HZ[i], 1f, gains[i]);
            Coefficients old = previous == null ? null : previous.coefficients[i];
            // Reuse unchanged coefficient objects so unrelated bands do not
            // restart their 256-sample ramp on every UI slider update.
            coefficients[i] = old != null && old.sameAs(calculated) ? old : calculated;
        }
        // The array is created here and never exposed or mutated afterwards.
        parameters = new FrameParameters(coefficients, targetPreamp, limiterCeiling);
    }

    private static Coefficients calculatePeak(int rate, float frequencyHz, float q, float gainDb) {
        if (rate <= 0) return Coefficients.IDENTITY;
        double frequency = Math.min(frequencyHz, rate * 0.45);
        double omega = 2.0 * Math.PI * frequency / rate;
        double cosine = Math.cos(omega);
        double sine = Math.sin(omega);
        double amplitude = Math.pow(10.0, gainDb / 40.0);
        double alpha = sine / (2.0 * Math.max(0.1, q));
        double a0 = 1.0 + alpha / amplitude;
        return new Coefficients(
                (float) ((1.0 + alpha * amplitude) / a0),
                (float) ((-2.0 * cosine) / a0),
                (float) ((1.0 - alpha * amplitude) / a0),
                (float) ((-2.0 * cosine) / a0),
                (float) ((1.0 - alpha / amplitude) / a0));
    }

    private static void checkBand(int band) {
        if (band < 0 || band >= BANDS) throw new IllegalArgumentException("band");
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    public static final class FrameParameters {
        private final Coefficients[] coefficients;
        private final float preamp;
        private final float limiterCeiling;

        private FrameParameters(Coefficients[] coefficients, float preamp, float limiterCeiling) {
            this.coefficients = coefficients;
            this.preamp = preamp;
            this.limiterCeiling = limiterCeiling;
        }
    }

    private static final class Biquad {
        private float b0 = 1f, b1 = 0f, b2 = 0f, a1 = 0f, a2 = 0f;
        private Coefficients activeTarget = Coefficients.IDENTITY;
        private int rampRemaining = 0;
        private float z1 = 0f, z2 = 0f;

        float process(float input, Coefficients requested) {
            if (requested != activeTarget) {
                activeTarget = requested;
                rampRemaining = 256;
            }
            int remaining = rampRemaining;
            if (remaining > 0) {
                b0 += (requested.b0 - b0) / remaining;
                b1 += (requested.b1 - b1) / remaining;
                b2 += (requested.b2 - b2) / remaining;
                a1 += (requested.a1 - a1) / remaining;
                a2 += (requested.a2 - a2) / remaining;
                rampRemaining = remaining - 1;
            }

            float output = b0 * input + z1;
            z1 = b1 * input - a1 * output + z2;
            z2 = b2 * input - a2 * output;
            return output;
        }

        void reset() {
            z1 = 0f;
            z2 = 0f;
        }
    }

    private static final class Coefficients {
        static final Coefficients IDENTITY = new Coefficients(1f, 0f, 0f, 0f, 0f);

        final float b0;
        final float b1;
        final float b2;
        final float a1;
        final float a2;

        Coefficients(float b0, float b1, float b2, float a1, float a2) {
            this.b0 = b0;
            this.b1 = b1;
            this.b2 = b2;
            this.a1 = a1;
            this.a2 = a2;
        }

        boolean sameAs(Coefficients other) {
            return Float.floatToIntBits(b0) == Float.floatToIntBits(other.b0)
                    && Float.floatToIntBits(b1) == Float.floatToIntBits(other.b1)
                    && Float.floatToIntBits(b2) == Float.floatToIntBits(other.b2)
                    && Float.floatToIntBits(a1) == Float.floatToIntBits(other.a1)
                    && Float.floatToIntBits(a2) == Float.floatToIntBits(other.a2);
        }
    }
}
