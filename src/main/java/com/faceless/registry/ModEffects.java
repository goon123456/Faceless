package com.faceless.registry;

import com.faceless.Faceless;
import com.faceless.effect.SicknessEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEffects {
    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Faceless.MODID);

    /** His proxies' sickness (see haunt/Sickness). */
    public static final DeferredHolder<MobEffect, SicknessEffect> SICKNESS = EFFECTS.register("sickness",
            () -> new SicknessEffect(MobEffectCategory.HARMFUL, 0x5C0B0B));
    /** A proxy who's gone too long without blood (see haunt/Thirst). */
    public static final DeferredHolder<MobEffect, SicknessEffect> CRAVING = EFFECTS.register("craving",
            () -> new SicknessEffect(MobEffectCategory.HARMFUL, 0x8A1010));

    private ModEffects() {}
}
