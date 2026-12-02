package com.faceless.registry;

import com.faceless.Faceless;
import com.faceless.entity.DoppelgangerEntity;
import com.faceless.entity.FacelessEntity;
import com.faceless.entity.PageEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Faceless.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<FacelessEntity>> FACELESS =
            ENTITIES.register("faceless", () -> EntityType.Builder
                    .of(FacelessEntity::new, MobCategory.MONSTER)
                    .sized(0.6f, 3.4f)
                    .eyeHeight(3.1f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("faceless"));

    /** One of his people (see entity/ProxyEntity). */
    public static final DeferredHolder<EntityType<?>, EntityType<com.faceless.entity.ProxyEntity>> PROXY =
            ENTITIES.register("proxy", () -> EntityType.Builder
                    .of(com.faceless.entity.ProxyEntity::new, MobCategory.MONSTER)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f)
                    .clientTrackingRange(10)
                    .build("proxy"));

    public static final DeferredHolder<EntityType<?>, EntityType<com.faceless.entity.FlareEntity>> FLARE =
            ENTITIES.register("flare", () -> EntityType.Builder
                    .<com.faceless.entity.FlareEntity>of(com.faceless.entity.FlareEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .clientTrackingRange(8)
                    .updateInterval(10)
                    .build("flare"));

    public static final DeferredHolder<EntityType<?>, EntityType<PageEntity>> PAGE =
            ENTITIES.register("page", () -> EntityType.Builder
                    .<PageEntity>of(PageEntity::new, MobCategory.MISC)
                    .sized(0.7f, 0.9f)
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(40)
                    .build("page"));

    public static final DeferredHolder<EntityType<?>, EntityType<DoppelgangerEntity>> DOPPELGANGER =
            ENTITIES.register("doppelganger", () -> EntityType.Builder
                    .of(DoppelgangerEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f)
                    .noSummon()
                    .clientTrackingRange(8)
                    .build("doppelganger"));

    public static final DeferredHolder<EntityType<?>, EntityType<com.faceless.entity.RemainsEntity>> REMAINS =
            ENTITIES.register("remains", () -> EntityType.Builder
                    .<com.faceless.entity.RemainsEntity>of(com.faceless.entity.RemainsEntity::new, MobCategory.MISC)
                    .sized(0.8f, 0.4f)
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("remains"));

    /** A body: whatever died, lying where it fell (or hanging, or hooked, or impaled). */
    public static final DeferredHolder<EntityType<?>, EntityType<com.faceless.entity.CorpseEntity>> CORPSE =
            ENTITIES.register("corpse", () -> EntityType.Builder
                    .<com.faceless.entity.CorpseEntity>of(com.faceless.entity.CorpseEntity::new, MobCategory.MISC)
                    .sized(0.9f, 0.45f)
                    .clientTrackingRange(8)
                    .updateInterval(10)
                    .build("corpse"));

    private ModEntities() {}
}
