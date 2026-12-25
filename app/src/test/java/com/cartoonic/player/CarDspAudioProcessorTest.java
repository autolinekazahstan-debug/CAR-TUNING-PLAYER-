package com.cartoonic.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.junit.Test;

public final class CarDspAudioProcessorTest {
    private static final int SAMPLE_RATE = 48000;

    @Test
    public void pcm16StereoBridgePreservesInterleavedSamples() throws Exception {
        CarDspAudioProcessor processor = configured(C.ENCODING_PCM_16BIT, 2);
        ByteBuffer input = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder());
        input.putShort((short) 1000);
        input.putShort((short) -1000);
        input.putShort((short) 2000);
        input.putShort((short) -2000);
        input.flip();

        processor.queueInput(input);
        ByteBuffer output = processor.getOutput().order(ByteOrder.nativeOrder());

        assertEquals(8, output.remaining());
        assertEquals(1000, output.getShort());
        assertEquals(-1000, output.getShort());
        assertEquals(2000, output.getShort());
        assertEquals(-2000, output.getShort());
        assertEquals(input.limit(), input.position());
    }

    @Test
    public void floatStereoBridgePreservesInterleavedSamples() throws Exception {
        CarDspAudioProcessor processor = configured(C.ENCODING_PCM_FLOAT, 2);
        ByteBuffer input = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
        input.putFloat(0.25f);
        input.putFloat(-0.25f);
        input.putFloat(0.5f);
        input.putFloat(-0.5f);
        input.flip();

        processor.queueInput(input);
        ByteBuffer output = processor.getOutput().order(ByteOrder.nativeOrder());

        assertEquals(16, output.remaining());
        assertEquals(0.25f, output.getFloat(), 0.0001f);
        assertEquals(-0.25f, output.getFloat(), 0.0001f);
        assertEquals(0.5f, output.getFloat(), 0.0001f);
        assertEquals(-0.5f, output.getFloat(), 0.0001f);
        assertEquals(input.limit(), input.position());
    }

    @Test
    public void incompleteTrailingPcm16FrameIsNotProcessedAsAudio() throws Exception {
        CarDspAudioProcessor processor = configured(C.ENCODING_PCM_16BIT, 2);
        ByteBuffer input = ByteBuffer.allocateDirect(5).order(ByteOrder.nativeOrder());
        input.putShort((short) 1234);
        input.putShort((short) -1234);
        input.put((byte) 0x55);
        input.flip();

        processor.queueInput(input);
        ByteBuffer output = processor.getOutput();

        assertEquals("Only one complete stereo frame should be emitted", 4, output.remaining());
        assertEquals("The trailing byte must be consumed consistently with the processor contract",
                input.limit(), input.position());
    }

    @Test
    public void emptyInputProducesEmptyOutput() throws Exception {
        CarDspAudioProcessor processor = configured(C.ENCODING_PCM_FLOAT, 2);
        ByteBuffer input = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder());

        processor.queueInput(input);

        assertEquals(0, processor.getOutput().remaining());
        assertEquals(0, input.position());
    }

    @Test
    public void monoAndStereoLayoutsAreAcceptedAndProduceFiniteFloatSamples() throws Exception {
        for (int channels : new int[] { 1, 2 }) {
            CarDspAudioProcessor processor = configured(C.ENCODING_PCM_FLOAT, channels);
            ByteBuffer input = ByteBuffer.allocateDirect(4 * channels).order(ByteOrder.nativeOrder());
            for (int channel = 0; channel < channels; channel++) {
                input.putFloat(channel == 0 ? 0.2f : -0.2f);
            }
            input.flip();

            processor.queueInput(input);
            ByteBuffer output = processor.getOutput().order(ByteOrder.nativeOrder());

            for (int i = 0; i < channels; i++) {
                assertTrue(Float.isFinite(output.getFloat()));
            }
        }
    }

    private static CarDspAudioProcessor configured(int encoding, int channels) throws Exception {
        CarDspAudioProcessor processor = new CarDspAudioProcessor(new CarDspProcessor());
        processor.configure(new AudioProcessor.AudioFormat(SAMPLE_RATE, channels, encoding));
        processor.flush();
        return processor;
    }
}
