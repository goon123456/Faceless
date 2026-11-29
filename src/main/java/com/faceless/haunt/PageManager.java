package com.faceless.haunt;

import com.faceless.entity.PageEntity;
import com.faceless.network.BlackoutPayload;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.OpenPagePayload;
import com.faceless.network.PageCountPayload;
import com.faceless.network.ScarePayload;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.joml.Vector3f;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Eight pages, one at a time, nailed to trees near you. Take one and he comes sooner.
 * Leave one and it follows you home. Take all eight and he takes you.
 */
public final class PageManager {
    public static final int TOTAL = 8;
    private static final long DAY = HauntData.DAY;

    private PageManager() {}

    record Spot(BlockPos block, Direction face) {}

    /**
     * How far apart pages come: 1 at the default event spacing (5), so about a day between pages;
     * quicker at 1, slower at 20. (Pages used to be slowed down five times as much.)
     */
    static double pace() {
        return Math.max(1, com.faceless.config.FacelessConfig.rarity()) / 5.0;
    }

    /** The next page after one is taken: about a day (at the default spacing). */
    static long nextInterval(RandomSource r) {
        return (long) (((long) (DAY * 0.85) + r.nextInt((int) (DAY * 0.3))) * pace());
    }

    public static void tick(ServerPlayer player, HauntData data, long now) {
        handleTaken(player, data, now);
        syncCounter(player, data);
        if (data.takenAt >= 0 || data.pagesCollected >= TOTAL) return;

        RandomSource rand = player.getRandom();
        if (!data.hasPage) {
            // The first one a minute or two after his haunting starts (once the quiet days are over).
            if (data.nextPage < 0) data.nextPage = now + (long) ((600 + rand.nextInt(1800)) * pace());
            if (now >= data.nextPage && !placeNear(player, data, now)) data.nextPage = now + 600;
            return;
        }

        // A page that exists always exists, whatever the day (it's kept in view by show()).
        if (now - data.pagePlaced > DAY) creepHome(player, data, now);
    }

    /**
     * A waiting page is there for everyone to see, and calls out, whatever else is going on (even
     * during someone's quiet days, if an admin put it there).
     */
    public static void show(ServerPlayer player, HauntData data, long now) {
        if (!data.hasPage) return;
        ensureEntity(player, data);
        beckon(player, data, now);
    }

    /**
     * The page calls to you: a whisper from exactly where it hangs, repeating while you search,
     * and a little ash drifting around it.
     */
    private static void beckon(ServerPlayer player, HauntData data, long now) {
        Vec3 page = Vec3.atCenterOf(new BlockPos(data.pageX, data.pageY, data.pageZ))
                .add(Direction.from3DDataValue(data.pageFace).getStepX() * 0.6, 0,
                        Direction.from3DDataValue(data.pageFace).getStepZ() * 0.6);
        double dist = player.position().distanceTo(page);
        if (player.isCreative()) drawGuideLine(player, page, dist);
        // It calls to whoever is near it (everybody can see it, and anyone can take it).
        List<ServerPlayer> near = new ArrayList<>();
        for (ServerPlayer p : player.serverLevel().players()) if (p.position().distanceTo(page) <= 48) near.add(p);
        if (near.isEmpty()) return;
        for (ServerPlayer p : near) {
            p.serverLevel().sendParticles(p, ParticleTypes.WHITE_ASH, false, page.x, page.y, page.z, 6, 0.4, 0.6, 0.4, 0.01);
        }
        if (now >= data.nextPageWhisper) {
            data.nextPageWhisper = now + 240 + player.getRandom().nextInt(200); // every 12-22 s
            float pitch = 0.85f + player.getRandom().nextFloat() * 0.2f;
            long seed = player.getRandom().nextLong();
            for (ServerPlayer p : near) {
                p.connection.send(new ClientboundSoundPacket(ModSounds.WHISPER, SoundSource.HOSTILE, page.x, page.y, page.z, 2.5f, pitch, seed));
            }
        }
    }

    /** Keeps the corner page counter up to date. Shows once the first page has appeared. */
    public static void syncCounter(ServerPlayer player, HauntData data) {
        // Subtle: no page counter in the corner (the Dead Forest has its own).
        boolean started = (data.pagesCollected > 0 || data.hasPage) && !com.faceless.config.FacelessConfig.subtle();
        int state = data.pagesCollected * 2 + (started ? 1 : 0);
        if (state == data.syncedPageState) return;
        data.syncedPageState = state;
        com.faceless.network.Net.send(player, new PageCountPayload(data.pagesCollected, started));
    }

