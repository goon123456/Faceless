package com.faceless.effect;

import java.util.Set;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.common.EffectCure;

/**
 * His sickness, as shown on screen (its level is how bad it is; its timer, how long until it eases a stage). What it
 * does is done by haunt/Sickness, every second. Milk doesn't touch it.
 */
public class SicknessEffect extends MobEffect {
    public SicknessEffect(MobEffectCategory category, int color) {
        super(category, color);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
        // nothing cures it but him
    }
}
