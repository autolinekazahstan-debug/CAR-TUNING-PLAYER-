package com.cartoonic.player;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Media3 PCM bridge for the CAR TUNING KZ software DSP. */
public final class CarDspAudioProcessor extends BaseAudioProcessor {
    private final CarDspProcessor dsp;
    private int encoding = C.ENCODING_INVALID;
    private int channels;

    public CarDspAudioProcessor(CarDspProcessor dsp) {
        this.dsp = dsp;
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat)
            throws AudioProcessor.UnhandledAudioFormatException {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT
                && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw new AudioProcessor.UnhandledAudioFormatException(inputAudioFormat);
        }
        if (inputAudioFormat.channelCount <= 0) {
            throw new AudioProcessor.UnhandledAudioFormatException(inputAudioFormat);
        }
        encoding = inputAudioFormat.encoding;
        channels = inputAudioFormat.channelCount;
        dsp.configureSampleRate(inputAudioFormat.sampleRate);
        return inputAudioFormat;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int bytesPerSample = encoding == C.ENCODING_PCM_FLOAT ? 4 : 2;
        int remaining = inputBuffer.remaining();
        int frameBytes = bytesPerSample * channels;
        int size = remaining - (remaining % frameBytes);
        ByteBuffer output = replaceOutputBuffer(size).order(ByteOrder.nativeOrder());
        inputBuffer.order(ByteOrder.nativeOrder());

        int sampleIndex = 0;
        if (encoding == C.ENCODING_PCM_FLOAT) {
            while (sampleIndex < size / 4) {
                float input = inputBuffer.getFloat();
                output.putFloat(dsp.processSample(input, sampleIndex % channels));
                sampleIndex++;
            }
        } else {
            while (sampleIndex < size / 2) {
                float input = inputBuffer.getShort() / 32768f;
                float processed = dsp.processSample(input, sampleIndex % channels);
                int pcm = Math.round(Math.max(-1f, Math.min(1f, processed)) * 32767f);
                output.putShort((short) pcm);
                sampleIndex++;
            }
        }

        inputBuffer.position(inputBuffer.position() + (remaining - size));
        output.flip();
    }

    @Override
    protected void onFlush() {
        dsp.reset();
    }

    @Override
    protected void onReset() {
        encoding = C.ENCODING_INVALID;
        channels = 0;
        dsp.reset();
    }
}
