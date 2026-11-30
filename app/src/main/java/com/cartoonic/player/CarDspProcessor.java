package com.cartoonic.player;

/**
 * Original, allocation-free stereo PCM graphic-EQ core.
 *
 * The real-time processSample path does not synchronize, allocate, or access
 * the UI. Parameter setters publish smoothed biquad targets for the audio
 * thread to apply over the next 256 samples.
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
    private volatile float targetPreamp = 1f;
    private float currentPreamp = 1f;
    private volatile float limiterCeiling = 0.98f;
    private volatile int sampleRate = 48000;

    public CarDspProcessor() {
        for (int i = 0; i < BANDS; i++) {
            left[i] = new Biquad();
            right[i] = new Biquad();
            left[i].configurePeak(sampleRate, CENTER_HZ[i], 1f, 0f);
            right[i].configurePeak(sampleRate, CENTER_HZ[i], 1f, 0f);
        }
    }

    public static float getBandCenterFrequencyHz(int band) {
        checkBand(band);
        return CENTER_HZ[band];
    }

    public synchronized void configureSampleRate(int rate) {
        if (rate <= 0 || rate == sampleRate) return;
        sampleRate = rate;
        float[] currentGains = gainsDb;
        for (int i = 0; i < BANDS; i++) {
            left[i].configurePeak(rate, CENTER_HZ[i], 1f, currentGains[i]);
            right[i].configurePeak(rate, CENTER_HZ[i], 1f, currentGains[i]);
        }
    }

    public synchronized void setBandGainDb(int band, float db) {
        checkBand(band);
        float bounded = clamp(db, -12f, 12f);
        float[] next = gainsDb.clone();
        next[band] = bounded;
        gainsDb = next;
        int rate = sampleRate;
        left[band].configurePeak(rate, CENTER_HZ[band], 1f, bounded);
        right[band].configurePeak(rate, CENTER_HZ[band], 1f, bounded);
    }

    public float getBandGainDb(int band) {
        checkBand(band);
        return gainsDb[band];
    }

    public void setPreampDb(float db) {
        targetPreamp = (float) Math.pow(10.0, clamp(db, -12f, 6f) / 20.0);
    }

    public float getPreampDb() {
        return (float) (20.0 * Math.log10(targetPreamp));
    }

    public void setLimiterCeiling(float ceiling) {
        limiterCeiling = clamp(ceiling, 0.5f, 0.999f);
    }

    public float processSample(float input, int channel) {
        float target = targetPreamp;
        if (Math.abs(target - currentPreamp) > 0.000001f) {
            currentPreamp += (target - currentPreamp) / 256f;
        }
        float value = input * currentPreamp;
        Biquad[] chain = (channel & 1) == 0 ? left : right;
        for (int i = 0; i < BANDS; i++) {
            value = chain[i].process(value);
        }

        float ceiling = limiterCeiling;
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

    private static void checkBand(int band) {
        if (band < 0 || band >= BANDS) throw new IllegalArgumentException("band");
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class Biquad {
        private float b0 = 1f, b1 = 0f, b2 = 0f, a1 = 0f, a2 = 0f;
        private volatile float targetB0 = 1f, targetB1 = 0f, targetB2 = 0f;
        private volatile float targetA1 = 0f, targetA2 = 0f;
        private volatile int rampRemaining = 0;
        private float z1 = 0f, z2 = 0f;

        void configurePeak(int rate, float frequencyHz, float q, float gainDb) {
            if (rate <= 0) return;
            double frequency = Math.min(frequencyHz, rate * 0.45);
            double omega = 2.0 * Math.PI * frequency / rate;
            double cosine = Math.cos(omega);
            double sine = Math.sin(omega);
            double amplitude = Math.pow(10.0, gainDb / 40.0);
            double alpha = sine / (2.0 * Math.max(0.1, q));
            double a0 = 1.0 + alpha / amplitude;

            targetB0 = (float) ((1.0 + alpha * amplitude) / a0);
            targetB1 = (float) ((-2.0 * cosine) / a0);
            targetB2 = (float) ((1.0 - alpha * amplitude) / a0);
            targetA1 = (float) ((-2.0 * cosine) / a0);
            targetA2 = (float) ((1.0 - alpha / amplitude) / a0);
            rampRemaining = 256;
        }

        float process(float input) {
            int remaining = rampRemaining;
            if (remaining > 0) {
                b0 += (targetB0 - b0) / remaining;
                b1 += (targetB1 - b1) / remaining;
                b2 += (targetB2 - b2) / remaining;
                a1 += (targetA1 - a1) / remaining;
                a2 += (targetA2 - a2) / remaining;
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
}
