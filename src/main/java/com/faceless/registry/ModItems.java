package com.faceless.registry;

import com.faceless.Faceless;
import com.faceless.item.FlashlightItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Faceless.MODID);

    /** Durability (240) doubles as the battery bar: one point per second of light. */
    public static final DeferredItem<FlashlightItem> FLASHLIGHT = ITEMS.register("flashlight",
            () -> new FlashlightItem(new Item.Properties().stacksTo(1).durability(240)));

    private ModItems() {}
}