    private static final DustParticleOptions GUIDE_DUST = new DustParticleOptions(new Vector3f(0.85f, 0.1f, 0.1f), 1.3f);

    /** Testing aid, Creative mode only: a dotted red line from you to the waiting page. */
    static void drawGuideLine(ServerPlayer player, Vec3 page, double dist) {
        Vec3 from = player.getEyePosition().add(0, -0.4, 0);
        Vec3 dir = page.subtract(from).normalize();
        int points = (int) Math.min(dist, 96);
        for (int i = 2; i <= points; i++) {
            Vec3 p = from.add(dir.scale(i));
            player.serverLevel().sendParticles(player, GUIDE_DUST, true, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    // ---------------------------------------------------------------- placing

    public static boolean placeNear(ServerPlayer player, HauntData data, long now) {
        // He leaves them where you go: near one of your places, if he knows one around here.
        BlockPos place = player.getRandom().nextFloat() < 0.7f ? Habits.favouriteNear(data, player.blockPosition(), 80) : null;
        Spot spot = place != null ? find(player.serverLevel(), place, 6, 24, true, player) : null;
        if (spot == null) spot = find(player.serverLevel(), player.blockPosition(), 16, 40, true, player);
        // no trees around here: then any wall
        if (spot == null) spot = find(player.serverLevel(), player.blockPosition(), 8, 32, false, player);
        if (spot == null) return false;
        setPage(player, data, spot, now);
        return true;
    }

    /** An admin chose exactly where: this block face (it has to face open air). */
    public static boolean placeAt(ServerPlayer player, HauntData data, BlockPos block, Direction face, long now) {
        if (face.getAxis().isVertical() || !player.serverLevel().getBlockState(block.relative(face)).isAir()) return false;
        setPage(player, data, new Spot(block.immutable(), face), now);
        return true;
    }

    /** An admin took it down (no page for them until the next one is due). */
    public static void removePage(ServerPlayer player, HauntData data, long now) {
        removeEntity(player);
        data.hasPage = false;
        data.nextPage = now + nextInterval(player.getRandom());
    }

    static void setPage(ServerPlayer player, HauntData data, Spot spot, long now) {
        removeEntity(player);
        data.hasPage = true;
        data.pageX = spot.block().getX();
        data.pageY = spot.block().getY();
        data.pageZ = spot.block().getZ();
        data.pageFace = spot.face().get3DDataValue();
        data.pagePlaced = now;
        data.pageWhispered = false;
        data.nextPageWhisper = 0; // call out right away
        data.nextPage = -1;
    }

    /** Ignored for a day: the page moves halfway to your home. Close enough, and it is pinned near your bed. */
    private static void creepHome(ServerPlayer player, HauntData data, long now) {
        ServerLevel level = player.serverLevel();
        BlockPos page = new BlockPos(data.pageX, data.pageY, data.pageZ);
        if (Torment.isInView(player, Vec3.atCenterOf(page))) return; // never while you're watching

        BlockPos home = home(player);
        double dist = Math.sqrt(page.distSqr(home));
        if (dist <= 10) {
            data.pagePlaced = now; // already at your door; it waits
            return;
        }
        Spot spot;
        if (dist < 32) {
            spot = find(level, home, 2, 8, false, player);
        } else {
            BlockPos mid = new BlockPos((page.getX() + home.getX()) / 2, home.getY(), (page.getZ() + home.getZ()) / 2);
            spot = find(level, mid, 0, 14, true, player);
            if (spot == null) spot = find(level, mid, 0, 14, false, player);
        }
        if (spot != null) setPage(player, data, spot, now);
        else data.pagePlaced = now - DAY + 1200; // try again in a minute
    }

    static BlockPos home(ServerPlayer player) {
        BlockPos respawn = player.getRespawnPosition();
        if (respawn != null && player.getRespawnDimension() == Level.OVERWORLD) return respawn;
        return player.serverLevel().getSharedSpawnPos();
    }

    /** Somewhere on a tree trunk (or, near home, any wall) facing open air, out of your line of sight. */
    @Nullable
    static Spot find(ServerLevel level, BlockPos center, double minR, double maxR, boolean logs, @Nullable ServerPlayer viewer) {
        RandomSource r = level.getRandom();
        List<Direction> dirs = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        for (int attempt = 0; attempt < 160; attempt++) {
            double angle = r.nextDouble() * Math.PI * 2;
            double d = minR + r.nextDouble() * (maxR - minR);
            int x = center.getX() + (int) Math.round(Math.cos(angle) * d);
            int z = center.getZ() + (int) Math.round(Math.sin(angle) * d);
            if (!level.isLoaded(new BlockPos(x, center.getY(), z))) continue;

            BlockPos block = logs ? trunkAt(level, x, z, center.getY()) : wallAt(level, x, z, center.getY());
            if (block == null) continue;

            Collections.shuffle(dirs, new Random(r.nextLong()));
            for (Direction face : dirs) {
                BlockPos front = block.relative(face);
                if (!level.getBlockState(front).isAir()) continue;
                if (!level.getBlockState(block).isFaceSturdy(level, block, face)) continue;
                if (viewer != null && Torment.isInView(viewer, Vec3.atCenterOf(front))) continue;
                return new Spot(block, face);
            }
        }
        return null;
    }

    /** Eye-height log of a tree trunk standing on the ground in this column. */
    @Nullable
    private static BlockPos trunkAt(ServerLevel level, int x, int z, int nearY) {
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        int top = Math.min(surface, nearY + 12);
        for (int y = top; y >= nearY - 12; y--) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState below = level.getBlockState(pos.below());
            if (level.getBlockState(pos).is(BlockTags.LOGS) && !below.is(BlockTags.LOGS) && below.isSolid()) {
                return level.getBlockState(pos.above()).is(BlockTags.LOGS) ? pos.above() : pos;
            }
        }
        return null;
    }

    /** Any solid, non-leaf block about a block above the ground. */
    @Nullable
    private static BlockPos wallAt(ServerLevel level, int x, int z, int nearY) {
        for (int y = nearY + 3; y >= nearY - 3; y--) {
            BlockPos pos = new BlockPos(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.isSolid() && !state.is(BlockTags.LEAVES) && level.getBlockState(pos.above()).isSolid() == state.isSolid()) {
                return pos;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- entity

    private static void ensureEntity(ServerPlayer player, HauntData data) {
        ServerLevel level = player.serverLevel();
        BlockPos block = new BlockPos(data.pageX, data.pageY, data.pageZ);
        if (!level.isLoaded(block)) return;
        // (everybody sees pages: anyone close enough, not just the one it's for)
        if (level.getNearestPlayer(block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5, 96, false) == null) return;
        if (!pagesFor(player, new AABB(block).inflate(2)).isEmpty()) return;

        Direction face = Direction.from3DDataValue(data.pageFace);
        PageEntity page = ModEntities.PAGE.get().create(level);
        if (page == null) return;
        Vec3 c = Vec3.atCenterOf(block).add(face.getStepX() * 0.53, -0.45, face.getStepZ() * 0.53);
        page.moveTo(c.x, c.y, c.z, 0f, 0f);
        page.init(player, face);
        level.addFreshEntity(page);
    }

    private static List<PageEntity> pagesFor(ServerPlayer player, AABB area) {
        // Notes he left you are not story pages: never moved or replaced by them.
        return player.serverLevel().getEntitiesOfClass(PageEntity.class, area, p -> p.isOwner(player) && p.getNote() == null);
    }

    /** He stops leaving pages for you, for good (heartbroken). */
    static void forget(ServerPlayer player, HauntData data) {
        removeEntity(player);
        data.hasPage = false;
        data.pagesCollected = 0;
        data.nextPage = Long.MAX_VALUE;
        syncCounter(player, data);
    }

    /**
     * He answers on a page nailed to a tree (or a wall) near you, somewhere you aren't looking.
     * Nothing is placed in the world: the page is an entity only you can see.
     */
    public static boolean leaveNote(ServerPlayer player, String text) {
        ServerLevel level = player.serverLevel();
        Spot spot = find(level, player.blockPosition(), 5, 18, true, player);
        if (spot == null) spot = find(level, player.blockPosition(), 3, 10, false, player);
        if (spot == null) return false;
        PageEntity page = ModEntities.PAGE.get().create(level);
        if (page == null) return false;
        Vec3 c = Vec3.atCenterOf(spot.block()).add(spot.face().getStepX() * 0.53, -0.45, spot.face().getStepZ() * 0.53);
        page.moveTo(c.x, c.y, c.z, 0f, 0f);
        page.init(player, spot.face());
        page.setNote(text.length() > 1000 ? text.substring(0, 1000) : text);
        level.addFreshEntity(page);
        level.sendParticles(player, ParticleTypes.WHITE_ASH, false, c.x, c.y, c.z, 10, 0.3, 0.5, 0.3, 0.01);
        player.connection.send(new ClientboundSoundPacket(ModSounds.WHISPER, SoundSource.HOSTILE,
                c.x, c.y, c.z, 1.5f, 1.0f, player.getRandom().nextLong()));
        return true;
    }

    private static void removeEntity(ServerPlayer player) {
        pagesFor(player, player.getBoundingBox().inflate(160)).forEach(PageEntity::discard);
    }

    // ---------------------------------------------------------------- collecting

    /**
     * Anyone can take a page (everybody sees them), and it counts for whoever takes it: first come, first
     * served. The one it was left for loses it, and gets another in time.
     */
    public static void collect(ServerPlayer player, PageEntity entity) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (!canTake(data)) {
            com.faceless.config.FacelessConfig.hint(player, Component.literal("It won't come loose. It isn't meant for you.")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        entity.discard();
        ServerPlayer owner = entity.ownerId() == null ? null : player.getServer().getPlayerList().getPlayer(entity.ownerId());
        if (owner != null) {
            HauntData od = owner.getData(ModAttachments.HAUNT);
            if (od.hasPage) {
                od.hasPage = false;
                od.nextPage = now + nextInterval(owner.getRandom());
            }
        }
        if (data.pagesCollected >= TOTAL) return;

        int index = data.pagesCollected;
        data.pagesCollected++;
        com.faceless.ai.Events.note(player, "page", "they took one of your pages (" + data.pagesCollected + " of 8 now)");
        // Every page you take brings him a day closer.
        if (data.firstTick >= 0) data.firstTick -= DAY;
        if (!data.hasPage && data.nextPage >= 0 && data.nextPage != Long.MAX_VALUE) {
            data.nextPage = Math.max(data.nextPage, now + nextInterval(player.getRandom()));
        }

        boolean love = Romance.tier(player).ordinal() >= Romance.Tier.FOND.ordinal();
        com.faceless.network.Net.send(player, new OpenPagePayload(index, love));
        Romance.add(player, 3, love ? "he wrote that one just for you." : "he wanted you to read that.");
        syncCounter(player, data);

        if (data.pagesCollected >= TOTAL) {
            data.takenAt = now + 80; // let them read the last one... briefly
            data.takenStep = 0;
        }
    }

    /** Pages aren't for his proxies, anyone he's done with (or given up on), or anyone already in the woods. */
    static boolean canTake(HauntData data) {
        return !data.proxy && !data.ending.stopsHaunting() && !data.forest.active && data.nextPage != Long.MAX_VALUE;
    }

    // ---------------------------------------------------------------- all eight

    /** All eight taken: his face, then darkness, then the Dead Forest. */
    static void handleTaken(ServerPlayer player, HauntData data, long now) {
        if (data.takenAt < 0 || now < data.takenAt) return;
        if (data.takenStep == 0) {
            com.faceless.network.Net.send(player, new JumpscarePayload(4));
            data.takenStep = 1;
            data.takenAt = now + 35;
            return;
        }
        data.takenAt = -1;
        data.takenStep = 0;
        data.pagesCollected = 0;
        data.hasPage = false;
        data.nextPage = now + DAY;
        removeEntity(player);
        com.faceless.network.Net.send(player, new BlackoutPayload(80));
        DeadForest.enter(player, data);
    }

    /** Places the overworld home position for someone waking up from the forest. */
    static void sendHome(ServerPlayer player) {
        ServerLevel overworld = player.getServer().overworld();
        BlockPos home = home(player);
        double y = player.getRespawnPosition() != null ? home.getY() + 0.6
                : overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, home.getX(), home.getZ());
        player.teleportTo(overworld, home.getX() + 0.5, y, home.getZ() + 0.5, player.getYRot(), 0f);
    }
}
