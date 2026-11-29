package com.faceless.haunt;

import com.faceless.death.BodyLooks;
import com.faceless.entity.FacelessEntity;
import com.faceless.entity.FacelessEntity.Gesture;
import com.faceless.registry.ModEntities;
import com.faceless.world.SpindlyTree;
import com.faceless.world.SpindlyTrees;
import com.faceless.world.SpindlyVictim;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Now and then, when he shows himself at the edge of the trees, he does something with his hands. He waves at you. He
 * beckons you over: walk to him (don't run) and he turns and leads you, always just out of reach, to one of his trees.
 * Or he's standing there holding a child by the hand. Then he turns and walks away into the trees, and the moment he's
 * out of your sight he's gone; run at him and he's gone at once. (What he does is in FacelessEntity.)
 */
public final class Gestures {
    private Gestures() {}

    /** For an ordinary sighting at {@code stage}: what he does with it (most often nothing: he just watches). */
    public static Gesture pick(int stage, RandomSource r) {
        float chance = stage <= 1 ? 0.3f : stage == 2 ? 0.35f : 0.4f;
        if (r.nextFloat() >= chance) return Gesture.NONE;
        float roll = r.nextFloat();
        if (stage <= 1) return roll < 0.55f ? Gesture.WAVE : Gesture.CHILD;
        return roll < 0.35f ? Gesture.WAVE : roll < 0.68f ? Gesture.BECKON : Gesture.CHILD;
    }

    /**
     * Is he free to show himself to {@code player} now? Not while he's already out there; unless it's asked for
     * ({@code forced}) and he's only watching them: then he's simply somewhere else (never in the middle of anything).
     */
    public static boolean makeRoom(ServerPlayer player, boolean forced) {
        var out = player.serverLevel().getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(160), f -> f.isVictim(player));
        if (out.isEmpty()) return true;
        if (!forced || !out.stream().allMatch(FacelessEntity::onlyShowing)) return false;
        out.forEach(FacelessEntity::discard);
        return true;
    }

    /** A child for him to hold by the hand: a baby villager, or a small someone (the mod's kid, or anyone, shrunk). */
    public static CompoundTag child(RandomSource r) {
        if (r.nextFloat() < 0.4f) return BodyLooks.villager(r, true);
        return BodyLooks.person(r.nextFloat() < 0.5f ? "mod:kid" : BodyLooks.randomSkin(r), false, "");
    }

    /**
     * He's at the edge of the trees, doing {@code gesture}. Beckoning, he stands between you and one of his trees (one
     * near enough, or one that's grown somewhere you can't see it); with nowhere to take you, he only waves. True if
     * he's there.
     */
    public static boolean show(ServerPlayer player, int stage, Gesture gesture, boolean forced) {
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD || gesture == Gesture.NONE) return false;
        RandomSource r = player.getRandom();
        BlockPos tree = null;
        Vec3 pos = null;
        if (gesture == Gesture.BECKON) {
            tree = treeFor(player, r);
            if (tree != null) pos = toward(player, tree, r);
            if (pos == null) {
                tree = null;
                if (!forced) gesture = Gesture.WAVE; // nowhere to take you: he only waves
            }
        }
        double near = gesture == Gesture.CHILD ? 20 : 24, far = gesture == Gesture.CHILD ? 34 : 42;
        if (pos == null) pos = SightingFinder.find(player, near, far, !forced, false);
        if (pos == null && forced) pos = SightingFinder.find(player, 14, 40, false, true);
        if (pos == null) return false;
        FacelessEntity him = ModEntities.FACELESS.get().create(level);
        if (him == null) return false;
        him.moveTo(pos.x, pos.y, pos.z, 0f, 0f);
        him.init(player, Math.max(1, stage));
        him.startGesture(gesture, gesture == Gesture.CHILD ? child(r) : null, tree);
        if (!level.addFreshEntity(him)) return false;
        com.faceless.ai.Events.note(player, "seen", switch (gesture) {
            case WAVE -> "you waved to them from the edge of the trees";
            case BECKON -> "you beckoned them into the woods";
            case CHILD -> "you let them see you at the edge of the trees, holding a child by the hand";
            default -> "you showed yourself to them";
        });
        return true;
    }

    /** He's right at {@code pos} doing {@code gesture} (beckoning: toward one of his trees, if there's one to be had). */
    public static boolean showAt(ServerPlayer player, int stage, Gesture gesture, Vec3 pos) {
        return showAt(player, stage, gesture, pos, false);
    }

    /** ...and with {@code demo}, he just keeps at it there for a minute, however close you come. */
    public static boolean showAt(ServerPlayer player, int stage, Gesture gesture, Vec3 pos, boolean demo) {
        return placeAt(player, stage, gesture, pos, demo) != null;
    }

    /** As {@link #showAt}: him, there (or null if he couldn't be). */
    @Nullable
    public static FacelessEntity placeAt(ServerPlayer player, int stage, Gesture gesture, Vec3 pos, boolean demo) {
        ServerLevel level = player.serverLevel();
        RandomSource r = player.getRandom();
        FacelessEntity him = ModEntities.FACELESS.get().create(level);
        if (him == null || gesture == Gesture.NONE) return null;
        him.moveTo(pos.x, pos.y, pos.z, 0f, 0f);
        him.init(player, Math.max(1, stage));
        him.startGesture(gesture, gesture == Gesture.CHILD ? child(r) : null,
                gesture == Gesture.BECKON && !demo ? treeFor(player, r) : null);
        him.setGestureDemo(demo);
        return level.addFreshEntity(him) ? him : null;
    }

    /**
     * One of his trees to lead them to: one already standing 30 to 120 blocks off; or, failing that, one that grows now,
     * 55 to 85 blocks off, somewhere they aren't looking and can't see. Its foot, or null.
     */
    @Nullable
    static BlockPos treeFor(ServerPlayer player, RandomSource r) {
        ServerLevel level = player.serverLevel();
        BlockPos known = SpindlyTrees.nearest(level, player.blockPosition(), 120);
        if (known != null && known.distSqr(player.blockPosition()) > 30 * 30 && level.isLoaded(known)) return known;
        Vec3 eye = player.getEyePosition(), look = player.getViewVector(1f);
        for (int i = 0; i < 40; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 55 + r.nextDouble() * 30;
            int x = player.getBlockX() + (int) Math.round(Math.cos(a) * d), z = player.getBlockZ() + (int) Math.round(Math.sin(a) * d);
            if (!level.isLoaded(new BlockPos(x, player.getBlockY(), z))) continue;
            BlockPos base = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Math.abs(base.getY() - player.getBlockY()) > 16) continue;
            Vec3 mid = Vec3.atCenterOf(base.above(7));
            if (mid.subtract(eye).normalize().dot(look) > 0.3 || SightingFinder.canSee(player, mid)) continue; // (never as they watch)
            SpindlyTree.Grown grown = SpindlyTree.grow(level, base, r, false);
            if (grown == null) continue;
            SpindlyVictim.dress(level, level, grown, r, null);
            SpindlyTrees.remember(level, grown.base());
            return grown.base();
        }
        return null;
    }

    /** Where he stands to beckon: on the way to {@code tree}, 24 to 36 blocks off, where they can see him. */
    @Nullable
    private static Vec3 toward(ServerPlayer player, BlockPos tree, RandomSource r) {
        ServerLevel level = player.serverLevel();
        Vec3 dir = Vec3.atBottomCenterOf(tree).subtract(player.position()).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1) return null;
        dir = dir.normalize();
        double toTree = Vec3.atBottomCenterOf(tree).distanceTo(player.position());
        Vec3 eye = player.getEyePosition(), look = player.getViewVector(1f);
        Vec3 fallback = null;
        for (int i = 0; i < 40; i++) {
            double d = Math.min(toTree - 10, 24 + r.nextDouble() * 12);
            if (d < 14) return null;
            Vec3 w = dir.yRot((r.nextFloat() - 0.5f) * 0.6f).scale(d);
            BlockPos stand = SightingFinder.standingSpot(level, (int) Math.floor(player.getX() + w.x), (int) Math.floor(player.getZ() + w.z),
                    player.getBlockY());
            if (stand == null) continue;
            Vec3 feet = Vec3.atBottomCenterOf(stand);
            if (!SightingFinder.canSee(player, feet.add(0, 2.6, 0)) && !SightingFinder.canSee(player, feet.add(0, 1.4, 0))) continue;
            // (never popping up right in front of their face, if it can be helped)
            if (feet.add(0, 2, 0).subtract(eye).normalize().dot(look) <= 0.75) return feet;
            if (fallback == null) fallback = feet;
        }
        return fallback;
    }
}
