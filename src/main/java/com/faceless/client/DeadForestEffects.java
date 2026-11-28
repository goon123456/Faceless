package com.faceless.client;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;

/** No sky, no moon, no stars, no clouds. Just fog. */
public class DeadForestEffects extends DimensionSpecialEffects {
    public DeadForestEffects() {
        super(Float.NaN, false, SkyType.NONE, false, false);
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 fogColor, float brightness) {
        return new Vec3(0.025, 0.025, 0.03);
    }

    @Override
    public boolean isFoggyAt(int x, int y) {
        return true;
    }
}
