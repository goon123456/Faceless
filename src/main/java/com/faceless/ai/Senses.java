package com.faceless.ai;

import com.faceless.entity.FacelessEntity;
import com.faceless.haunt.Ending;
import com.faceless.haunt.HauntData;
import com.faceless.haunt.Proxy;
import com.faceless.haunt.Him;
import com.faceless.item.MaskItem;
import com.faceless.registry.ModAttachments;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * Everything he can tell about a player at this moment, for both his minds: where they are, the
 * time and the weather, how they are, what's in their hand, who's around, whether he's near them, how
 * far their story has gone, what has happened between them lately, and what he remembers about them.
 */
public final class Senses {
    private Senses() {}

    public record Snapshot(String name, String calledName, Him.Tier tier, boolean proxy, String order,
                           int stage, long days, int pages, boolean pageNear, int escapes, String ending,
                           String dimension, String time, String weather, String biome, String place, boolean home, boolean village,
                           boolean hurt, boolean hungry, String holding, boolean light, boolean masked,
                           List<String> nearbyPlayers, int monsters, boolean himNear, boolean lookingAtHim,
                           List<String> events, List<String> memories, boolean beloved, String heart) {

        /** For the AI: what you (he) know right now, in plain sentences. */
        public String forAI() {
            StringBuilder b = new StringBuilder();
            b.append("- Where they are: ").append(place).append(biome.isEmpty() ? "" : ", in the " + biome).append(" (")
                    .append(dimension).append("), ").append(time).append(weather.equals("clear") ? "" : ", " + weather).append('.');
            if (home) b.append(" They are at home.");
            if (village) b.append(" They are in a village.");
            b.append("\n- They are ").append(hurt ? "hurt" : "unhurt").append(hungry ? " and hungry" : "").append(". In their hand: ")
                    .append(holding.isEmpty() ? "nothing" : holding).append(light ? " (a light; you dislike light)" : "").append('.');
            if (masked) b.append(" They are wearing your mask.");
            b.append("\n- Nearby: ").append(nearbyPlayers.isEmpty() ? "no other players" : String.join(", ", nearbyPlayers))
                    .append(monsters > 0 ? "; monsters close by" : "").append('.');
            b.append("\n- You are ").append(himNear ? lookingAtHim ? "close by, and they are looking right at you"
                    : "close by in the trees, unseen" : "far off; they can't see you").append('.');
            b.append("\n- Their story: ").append(days).append(days == 1 ? " day" : " days").append(" since you found them; how bold you are with them: ")
                    .append(stage).append(" of 3; they have taken ").append(pages).append(" of your 8 pages")
                    .append(pageNear ? " (another is waiting close to them)" : "");
            if (escapes > 0) b.append("; they have escaped your woods ").append(escapes).append(escapes == 1 ? " time" : " times");
            if (!ending.isEmpty()) b.append("; ").append(ending);
            b.append('.');
            if (proxy) b.append("\n- They are your proxy. Your order to them: ").append(order).append('.');
            if (!events.isEmpty()) b.append("\n- Lately: ").append(String.join("; ", events)).append('.');
            if (!memories.isEmpty()) b.append("\n- What you know about them: ").append(String.join("; ", memories)).append('.');
            return b.toString();
        }
    }

