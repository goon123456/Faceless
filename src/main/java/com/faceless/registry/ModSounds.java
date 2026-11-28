package com.faceless.registry;

import com.faceless.Faceless;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** All sounds are synthesized by tools/GenSounds.java. */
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

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Faceless.id(name)));
    }

    private ModSounds() {}
}
