package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.entity.DoppelgangerEntity;
import com.faceless.entity.FacelessEntity;
import com.faceless.entity.PageEntity;
import com.faceless.network.BlackoutPayload;
import com.faceless.network.ForestHudPayload;
import com.faceless.network.JumpscarePayload;
import com.faceless.network.ScarePayload;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModDimensions;
import com.faceless.registry.ModEntities;
import com.faceless.item.FlashlightItem;
import com.faceless.registry.ModItems;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import com.faceless.registry.ModSounds;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Dead Forest: 300x300 blocks of bare trees and fog that loops back on itself.
 * Find eight pages by flashlight while he closes in. Then find the door.
 */
public final class DeadForest {
    /** The forest runs from -HALF to +HALF on both axes, then wraps around. */
    public static final int HALF = 150;
    /** Ground level of the flat forest floor (layers: 1 bedrock + 60 dirt + 1 coarse dirt). */
    public static final int FLOOR = 62;
    public static final int MAX_BATTERY = 20 * 240; // four minutes of light
    private static final int BATTERY_PER_PAGE = 20 * 90;

    /** The lights each player's flashlight beam currently has burning. */
    private static final Map<UUID, List<BeamLight>> BEAM = new HashMap<>();

    private DeadForest() {}

    public static boolean isForest(Level level) {
        return level.dimension() == ModDimensions.DEAD_FOREST;
    }

    @Nullable
    public static ServerLevel level(MinecraftServer server) {
        return server.getLevel(ModDimensions.DEAD_FOREST);
    }

    // ================================================================ entering

    public static boolean enter(ServerPlayer player, HauntData data) {
        ServerLevel forest = level(player.getServer());
        if (forest == null) {
            Faceless.LOGGER.error("Dead Forest dimension is missing; is the mod's data pack loaded?");
            return false;
        }
        ForestState f = data.forest;
        RandomSource rand = player.getRandom();
        long now = player.getServer().overworld().getGameTime();

        if (!f.active) {
            f.reset();
            f.active = true;
            f.battery = MAX_BATTERY;
            // You bring nothing. Your things wait for you, if you come back.
            f.stash = player.getInventory().save(new net.minecraft.nbt.ListTag());
            player.getInventory().clearContent();
            // All you get is a flashlight, already on, in your hand.
            ItemStack light = new ItemStack(ModItems.FLASHLIGHT.get());
            FlashlightItem.setOn(light, true);
            player.getInventory().setItem(0, light);
            player.getInventory().selected = 0;
            player.connection.send(new ClientboundSetCarriedItemPacket(0));
            pickPageSpots(f, rand);
            com.faceless.ai.Events.note(player, "woods", "you took them into your woods, the dead forest");
        }
        f.pendingExit = 0;
        f.hunterAt = now + 600; // he arrives after 30 s, or the moment you take a page
        f.nextAmbient = now + 200;
        f.nextDoppel = now + 900 + rand.nextInt(600);
        f.syncedHud = -1;

        BlockPos start = randomStandingSpot(forest, rand);
        player.teleportTo(forest, start.getX() + 0.5, start.getY(), start.getZ() + 0.5, rand.nextFloat() * 360f, 0f);
        com.faceless.config.FacelessConfig.hint(player, Component.literal("Find the pages.").withStyle(ChatFormatting.GRAY));
        return true;
    }

    private static void pickPageSpots(ForestState f, RandomSource rand) {
        int placed = 0;
        double minGap = 60;
        for (int attempt = 0; placed < ForestState.PAGES && attempt < 2000; attempt++) {
            if (attempt % 300 == 299) minGap *= 0.8; // relax if crowded
            int x = rand.nextInt(HALF * 2 - 30) - (HALF - 15);
            int z = rand.nextInt(HALF * 2 - 30) - (HALF - 15);
            boolean ok = true;
            for (int i = 0; i < placed && ok; i++) {
                ok = Math.hypot(f.spotX[i] - x, f.spotZ[i] - z) >= minGap;
            }
            if (!ok) continue;
            f.spotX[placed] = x;
            f.spotZ[placed] = z;
            f.resY[placed] = -1;
            placed++;
        }
    }

