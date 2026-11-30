package com.cartoonic.player;

import android.content.Context;

import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

/** Installs the app-owned DSP after decode and before Android audio output. */
@UnstableApi
public final class CarAudioRenderersFactory extends DefaultRenderersFactory {
    private final CarDspProcessor dsp;

    public CarAudioRenderersFactory(Context context, CarDspProcessor dsp) {
        super(context);
        this.dsp = dsp;
    }

    @Override
    protected AudioSink buildAudioSink(
            Context context,
            boolean enableFloatOutput,
            boolean enableAudioOutputPlaybackParams) {
        AudioProcessor[] processors = { new CarDspAudioProcessor(dsp) };
        return new DefaultAudioSink.Builder(context)
                .setAudioProcessors(processors)
                .setEnableFloatOutput(enableFloatOutput)
                .build();
    }
}
