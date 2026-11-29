package com.faceless.registry;

import com.faceless.Faceless;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, Faceless.MODID);

    /** A drop of blood: flies, falls, and is gone when it lands. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> BLOOD_DROP =
            PARTICLES.register("blood_drop", () -> new SimpleParticleType(false));

    private ModParticles() {}
}