    private static BlockPos randomStandingSpot(ServerLevel level, RandomSource rand) {
        for (int i = 0; i < 60; i++) {
            BlockPos pos = new BlockPos(rand.nextInt(HALF * 2 - 40) - (HALF - 20), FLOOR, rand.nextInt(HALF * 2 - 40) - (HALF - 20));
            if (clear(level, pos)) return pos;
        }
        return new BlockPos(0, FLOOR, 0);
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).canBeReplaced() && level.getBlockState(pos.above()).canBeReplaced();
    }

    // ================================================================ every tick

    /** Called every tick for players who are (or were just) in the forest. */
    public static void tick(ServerPlayer player, HauntData data, long now) {
        ForestState f = data.forest;
        if (f.pendingExit != 0 && now >= f.pendingAt) {
            finish(player, data, f.pendingExit == 2);
            return;
        }
        if (!f.active) return;

        boolean taken = data.ending == Ending.TAKEN;
        if (!isForest(player.level())) {
            if (taken) {
                returnTaken(player, f); // there's no leaving any more
                return;
            }
            // Left without the door (died, or was moved out some other way): counts as caught, quietly.
            if (f.pendingExit == 0) finish(player, data, false);
            return;
        }
        if (taken) f.battery = MAX_BATTERY; // he keeps your light on for you

        wrapAround(player);
        // The battery only drains while the flashlight is on and in your hand.
        if (f.battery > 0 && !player.isCreative() && f.pendingExit == 0 && holdingLitFlashlight(player)) f.battery--;
        if (player.tickCount % 2 == 0) updateFlashlight(player, f);
        if (f.exitOpen && f.pendingExit == 0) checkExit(player, f, now);
        footsteps(player, f, now);

        if (player.tickCount % 20 != 0) return;
        ServerLevel level = player.serverLevel();
        sprintNoise(player, f);
        tendPages(player, f);
        ensureHunter(player, f, now);
        ambience(player, f, now);
        if (!taken) maybeDoppelganger(player, f, now);
        if (f.exitOpen) humFromExit(player, f, now);
        if (player.isCreative()) guide(player, f);
        FlashlightItem.showBattery(player, f.battery, MAX_BATTERY);
        syncHud(player, f);
    }

    // ================================================================ pages

    private static void tendPages(ServerPlayer player, ForestState f) {
        ServerLevel level = player.serverLevel();
        for (int i = 0; i < ForestState.PAGES; i++) {
            if (f.isTaken(i)) continue;
            double dx = f.spotX[i] - player.getX(), dz = f.spotZ[i] - player.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 64) continue;

            if (f.resY[i] < 0) resolvePage(level, f, i, player.getRandom());
            if (f.resY[i] < 0) continue;

            BlockPos block = new BlockPos(f.resX[i], f.resY[i], f.resZ[i]);
            Direction face = Direction.from3DDataValue(f.resFace[i]);
            final int index = i;
            List<PageEntity> existing = level.getEntitiesOfClass(PageEntity.class, new AABB(block).inflate(2),
                    p -> p.isOwner(player) && p.getForestIndex() == index);
            if (existing.isEmpty()) {
                PageEntity page = ModEntities.PAGE.get().create(level);
                if (page != null) {
                    Vec3 c = Vec3.atCenterOf(block).add(face.getStepX() * 0.53, -0.45, face.getStepZ() * 0.53);
                    page.moveTo(c.x, c.y, c.z, 0f, 0f);
                    page.init(player, face);
                    page.setForestIndex(i);
                    level.addFreshEntity(page);
                }
            }
            if (dist < 32) {
                Vec3 at = Vec3.atCenterOf(block).add(face.getStepX() * 0.7, 0, face.getStepZ() * 0.7);
                level.sendParticles(player, ParticleTypes.WHITE_ASH, false, at.x, at.y, at.z, 5, 0.4, 0.6, 0.4, 0.01);
            }
        }
    }

    /** Find a real trunk near the planned spot; failing that, raise a dead stump to pin it to. */
    private static void resolvePage(ServerLevel level, ForestState f, int i, RandomSource rand) {
        BlockPos center = new BlockPos(f.spotX[i], FLOOR, f.spotZ[i]);
        if (!level.isLoaded(center)) return;
        PageManager.Spot spot = PageManager.find(level, center, 0, 10, true, null);
        if (spot == null) {
            BlockState log = Blocks.DARK_OAK_LOG.defaultBlockState();
            for (int y = 0; y < 3; y++) level.setBlock(center.above(y), log, Block.UPDATE_ALL);
            Direction face = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
            level.setBlock(center.above(1).relative(face), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            spot = new PageManager.Spot(center.above(1), face);
        }
        f.resX[i] = spot.block().getX();
        f.resY[i] = spot.block().getY();
        f.resZ[i] = spot.block().getZ();
        f.resFace[i] = spot.face().get3DDataValue();
    }

    public static void collectPage(ServerPlayer player, PageEntity page) {
        page.discard();
        HauntData data = player.getData(ModAttachments.HAUNT);
        ForestState f = data.forest;
        int i = page.getForestIndex();
        if (!f.active || i < 0 || i >= ForestState.PAGES || f.isTaken(i) || f.pendingExit != 0) return;

        f.takenMask |= 1 << i;
        f.pages++;
        f.battery = Math.min(MAX_BATTERY, f.battery + BATTERY_PER_PAGE);
        player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1f, 0.8f);
        com.faceless.config.FacelessConfig.hint(player, Component.literal("Pages " + f.pages + "/" + ForestState.PAGES)
                .withStyle(ChatFormatting.GRAY));

        long now = player.getServer().overworld().getGameTime();
        FacelessEntity hunter = hunterFor(player);
        if (hunter == null) {
            f.hunterAt = now; // the first page wakes him
        } else {
            hunterStep(hunter, player, f.pages, hunter.distanceTo(player)); // every page draws him closer
        }

        if (f.pages >= ForestState.PAGES) openExit(player, f);
        syncHud(player, f);
    }

    // ================================================================ the door

    private static void openExit(ServerPlayer player, ForestState f) {
        RandomSource rand = player.getRandom();
        BlockPos door = null;
        for (int attempt = 0; attempt < 40 && door == null; attempt++) {
            double angle = rand.nextDouble() * Math.PI * 2, d = 50 + rand.nextDouble() * 40;
            int x = (int) (player.getX() + Math.cos(angle) * d), z = (int) (player.getZ() + Math.sin(angle) * d);
            if (Math.abs(x) < HALF - 8 && Math.abs(z) < HALF - 8) door = new BlockPos(x, FLOOR, z);
        }
        if (door == null) door = new BlockPos(0, FLOOR, 0);
        openExitAt(player, f, door);
    }

    /** An admin lets them out the easy way: the door stands just in front of them. */
    public static boolean openExitNear(ServerPlayer player, ForestState f) {
        if (!f.active) return false;
        if (f.exitOpen) {
            // the old doorway goes dark (only one way out)
            BlockPos old = new BlockPos(f.exitX, f.exitY, f.exitZ);
            for (int y = 0; y < 3; y++) {
                if (player.serverLevel().getBlockState(old.above(y)).is(Blocks.LIGHT)) {
                    player.serverLevel().setBlock(old.above(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
        net.minecraft.world.phys.Vec3 ahead = player.getViewVector(1f).multiply(1, 0, 1);
        if (ahead.lengthSqr() < 1e-4) ahead = new net.minecraft.world.phys.Vec3(0, 0, 1);
        ahead = ahead.normalize().scale(6);
        int x = Mth.clamp((int) Math.floor(player.getX() + ahead.x), -HALF + 8, HALF - 8);
        int z = Mth.clamp((int) Math.floor(player.getZ() + ahead.z), -HALF + 8, HALF - 8);
        openExitAt(player, f, new BlockPos(x, FLOOR, z));
        syncHud(player, f);
        return true;
    }

    private static void openExitAt(ServerPlayer player, ForestState f, BlockPos door) {
        ServerLevel level = player.serverLevel();

        // Clear a little space and stand a lone door frame in the trees, light pouring out of it.
        for (BlockPos p : BlockPos.betweenClosed(door.offset(-2, 0, -2), door.offset(2, 5, 2))) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        BlockState post = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
        BlockState beam = post.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        for (int y = 0; y < 4; y++) {
            level.setBlock(door.offset(-1, y, 0), post, Block.UPDATE_ALL);
            level.setBlock(door.offset(1, y, 0), post, Block.UPDATE_ALL);
        }
        level.setBlock(door.offset(0, 3, 0), beam, Block.UPDATE_ALL);
        for (int y = 0; y < 3; y++) {
            level.setBlock(door.above(y), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15), Block.UPDATE_ALL);
        }

        f.exitOpen = true;
        f.exitX = door.getX();
        f.exitY = door.getY();
        f.exitZ = door.getZ();
        f.nextHum = 0;
        com.faceless.config.FacelessConfig.hint(player, Component.literal("Somewhere, a door has opened.")
                .withStyle(ChatFormatting.WHITE));
    }

    /** Testing: open the door now, as if all eight pages were found. */
    public static void forceExit(ServerPlayer player, ForestState f) {
        f.pages = ForestState.PAGES;
        f.takenMask = 0xFF;
        openExit(player, f);
        syncHud(player, f);
    }

    private static void humFromExit(ServerPlayer player, ForestState f, long now) {
        ServerLevel level = player.serverLevel();
        double x = f.exitX + 0.5, y = f.exitY + 1.2, z = f.exitZ + 0.5;
        level.sendParticles(player, ParticleTypes.END_ROD, true, x, y, z, 8, 0.3, 0.8, 0.3, 0.02);
        if (now >= f.nextHum) {
            f.nextHum = now + 60;
            player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.BEACON_AMBIENT),
                    SoundSource.AMBIENT, x, y, z, 4f, 0.6f, player.getRandom().nextLong()));
        }
    }

    private static void checkExit(ServerPlayer player, ForestState f, long now) {
        double dx = player.getX() - (f.exitX + 0.5), dz = player.getZ() - (f.exitZ + 0.5);
        if (dx * dx + dz * dz < 1.0 && Math.abs(player.getY() - f.exitY) < 2.5) {
            // He's waiting at the door.
            if (Endings.atDoor(player, player.getData(ModAttachments.HAUNT))) return;
            f.pendingExit = 2;
            f.pendingAt = now + 8;
            com.faceless.network.Net.send(player, new BlackoutPayload(90));
        }
    }

    // ================================================================ taken

    /** Taken: the door is gone for good, and every page is already found. */
    public static void closeDoor(ServerPlayer player, ForestState f) {
        if (f.exitOpen) {
            ServerLevel level = level(player.getServer());
            if (level != null) {
                BlockPos door = new BlockPos(f.exitX, f.exitY, f.exitZ);
                for (int y = 0; y < 3; y++) {
                    if (level.getBlockState(door.above(y)).is(Blocks.LIGHT)) {
                        level.setBlock(door.above(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
        }
        f.exitOpen = false;
        f.pages = ForestState.PAGES;
        f.takenMask = 0xFF;
        f.pendingExit = 0;
        f.confessing = false;
        f.battery = MAX_BATTERY;
        level(player.getServer()).getEntitiesOfClass(PageEntity.class,
                new AABB(-HALF - 64, 0, -HALF - 64, HALF + 64, 128, HALF + 64), p -> p.isOwner(player)).forEach(PageEntity::discard);
        syncHud(player, f);
    }

    /** A taken player who left somehow (died, mostly) is brought straight back, with a fresh light. */
    private static void returnTaken(ServerPlayer player, ForestState f) {
        ServerLevel forest = level(player.getServer());
        if (forest == null || !player.isAlive()) return;
        if (!player.getInventory().hasAnyMatching(s -> s.is(ModItems.FLASHLIGHT.get()))) {
            ItemStack light = new ItemStack(ModItems.FLASHLIGHT.get());
            FlashlightItem.setOn(light, true);
            if (!player.getInventory().add(light)) player.drop(light, false);
        }
        BlockPos start = randomStandingSpot(forest, player.getRandom());
        player.teleportTo(forest, start.getX() + 0.5, start.getY(), start.getZ() + 0.5, player.getRandom().nextFloat() * 360f, 0f);
        player.displayClientMessage(Component.literal("welcome home.").withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
    }

    // ================================================================ caught / escaped

    public static void caught(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        ForestState f = data.forest;
        if (!f.active || f.pendingExit != 0 || f.confessing || data.ending == Ending.TAKEN) return;
        f.pendingExit = 1;
        f.pendingAt = player.getServer().overworld().getGameTime() + 35;
        com.faceless.network.Net.send(player, new JumpscarePayload(5));
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 6, false, false));
    }

    /** Leave the forest: home, and either your things back (escaped) or nothing at all (caught). */
    public static void finish(ServerPlayer player, HauntData data, boolean escaped) {
        finish(player, data, escaped, false);
    }

    /** {@code ending}: leaving because the story ended; the ending card says the rest. */
    public static void finish(ServerPlayer player, HauntData data, boolean escaped, boolean ending) {
        ForestState f = data.forest;
        clearLight(player);
        ServerLevel forest = level(player.getServer());
        if (forest != null) {
            AABB everywhere = new AABB(-HALF - 64, 0, -HALF - 64, HALF + 64, 128, HALF + 64);
            forest.getEntitiesOfClass(PageEntity.class, everywhere, p -> p.isOwner(player)).forEach(PageEntity::discard);
            forest.getEntitiesOfClass(FacelessEntity.class, everywhere, e -> e.isVictim(player)).forEach(FacelessEntity::discard);
            forest.getEntitiesOfClass(DoppelgangerEntity.class, everywhere, e -> e.isVictim(player)).forEach(DoppelgangerEntity::discard);
        }

        long now = player.getServer().overworld().getGameTime();
        com.faceless.network.Net.send(player, new BlackoutPayload(escaped ? 80 : 140));
        if (isForest(player.level())) PageManager.sendHome(player);

        if (escaped) {
            player.getInventory().clearContent();
            if (f.stash != null) player.getInventory().load(f.stash);
            if (!ending) {
                player.sendSystemMessage(Component.literal("You wake up at home. For now.")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
            // He lets you go. He remembers you.
            data.escapes++;
            com.faceless.ai.Events.note(player, "escaped", "they escaped your woods");
            data.firstTick = now;
            data.stageOverride = -1;
            data.nextSighting = -1;
            data.nextScare = -1;
        } else {
            player.getInventory().clearContent(); // the flashlight stays behind in the forest
            player.sendSystemMessage(Component.literal("You wake up at home. Everything you carried is gone.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 300, 0, false, false));
        }
        data.pagesCollected = 0;
        data.hasPage = false;
        data.nextPage = now + HauntData.DAY;
        f.reset();
        syncHud(player, f);
    }

    // ================================================================ the hunter

    @Nullable
    public static FacelessEntity hunterFor(ServerPlayer player) {
        List<FacelessEntity> list = player.serverLevel().getEntitiesOfClass(FacelessEntity.class,
                player.getBoundingBox().inflate(HALF * 2), e -> e.isVictim(player) && e.isHunter());
        return list.isEmpty() ? null : list.get(0);
    }

    private static void ensureHunter(ServerPlayer player, ForestState f, long now) {
        if (now < f.hunterAt || f.pendingExit != 0 || f.confessing || hunterFor(player) != null) return;
        Vec3 pos = SightingFinder.find(player, 24, 34, false, false, false);
        if (pos == null) return;
        FacelessEntity hunter = ModEntities.FACELESS.get().create(player.serverLevel());
        if (hunter == null) return;
        hunter.moveTo(pos.x, pos.y, pos.z, 0f, 0f);
        hunter.init(player, 3);
        hunter.setHunter(true);
        player.serverLevel().addFreshEntity(hunter);
        HauntManager.teleportSound(player, pos);
    }

    /** Classic rules: every time you are not looking, he is a little closer. More pages, bigger steps. */
    public static void hunterStep(FacelessEntity hunter, ServerPlayer victim, int pages, double dist) {
        RandomSource r = victim.getRandom();
        double target = dist > 40 ? 26 : dist - (4 + pages * 1.3 + r.nextDouble() * 3);
        target = Math.max(target, pages >= 6 ? 2.5 : 5);
        Vec3 pos = SightingFinder.find(victim, Math.max(2, target - 2), target + 2, false, false, false);
        if (pos != null) {
            hunter.teleportTo(pos.x, pos.y, pos.z);
            HauntManager.teleportSound(victim, pos);
        }
    }

    /** Running is loud: every few seconds of sprinting, he steps closer (if you're not looking at him). */
    private static void sprintNoise(ServerPlayer player, ForestState f) {
        if (!player.isSprinting() || f.pendingExit != 0 || f.confessing) {
            f.sprintSeconds = Math.max(0, f.sprintSeconds - 1);
            return;
        }
        if (++f.sprintSeconds < 4) return;
        f.sprintSeconds = 0;
        FacelessEntity hunter = hunterFor(player);
        if (hunter != null && !FacelessEntity.isLookedAtBy(player, hunter)) hunterStep(hunter, player, f.pages, hunter.distanceTo(player));
    }

    // ================================================================ his footsteps

    /** Seconds-ish between his walks: every 10 s when he's far, every 4 s when he's near. */
    public static int walkInterval(double dist) {
        return (int) Math.round(Mth.clampedLerp(80, 200, (dist - 8) / 32.0));
    }

    /**
     * While you aren't looking at him, he walks: a few slow, heavy steps on dead leaves from where he
     * stands toward you, now and then a twig snapping. Look at him and the steps stop.
     */
    private static void footsteps(ServerPlayer player, ForestState f, long now) {
        if (f.pendingExit != 0 || f.confessing) {
            f.stepsLeft = 0;
            return;
        }
        FacelessEntity hunter = player.tickCount % 5 == 0 || f.stepsLeft > 0 ? hunterFor(player) : null;
        if (hunter == null) {
            f.stepsLeft = 0;
            return;
        }
        RandomSource r = player.getRandom();
        if (f.stepsLeft <= 0) {
            if (now < f.nextWalk) return;
            double dist = hunter.distanceTo(player);
            if (dist > 48 || FacelessEntity.isLookedAtBy(player, hunter)) return;
            f.stepsLeft = 3 + r.nextInt(3);
            f.stepX = hunter.getX();
            f.stepY = hunter.getY();
            f.stepZ = hunter.getZ();
            f.nextStepAt = now;
            f.nextWalk = now + walkInterval(dist) + r.nextInt(40);
        }
        if (now < f.nextStepAt) return;
        if (FacelessEntity.isLookedAtBy(player, hunter)) {
            f.stepsLeft = 0; // you turned around. silence.
            return;
        }
        // One step: a little closer to you, a little to one side, slow and heavy.
        Vec3 toward = player.position().subtract(f.stepX, f.stepY, f.stepZ).multiply(1, 0, 1);
        double len = toward.length();
        if (len > 1.5) {
            Vec3 dir = toward.scale(1 / len);
            double sideways = (f.stepsLeft % 2 == 0 ? 0.35 : -0.35);
            f.stepX += dir.x * 0.9 - dir.z * sideways * 0.2;
            f.stepZ += dir.z * 0.9 + dir.x * sideways * 0.2;
        }
        double dist = player.position().distanceTo(new Vec3(f.stepX, f.stepY, f.stepZ));
        float volume = (float) Math.max(0.8, Math.min(3.0, dist / 14.0));
        player.connection.send(new ClientboundSoundPacket(ModSounds.FOOTSTEP, SoundSource.HOSTILE,
                f.stepX, f.stepY + 0.1, f.stepZ, volume, 0.85f + r.nextFloat() * 0.15f, r.nextLong()));
        if (r.nextInt(4) == 0) {
            player.connection.send(new ClientboundSoundPacket(ModSounds.TWIG, SoundSource.HOSTILE,
                    f.stepX, f.stepY + 0.1, f.stepZ, volume * 1.1f, 0.9f + r.nextFloat() * 0.25f, r.nextLong()));
        }
        f.stepsLeft--;
        f.nextStepAt = now + 13 + r.nextInt(4); // a slow stride
    }

    /** Something made him lunge: he is suddenly right behind you. */
    public static void lunge(ServerPlayer victim) {
        FacelessEntity hunter = hunterFor(victim);
        if (hunter == null) return;
        Vec3 pos = SightingFinder.find(victim, 4, 7, false, false, false);
        if (pos != null) {
            hunter.teleportTo(pos.x, pos.y, pos.z);
            HauntManager.teleportSound(victim, pos);
        }
    }

    // ================================================================ atmosphere

    private static void ambience(ServerPlayer player, ForestState f, long now) {
        if (now < f.nextAmbient) return;
        RandomSource r = player.getRandom();
        f.nextAmbient = now + 500 + r.nextInt(500);
        ScareKind[] kinds = {ScareKind.WHISPER, ScareKind.BREATH, ScareKind.FOOTSTEPS, ScareKind.DRONE};
        com.faceless.network.Net.send(player, new ScarePayload(kinds[r.nextInt(kinds.length)].ordinal()));
    }

    /** Sometimes, in the fog, someone you know. It isn't them. */
    private static void maybeDoppelganger(ServerPlayer player, ForestState f, long now) {
        if (now < f.nextDoppel || f.pendingExit != 0) return;
        RandomSource r = player.getRandom();
        f.nextDoppel = now + 900 + r.nextInt(900);
        ServerLevel level = player.serverLevel();
        if (!level.getEntitiesOfClass(DoppelgangerEntity.class, player.getBoundingBox().inflate(96), d -> d.isVictim(player)).isEmpty()) {
            return;
        }

        List<ServerPlayer> others = new ArrayList<>();
        for (ServerPlayer other : level.players()) {
            if (other != player && other.getData(ModAttachments.HAUNT).forest.active) others.add(other);
        }
        ServerPlayer imitate;
        if (!others.isEmpty() && r.nextFloat() < 0.35f) imitate = others.get(r.nextInt(others.size()));
        else if (r.nextFloat() < 0.12f) imitate = player; // alone, you might meet yourself
        else return;

        Vec3 pos = SightingFinder.find(player, 14, 22, false, false, true);
        if (pos == null) return;
        DoppelgangerEntity doppel = ModEntities.DOPPELGANGER.get().create(level);
        if (doppel == null) return;
        doppel.moveTo(pos.x, pos.y, pos.z, r.nextFloat() * 360f, 0f);
        doppel.init(player, imitate);
        level.addFreshEntity(doppel);
    }

    // ================================================================ flashlight

    /** True if the player has a switched-on flashlight in either hand. */
    public static boolean holdingLitFlashlight(ServerPlayer player) {
        return FlashlightItem.isLit(player.getMainHandItem()) || FlashlightItem.isLit(player.getOffhandItem());
    }

    /** One invisible light block the beam has placed, and the game time it goes out. */
    private static final class BeamLight {
        final BlockPos pos;
        long expires;

        BeamLight(BlockPos pos, long expires) {
            this.pos = pos;
            this.expires = expires;
        }
    }

    /** How long a beam light lingers after the beam moves off it, so new and old lights always overlap. */
    private static final int LINGER_TICKS = 10;
    /** Points along the beam (distance from your eyes) that get a light, plus where the beam lands. */
    private static final double[] BEAM_POINTS = {2.5, 7.0};
    private static final double BEAM_RANGE = 16.0;

    private static void updateFlashlight(ServerPlayer player, ForestState f) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        List<BeamLight> lights = BEAM.computeIfAbsent(player.getUUID(), k -> new ArrayList<>());

        if (f.battery > 0 && f.pendingExit == 0 && holdingLitFlashlight(player)) {
            float pct = f.battery / (float) MAX_BATTERY;
            // Nearly dead: the beam sputters (lights stop being renewed and drop out).
            boolean sputter = pct < 0.15f && player.getRandom().nextFloat() < 0.35f;
            if (!sputter) {
                int strength = pct < 0.15f ? 9 + player.getRandom().nextInt(4) : 15;
                Vec3 eye = player.getEyePosition(), look = player.getViewVector(1f);
                Vec3 end = eye.add(look.scale(BEAM_RANGE));
                BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                double reach = hit.getType() == HitResult.Type.MISS ? BEAM_RANGE : hit.getLocation().distanceTo(eye);

                for (double d : BEAM_POINTS) {
                    if (d < reach - 1) shine(level, lights, eye.add(look.scale(d)), strength - 1, now);
                }
                shine(level, lights, eye.add(look.scale(Math.max(1.0, reach - 0.6))), strength, now);
            }
        }

        // Put out the lights the beam has moved away from, once they have lingered.
        lights.removeIf(light -> {
            if (light.expires > now) return false;
            if (level.getBlockState(light.pos).is(Blocks.LIGHT)) {
                level.setBlock(light.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            return true;
        });
    }

    /** Keep a light near this point: renew one that's already close, or place a new one. */
    private static void shine(ServerLevel level, List<BeamLight> lights, Vec3 point, int strength, long now) {
        BlockPos pos = BlockPos.containing(point);
        for (BeamLight light : lights) {
            if (light.pos.distSqr(pos) <= 2) {
                light.expires = now + LINGER_TICKS;
                BlockState current = level.getBlockState(light.pos);
                if (current.is(Blocks.LIGHT) && current.getValue(LightBlock.LEVEL) != strength) {
                    level.setBlock(light.pos, current.setValue(LightBlock.LEVEL, strength), Block.UPDATE_ALL);
                }
                return;
            }
        }
        if (!level.getBlockState(pos).isAir()) return; // never overwrite anything, including other lights
        level.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, strength), Block.UPDATE_ALL);
        lights.add(new BeamLight(pos.immutable(), now + LINGER_TICKS));
    }

    public static void clearLight(ServerPlayer player) {
        List<BeamLight> lights = BEAM.remove(player.getUUID());
        ServerLevel forest = level(player.getServer());
        if (lights == null || forest == null) return;
        for (BeamLight light : lights) {
            if (forest.getBlockState(light.pos).is(Blocks.LIGHT)) {
                forest.setBlock(light.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    // ================================================================ edges, guide, HUD

    /** Walk off the edge of the forest and you walk back in from the other side. */
    private static void wrapAround(ServerPlayer player) {
        double x = player.getX(), z = player.getZ();
        double nx = x, nz = z;
        if (x > HALF) nx = x - HALF * 2 + 1;
        else if (x < -HALF) nx = x + HALF * 2 - 1;
        if (z > HALF) nz = z - HALF * 2 + 1;
        else if (z < -HALF) nz = z + HALF * 2 - 1;
        if (nx == x && nz == z) return;
        ServerLevel level = player.serverLevel();
        BlockPos dest = BlockPos.containing(nx, player.getY(), nz);
        for (int i = 0; i < 6 && !clear(level, dest); i++) dest = dest.offset(nx > 0 ? -1 : 1, 0, 0);
        player.teleportTo(level, dest.getX() + (nx - Math.floor(nx)), player.getY(), dest.getZ() + (nz - Math.floor(nz)),
                player.getYRot(), player.getXRot());
    }

    /** Creative mode testing aid: a line to the nearest page, or to the door once it is open. */
    private static void guide(ServerPlayer player, ForestState f) {
        Vec3 best = null;
        double bestDist = Double.MAX_VALUE;
        if (f.exitOpen) {
            best = new Vec3(f.exitX + 0.5, f.exitY + 1, f.exitZ + 0.5);
            bestDist = best.distanceTo(player.position());
        } else {
            for (int i = 0; i < ForestState.PAGES; i++) {
                if (f.isTaken(i)) continue;
                Vec3 p = f.resY[i] >= 0 ? Vec3.atCenterOf(new BlockPos(f.resX[i], f.resY[i], f.resZ[i]))
                        : new Vec3(f.spotX[i] + 0.5, FLOOR + 1, f.spotZ[i] + 0.5);
                double d = p.distanceTo(player.position());
                if (d < bestDist) {
                    bestDist = d;
                    best = p;
                }
            }
        }
        if (best != null) PageManager.drawGuideLine(player, best, bestDist);
    }

    public static void syncHud(ServerPlayer player, ForestState f) {
        int pct = f.active ? Math.round(100f * f.battery / MAX_BATTERY) : 0;
        int state = f.active ? (1 + f.pages * 2 + (f.exitOpen ? 100 : 0) + pct * 1000) : 0;
        if (state == f.syncedHud) return;
        f.syncedHud = state;
        com.faceless.network.Net.send(player, new ForestHudPayload(f.active, f.pages, pct, f.exitOpen));
    }
}
