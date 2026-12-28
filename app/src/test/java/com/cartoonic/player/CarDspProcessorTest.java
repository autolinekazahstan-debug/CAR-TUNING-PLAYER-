package com.cartoonic.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;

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
    public void leftAndRightFilterStatesDoNotLeakIntoEachOther() {
        CarDspProcessor dsp = new CarDspProcessor();
        dsp.configureSampleRate(SAMPLE_RATE);
        dsp.setBandGainDb(5, 9.0f);

        float leftImpulseOutput = dsp.processSample(0.5f, 0);
        assertTrue(Math.abs(leftImpulseOutput) > 0.01f);

        for (int i = 0; i < 512; i++) {
            float rightOutput = dsp.processSample(0f, 1);
            assertEquals("Left-channel history must not leak into right channel", 0f, rightOutput, 0f);
        }

        CarDspProcessor rightOnly = new CarDspProcessor();
        rightOnly.configureSampleRate(SAMPLE_RATE);
        rightOnly.setBandGainDb(5, 9.0f);
        float rightImpulseOutput = rightOnly.processSample(0.5f, 1);
        assertTrue(Math.abs(rightImpulseOutput) > 0.01f);

        for (int i = 0; i < 512; i++) {
            float leftOutput = rightOnly.processSample(0f, 0);
            assertEquals("Right-channel history must not leak into left channel", 0f, leftOutput, 0f);
        }
    }

    @Test
    public void supportedSampleRatesProduceFiniteOutput() {
        CarDspProcessor dsp = new CarDspProcessor();
        int[] sampleRates = { 44100, 48000, 96000 };
        for (int rate : sampleRates) {
            dsp.configureSampleRate(rate);
            for (int band = 0; band < CarDspProcessor.BANDS; band++) {
                dsp.setBandGainDb(band, 3.0f);
            }
            for (int i = 0; i < 4096; i++) {
                float input = 0.2f * (float) Math.sin(2.0 * Math.PI * 1000.0 * i / rate);
                float output = dsp.processSample(input, i & 1);
                assertTrue("DSP output must be finite at " + rate + " Hz", Float.isFinite(output));
            }
            dsp.reset();
        }
    }

    @Test
    public void oneFrameKeepsItsParameterGenerationAcrossBothChannels() {
        CarDspProcessor dsp = new CarDspProcessor();
        CarDspProcessor reference = new CarDspProcessor();
        CarDspProcessor.FrameParameters captured = dsp.beginFrame();
        CarDspProcessor.FrameParameters referenceFrame = reference.beginFrame();

        // Publish a new full-band parameter generation after the frame snapshot.
        dsp.setBandGainDb(5, 9.0f);
        CarDspProcessor.FrameParameters next = dsp.beginFrame();
        org.junit.Assert.assertNotSame("A parameter update must publish a new immutable generation",
                captured, next);

        float left = dsp.processSample(0.2f, 0, captured);
        float right = dsp.processSample(-0.2f, 1, captured);
        float expectedLeft = reference.processSample(0.2f, 0, referenceFrame);
        float expectedRight = reference.processSample(-0.2f, 1, referenceFrame);

        assertEquals("Left channel must keep the captured frame generation", expectedLeft, left, 0f);
        assertEquals("Right channel must keep the same captured frame generation", expectedRight, right, 0f);
    }

    @Test
    public void changingOneBandKeepsUnchangedBandCoefficientTargets() throws Exception {
        CarDspProcessor dsp = new CarDspProcessor();
        CarDspProcessor.FrameParameters before = dsp.beginFrame();

        Field coefficientsField = CarDspProcessor.FrameParameters.class.getDeclaredField("coefficients");
        coefficientsField.setAccessible(true);
        Object[] beforeCoefficients = (Object[]) coefficientsField.get(before);

        dsp.setBandGainDb(5, 6.0f);
        CarDspProcessor.FrameParameters after = dsp.beginFrame();
        Object[] afterCoefficients = (Object[]) coefficientsField.get(after);

        for (int band = 0; band < CarDspProcessor.BANDS; band++) {
            if (band == 5) {
                assertNotSame("The changed band must publish new coefficients",
                        beforeCoefficients[band], afterCoefficients[band]);
            } else {
                assertSame("Unchanged band " + band + " must keep its coefficient target",
                        beforeCoefficients[band], afterCoefficients[band]);
            }
        }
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
