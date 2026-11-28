package com.faceless.registry;

import com.faceless.Faceless;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Most sounds are synthesized by tools/GenSounds.java. Heartbeat, teleport, music_box, hum, the tendril sounds, footsteps and twigs are
 * public-domain (CC0) recordings from OpenGameArt, trimmed and mixed (credits in the README).
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, Faceless.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> STATIC_LOOP = register("static_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> DRONE = register("drone");
    public static final DeferredHolder<SoundEvent, SoundEvent> SIGHTING_STING = register("sighting_sting");
    public static final DeferredHolder<SoundEvent, SoundEvent> JUMPSCARE = register("jumpscare");
    public static final DeferredHolder<SoundEvent, SoundEvent> WHISPER = register("whisper");
    public static final DeferredHolder<SoundEvent, SoundEvent> BREATH = register("breath");
    public static final DeferredHolder<SoundEvent, SoundEvent> KNOCK = register("knock");
    public static final DeferredHolder<SoundEvent, SoundEvent> HEARTBEAT = register("heartbeat");
    public static final DeferredHolder<SoundEvent, SoundEvent> TELEPORT = register("teleport");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_BOX = register("music_box");
    public static final DeferredHolder<SoundEvent, SoundEvent> HUM = register("hum");
    public static final DeferredHolder<SoundEvent, SoundEvent> TENDRILS = register("tendrils");
    public static final DeferredHolder<SoundEvent, SoundEvent> TENDRIL_LASH = register("tendril_lash");
    public static final DeferredHolder<SoundEvent, SoundEvent> FOOTSTEP = register("footstep");
    public static final DeferredHolder<SoundEvent, SoundEvent> TWIG = register("twig");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLOOR_CREAK = register("floor_creak");
    public static final DeferredHolder<SoundEvent, SoundEvent> TV_STATIC = register("tv_static");
    public static final DeferredHolder<SoundEvent, SoundEvent> COUGH = register("cough");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Faceless.id(name)));
    }

    private ModSounds() {}
}
