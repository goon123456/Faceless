package com.faceless.registry;

import com.faceless.Faceless;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The mod's own tab in the creative inventory: every item and block, in one place. */
public final class ModTabs {
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Faceless.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> FACELESS = TABS.register("faceless",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.faceless"))
                    .icon(() -> new ItemStack(ModBlocks.DEAD_LOG.get()))
                    .displayItems((params, out) -> {
                        out.accept(ModItems.FLASHLIGHT.get());
                        out.accept(ModItems.KNIFE.get());
                        out.accept(ModItems.MASK.get());
                        out.accept(ModItems.HOOD.get());
                        for (int c = 1; c < com.faceless.item.HoodItem.COLOURS.length; c++) {
                            out.accept(com.faceless.item.HoodItem.coloured(new ItemStack(ModItems.HOOD.get()), c));
                        }
                        out.accept(ModItems.CHARCOAL.get());
                        out.accept(ModItems.JOURNAL.get());
                        out.accept(ModItems.CAMCORDER.get());
                        out.accept(ModItems.WALKIE_TALKIE.get());
                        out.accept(ModItems.BATTERY.get());
                        out.accept(ModItems.FLARE.get());
                        out.accept(ModItems.BLOOD_BOTTLE.get());
                        out.accept(ModItems.BLOOD_BUCKET.get());
                        out.accept(ModItems.INCENSE.get());
                        out.accept(ModItems.BLACK_BOTTLE.get());
                        out.accept(ModItems.HERB_BOTTLE.get());
                        out.accept(ModItems.BITTER_TONIC.get());
                        for (var block : ModBlocks.WITH_ITEMS) out.accept(block.get());
                    })
                    .build());

    private ModTabs() {}
}
