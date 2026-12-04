package com.faceless.village;

import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.Villager;

/**
 * Villagers talk. What you say to one of them, they remember (see VillagerChat), and when two of them stand together
 * for a while it gets passed on: the next one you meet may already know, and ask you about it. If you're close enough
 * when they do it, you catch a bit of it.
 */
public final class VillageGossip {
    private VillageGossip() {}

    /** Every second: villagers standing together sometimes pass something on. */
    public static void tick(ServerLevel level, Set<Integer> near) {
        RandomSource r = level.getRandom();
        for (int id : near) {
            if (r.nextInt(40) != 0) continue; // (now and then, not every time they pass)
            if (!(level.getEntity(id) instanceof Villager v) || v.isBaby() || v.isSleeping() || v.isTrading()) continue;
            VillagerSoul s = Villagers.soul(v);
            if (s.memories.isEmpty() || s.masked) continue;
            List<Villager> others = level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(5),
                    o -> o != v && !o.isBaby() && !o.isSleeping() && !o.isTrading() && !Villagers.soul(o).masked);
            if (others.isEmpty()) continue;
            Villager o = others.get(r.nextInt(others.size()));
            VillagerSoul.Memory m = s.memories.get(r.nextInt(s.memories.size()));
            VillagerSoul os = Villagers.soul(o);
            if (!os.remember(m.player(), m.said(), s.name, m.day())) continue;
            // they turn to each other; anyone close enough hears a little of it
            v.getLookControl().setLookAt(o, 30, 30);
            o.getLookControl().setLookAt(v, 30, 30);
            for (ServerPlayer p : level.players()) {
                if (p.distanceTo(v) > 9 || p.isSpectator()) continue;
                boolean you = p.getGameProfile().getName().equals(m.player());
                String heard = you ? s.name + ", to " + os.name + ": \"...and " + (r.nextBoolean() ? "then they said" : "they told me") + ", \u2018"
                        + clip(m.said()) + "\u2019...\""
                        : s.name + " whispers something to " + os.name + " about " + m.player() + ".";
                p.displayClientMessage(Component.literal(heard).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
            }
        }
    }

    /** Something they remember about you, brought up when you start talking (sometimes), or null. */
    @Nullable
    public static String recall(ServerPlayer p, VillagerSoul s, int mood) {
        var about = s.about(p.getGameProfile().getName());
        RandomSource r = p.getRandom();
        if (about.isEmpty() || r.nextInt(3) != 0) return null;
        VillagerSoul.Memory m = about.get(r.nextInt(about.size()));
        String q = "\u2018" + clip(m.said()) + "\u2019";
        if (m.from().isEmpty()) {
            String[][] own = {
                    {"You told me " + q + " the other day. I've been thinking about it.", "Back again! Last time you said " + q + ". Did you mean it?"},
                    {"You said " + q + ". I haven't been able to stop thinking about it.", "I remember what you said. " + q + ". Why would you say that?"},
                    {"You said " + q + ". Was that a warning?", "Last time you told me " + q + ". Is that why things are like this?"}};
            String[] pool = own[Math.max(0, Math.min(2, mood))];
            return pool[r.nextInt(pool.length)];
        }
        String[][] heard = {
                {m.from() + " says you told them " + q + ". Is that true?", "I heard what you said to " + m.from() + ". " + q + "? Really?"},
                {m.from() + " told me you said " + q + ". Is that true?", "Everyone's talking about what you told " + m.from() + ". " + q + "... is it true?"},
                {"Is it true? " + m.from() + " says you said " + q + ".", "They're saying you told " + m.from() + " " + q + ". Why would you say that?"}};
        String[] pool = heard[Math.max(0, Math.min(2, mood))];
        return pool[r.nextInt(pool.length)];
    }

    private static String clip(String said) {
        String s = said.trim();
        return s.length() > 70 ? s.substring(0, 67).trim() + "..." : s;
    }
}
