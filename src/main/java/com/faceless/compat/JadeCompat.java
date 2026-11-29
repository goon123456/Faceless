package com.faceless.compat;

import net.minecraft.world.entity.EntityType;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade (the "what am I looking at" tooltip) looks straight through him and his things.
 *
 * Only Jade ever loads this class (it finds it by the annotation), so nothing breaks without Jade.
 * Never reference it from anywhere else.
 */
@WailaPlugin
public class JadeCompat implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        for (EntityType<?> type : Unseen.types()) registration.hideTarget(type);
        registration.hideTarget(com.faceless.registry.ModBlocks.BLOOD.get()); // just a stain, nobody's mod
    }
}