    public static Snapshot of(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        ServerLevel level = p.serverLevel();
        long now = p.getServer().overworld().getGameTime();
        BlockPos pos = p.blockPosition();
        boolean overworld = level.dimension() == Level.OVERWORLD;
        String dimension = d.forest.active ? "the dead forest, your woods" : overworld ? "the overworld"
                : level.dimension() == Level.NETHER ? "the nether" : level.dimension() == Level.END ? "the end" : "somewhere far away";

        long dayTime = level.getDayTime() % 24000;
        String time = !overworld ? "no day or night here" : dayTime < 1000 || dayTime >= 23000 ? "dawn" : dayTime < 11500 ? "day"
                : dayTime < 13500 ? "dusk" : "night";
        boolean sky = level.canSeeSky(pos.above());
        String weather = !overworld ? "clear" : level.isThundering() ? "a thunderstorm" : level.isRaining() ? "raining" : "clear";
        String biome = level.getBiome(pos).unwrapKey().map(k -> k.location().getPath().replace('_', ' ')).orElse("");
        String place = p.isInWater() ? "in the water" : sky ? "out in the open" : p.getY() < 50 ? "underground" : "indoors, under a roof";
        BlockPos respawn = p.getRespawnPosition();
        boolean home = respawn != null && p.getRespawnDimension() == level.dimension() && respawn.distSqr(pos) < 24 * 24;
        boolean village = overworld && level.isCloseToVillage(pos, 2);

        ItemStack hand = p.getMainHandItem();
        String holding = hand.isEmpty() ? "" : hand.getHoverName().getString().toLowerCase(Locale.ROOT);
        boolean light = isLight(hand) || isLight(p.getOffhandItem());

        List<String> others = new ArrayList<>();
        for (ServerPlayer o : level.players()) {
            if (o != p && !o.isSpectator() && o.distanceToSqr(p) < 48 * 48) others.add(o.getGameProfile().getName());
        }
        int monsters = level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16), m -> m instanceof Enemy
                && !(m instanceof FacelessEntity)).size();
        List<FacelessEntity> him = level.getEntitiesOfClass(FacelessEntity.class, p.getBoundingBox().inflate(64), f -> f.isVictim(p));
        boolean looking = false;
        for (FacelessEntity f : him) looking |= FacelessEntity.isLookedAtBy(p, f);

        String order = "";
        if (d.proxy) {
            Proxy.Mission m = Proxy.Mission.byName(d.missionType);
            order = m == null ? "nothing yet; they are waiting for your next order"
                    : Proxy.orderFor(d) + (m == Proxy.Mission.CUSTOM ? "" : " (" + d.missionProgress + " of " + d.missionGoal + " done)")
                    + (com.faceless.haunt.Partners.with(d) == null ? "" : "; you sent " + com.faceless.haunt.Partners.with(d).name + " with them");
        }
        String ending = switch (d.ending) {
            case PUT_ON_TREE -> "they fought you, so you put them on your tree; they can only watch now";
            case BECOMING_HIS -> "they had no way out of your woods the fourth time; they wear your mask now, and it doesn't come off";
            case SET_FREE -> "they were your proxy until someone else took the mask from them; you have no more use for them";
            default -> "";
        };

        List<String> events = new ArrayList<>();
        for (Events.Event e : Events.recent(p)) events.add(e.text() + " (" + Events.ago(now - e.at()) + ")");
        String called = Memories.calledBy(p);
        // where they stand with you, and anything about this moment worth knowing
        List<String> known = new ArrayList<>(Memories.describe(p));
        known.add(switch (Him.standing(d)) {
            case MARKED -> "right now you mean to kill them, tonight if you can";
            case HUNTED -> "right now you are hunting them, and you want them to know it";
            case HATED -> "right now you hate them";
            case DISLIKED -> "right now you dislike them, and it shows in how short you are with them";
            case NOTICED -> "they have started to annoy you";
            case WARY -> "you feel nothing much about them yet; you are watching";
            case TOLERATED -> "they have been of some use to you, so you tolerate them (this is not fondness)";
            case USEFUL -> "they are useful to you, and you speak to them as someone speaks to a tool that works";
        });
        if (overworld && com.faceless.world.Woods.in(p)) place += ", inside your own woods, where you are strongest";
        if (overworld && com.faceless.world.Wards.covers(level, pos)) {
            place += ", inside something that keeps you out for now (burning incense, a line of salt or a charm on the wall; it will run out)";
        }
        if (com.faceless.voice.VoiceLures.luring(p)) known.add("at this moment you are calling to them from the trees in a friend's voice");

        return new Snapshot(p.getGameProfile().getName(), called == null ? "" : called, Him.tier(p),
                d.proxy, order, d.stage(now), d.daysHaunted(now), d.pagesCollected,
                d.hasPage && pos.distSqr(new BlockPos(d.pageX, d.pageY, d.pageZ)) < 48 * 48, d.escapes, ending,
                dimension, time, weather, biome, place, home, village,
                p.getHealth() <= 6f, p.getFoodData().getFoodLevel() <= 6, holding, light, MaskItem.wearing(p),
                others, monsters, !him.isEmpty(), looking, events, known, d.beloved, com.faceless.haunt.HisHeart.brief(p));
    }

    static boolean isLight(ItemStack stack) {
        return stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH) || stack.is(Items.LANTERN) || stack.is(Items.SOUL_LANTERN)
                || stack.is(com.faceless.registry.ModItems.FLASHLIGHT.get());
    }
}
