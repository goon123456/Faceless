package com.faceless.client;

import com.faceless.registry.ModSounds;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** The hiss that goes with the visual static. Its volume follows the static level. */
public class StaticLoopSound extends AbstractTickableSoundInstance {
    private int silentTicks;

    public StaticLoopSound() {
        super(ModSounds.STATIC_LOOP.get(), SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01f;
        this.relative = true;
        this.attenuation = SoundInstance.Attenuation.NONE;
    }

    @Override
    public void tick() {
        float level = StaticEffect.level();
        volume = Math.min(1f, level * 0.9f);
        if (level <= 0.005f) {
            if (++silentTicks > 40) stop();
        } else {
            silentTicks = 0;
        }
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
