package com.faceless.village;

import com.faceless.haunt.HauntData;
import com.faceless.haunt.Sickness;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;

/** A village and somebody with a cough (run by FacelessGameTests). Gives back what's wrong, or null. */
public final class UnwellTests {
    private UnwellTests() {}

    private static Villager one(ServerLevel level, BlockPos at, String name, int seed, VillagerProfession job) {
        Villager v = EntityType.VILLAGER.create(level);
        v.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        v.setVillagerData(v.getVillagerData().setProfession(job).setLevel(2));
        VillagerSoul s = v.getData(ModAttachments.VILLAGER);
        s.name = name;
        s.seed = seed;
        s.kind = VillagerSoul.ORDINARY;
        level.addFreshEntity(v);
        return v;
    }

    private static int dropped(ServerLevel level, BlockPos at, net.minecraft.world.item.Item what) {
        return level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(12), e -> e.getItem().is(what)).size();
    }

    /** (The player's stood at {@code at}, with room round about.) */
    @Nullable
    public static String village(ServerPlayer p, BlockPos at) {
        for (String[] pool : Unwell.lines()) for (String l : pool) if (l.isBlank() || l.length() > 175) return "too long, or nothing: " + l;
        ServerLevel level = p.serverLevel();
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        List<Entity> all = new ArrayList<>();
        try {
            Villager smith = one(level, at.offset(3, 0, 0), "Flint", 1, VillagerProfession.TOOLSMITH), farmer = one(level, at.offset(4, 0, 1), "Fern", 2, VillagerProfession.FARMER),
                    cleric = one(level, at.offset(0, 0, 3), "Sage", 3, VillagerProfession.CLERIC);
            all.addAll(List.of(smith, farmer, cleric));
            VillagerSoul ss = Villagers.soul(smith), fs = Villagers.soul(farmer), cs = Villagers.soul(cleric);
            Unwell.clear();
            Unwell.coughed(p, false);
            if (Unwell.knows(ss, p)) return "they've heard a cough from somebody who's well";
            d.sickStage = 1;
            d.sickUntil = now + HauntData.DAY;
            if (Unwell.greeting(p, smith, ss) != null) return "they know before anybody's coughed";
            Unwell.coughed(p, false);
            if (!Unwell.knows(ss, p) || !Unwell.knows(cs, p)) return "they don't hear it";
            if (Nerves.mood(smith) != Nerves.NERVOUS) return "the smith doesn't step back (" + Nerves.mood(smith) + ")";
            if (Nerves.mood(cleric) == Nerves.NERVOUS) return "the cleric steps back";
            // the cleric gives them something, once
            Unwell.tick(p, d, level, now);
            Unwell.tick(p, d, level, now + 20 * 60 * 6);
            if (dropped(level, at, ModItems.BITTER_TONIC.get()) != 1) return "from the cleric: " + dropped(level, at, ModItems.BITTER_TONIC.get());
            if (Unwell.willing(p, cleric, cs)) return "the cleric gives them another straight away";
            if (!List.of(UnwellLines.RECIPE).contains(Unwell.ask(p, cleric, cs))) return "the cleric has nothing left, and doesn't say what goes in it";
            // it goes round: one who's never heard it
            fs.coughs.clear();
            farmer.moveTo(smith.position().add(1, 0, 0));
            for (int i = 0; i < 600 && !Unwell.knows(fs, p); i++) {
                Unwell.tick(p, d, level, now);
            }
            if (!Unwell.knows(fs, p)) return "nobody tells the farmer";
            // where to go for it
            cs.helped.clear();
            boolean sent = false;
            for (int i = 0; i < 60; i++) sent |= Unwell.ask(p, smith, ss).contains("Sage");
            if (!sent) return "the smith never says to ask the cleric";
            String ai = Unwell.known(p, smith, ss);
            if (!ai.contains("ill") || !ai.contains("dandelion")) return "the AI isn't told: " + ai;
            // saved with them
            VillagerSoul back = new VillagerSoul();
            back.deserializeNBT(level.registryAccess(), ss.serializeNBT(level.registryAccess()));
            if (!Unwell.knows(back, p)) return "it isn't saved";
            // well again
            Sickness.cure(p, d);
            if (!List.of(UnwellLines.BETTER).contains(String.valueOf(Unwell.greeting(p, smith, ss)))) return "nobody's glad they're better";
            if (Unwell.greeting(p, smith, ss) != null) return "they say it twice";
            return null;
        } finally {
            Unwell.clear();
            Sickness.cure(p, d);
            all.forEach(Entity::discard);
            level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(12)).forEach(Entity::discard);
        }
    }
}
