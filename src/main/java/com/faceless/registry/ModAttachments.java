package com.faceless.registry;

import com.faceless.Faceless;
import com.faceless.haunt.HauntData;
import java.util.function.Supplier;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class ModAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Faceless.MODID);

    /** Per-player haunting progress. Survives death. */
    public static final Supplier<AttachmentType<HauntData>> HAUNT = ATTACHMENTS.register("haunt",
            () -> AttachmentType.serializable(HauntData::new).copyOnDeath().build());

    /** A villager's name, and whether they're secretly one of his (see village/Villagers). Saved with the villager. */
    public static final Supplier<AttachmentType<com.faceless.village.VillagerSoul>> VILLAGER = ATTACHMENTS.register("villager",
            () -> AttachmentType.serializable(com.faceless.village.VillagerSoul::new).build());

    private ModAttachments() {}
}
