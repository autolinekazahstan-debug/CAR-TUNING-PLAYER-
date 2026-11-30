package com.cartoonic.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class CarDspProcessorTest {
    private static final int SAMPLE_RATE = 48000;

    @Test
    public void flatChainPreservesSignalEnergy() {
        CarDspProcessor dsp = new CarDspProcessor();
        dsp.configureSampleRate(SAMPLE_RATE);
        double inputEnergy = 0.0;
        double outputEnergy = 0.0;

        for (int i = 0; i < SAMPLE_RATE; i++) {
            float input = 0.25f * (float) Math.sin(2.0 * Math.PI * 1000.0 * i / SAMPLE_RATE);
            float output = dsp.processSample(input, 0);
            if (i > 4096) {
                inputEnergy += input * input;
                outputEnergy += output * output;
            }
        }

        double ratio = Math.sqrt(outputEnergy / inputEnergy);
        assertEquals(1.0, ratio, 0.02);
    }

    @Test
    public void selectedBandBoostChangesThePcmSignal() {
        CarDspProcessor dsp = new CarDspProcessor();
        dsp.configureSampleRate(SAMPLE_RATE);
        dsp.setBandGainDb(5, 6.0f);

        double inputEnergy = 0.0;
        double outputEnergy = 0.0;
        for (int i = 0; i < SAMPLE_RATE / 2; i++) {
            float input = 0.1f * (float) Math.sin(2.0 * Math.PI * 1000.0 * i / SAMPLE_RATE);
            float output = dsp.processSample(input, 0);
            if (i > 4096) {
                inputEnergy += input * input;
                outputEnergy += output * output;
            }
        }

        double ratio = Math.sqrt(outputEnergy / inputEnergy);
        assertTrue("A 6 dB boost at the test tone should measurably increase output", ratio > 1.4);
        assertTrue("The test tone must remain below the limiter ceiling", ratio < 2.5);
    }

    @Test
    public void limiterKeepsOutputWithinDigitalRange() {
        CarDspProcessor dsp = new CarDspProcessor();
        dsp.configureSampleRate(SAMPLE_RATE);
        dsp.setPreampDb(6.0f);

        for (int i = 0; i < 10000; i++) {
            float input = 0.99f * (float) Math.sin(2.0 * Math.PI * 1000.0 * i / SAMPLE_RATE);
            float output = dsp.processSample(input, 0);
            assertTrue(Math.abs(output) <= 1.0f);
        }
    }

    @Test
    public void preampChangesAreSmoothedAcrossSamples() {
        CarDspProcessor dsp = new CarDspProcessor();
        dsp.configureSampleRate(SAMPLE_RATE);
        dsp.setPreampDb(6.0f);

        float first = dsp.processSample(0.1f, 0);
        float settled = first;
        for (int i = 0; i < 4096; i++) {
            settled = dsp.processSample(0.1f, 0);
        }

        assertTrue("Preamp should not jump immediately to its final gain", first < 0.12f);
        assertTrue("Preamp should reach its requested gain after the ramp", settled > 0.18f);
    }

    @Test
    public void userGainsAreClampedToSafeRanges() {
        CarDspProcessor dsp = new CarDspProcessor();
        dsp.setBandGainDb(0, 100.0f);
        dsp.setPreampDb(100.0f);

        assertEquals(12.0f, dsp.getBandGainDb(0), 0.0001f);
        assertEquals(6.0f, dsp.getPreampDb(), 0.0001f);
    }
}
