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
    /** A wisp of ground mist, drifting (your side of the game makes them where there's fog: see client/Weather). */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> MIST =
            PARTICLES.register("mist", () -> new SimpleParticleType(true));
    /** A leaf coming down out of a tree, and a mote of dust in lamplight (see client/Drift). */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> LEAF = PARTICLES.register("leaf", () -> new SimpleParticleType(false));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> DUST = PARTICLES.register("dust", () -> new SimpleParticleType(false));
    /** A breath showing in the cold (see client/PlayerBreath). */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> BREATH = PARTICLES.register("breath", () -> new SimpleParticleType(false));
    /** A firefly over the grass on a warm night (see client/FireflyParticle). */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> FIREFLY = PARTICLES.register("firefly", () -> new SimpleParticleType(true));
    /** A moth round a light at night (see client/MothParticle). */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> MOTH = PARTICLES.register("moth", () -> new SimpleParticleType(true));
    /** A drop of rain water hanging from a leaf or an eave, then falling (see client/RainDetail). */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> DRIP =
            PARTICLES.register("drip", () -> new SimpleParticleType(false));
    /** A ring spreading where a raindrop lands on standing water (see block/PuddleBlock). */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> RIPPLE =
            PARTICLES.register("ripple", () -> new SimpleParticleType(false));
    /** A crow, startled up out of a tree (see haunt/Atmosphere). */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> CROW =
            PARTICLES.register("crow", () -> new SimpleParticleType(true));
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> BLOOD_DROP =
            PARTICLES.register("blood_drop", () -> new SimpleParticleType(false));

    private ModParticles() {}
}
