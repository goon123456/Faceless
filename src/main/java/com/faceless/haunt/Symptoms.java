package com.faceless.haunt;

import com.faceless.network.BlackoutPayload;
import com.faceless.network.MindPayload;
import com.faceless.network.Net;
import com.faceless.network.SickPayload;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModSounds;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * What his sickness does besides the cough (see Sickness, which runs these every second).
 * <ul>
 * <li>Fever, from the first stage: the edges of what you see pulse and swim, you breathe hard, and you're hungry sooner.
 * Rain and water cool it; fire makes it worse.
 * <li>Hearing things from the first, seeing things from the second: a whisper, a cough behind you with nobody there, and
 * something tall at the edge of your view that's gone when you turn.
 * <li>Bad nights, from the second: sleep does you no good, he's in your dreams, and at the worst you wake up standing
 * outside, facing the trees.
 * </ul>
 * A tonic (see item/TonicItem) holds all of it back for a few minutes; drunk before bed, you sleep through.
 */
public final class Symptoms {
    private Symptoms() {}

    /** The fever each player's side was last told of. */
    private static final Map<UUID, Integer> SENT = new HashMap<>();
    /** Nearest and farthest from bed that they wake up standing. */
    private static final int WALK_NEAR = 10, WALK_FAR = 36;

    // ================================================================ every second

    /** Every second while they're sick. {@code felt}: how bad it feels (a stage, less for his mask). */
    static void tick(ServerPlayer player, HauntData data, long now, int felt, boolean calm) {
        fever(player, data, now, felt, calm);
        if (!calm && !player.isSleeping()) imagine(player, felt);
    }

    // ================================================================ fever

    /** How hot they'd get, standing where they are: 0 (well) .. 100. */
    public static float heat(ServerPlayer player, int felt, boolean calm) {
        if (felt <= 0) return 0f;
        float to = felt >= 3 ? 80f : felt == 2 ? 55f : 30f;
        if (calm) to *= 0.3f;
        if (player.isInWaterOrRain()) return Math.max(0f, to - 60f);
        ServerLevel level = player.serverLevel();
        BlockPos at = player.blockPosition();
        if (player.isOnFire() || level.dimensionType().ultraWarm() || byFire(level, at)) return Math.min(100f, to + 30f);
        if (level.canSeeSky(at) && level.getBiome(at).value().coldEnoughToSnow(at)) to -= 20f;
        return Math.max(0f, to);
    }

    /** A fire, a lit campfire or lava within a few blocks. */
    private static boolean byFire(ServerLevel level, BlockPos at) {
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-4, -1, -4), at.offset(4, 2, 4))) {
            BlockState s = level.getBlockState(q);
            if (s.isAir()) continue;
            if (s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) && s.getValue(CampfireBlock.LIT) || s.getFluidState().is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    private static void fever(ServerPlayer player, HauntData data, long now, int felt, boolean calm) {
        float to = heat(player, felt, calm);
        // (up slowly; down quicker, in the rain or with a tonic in you)
        data.fever = to > data.fever ? Math.min(to, data.fever + 2f) : Math.max(to, data.fever - 5f);
        if (data.fever > 0f) player.causeFoodExhaustion(0.04f * data.fever / 100f);
        send(player, Math.round(data.fever), now);
    }

    private static void send(ServerPlayer player, int fever, long now) {
        Integer last = SENT.get(player.getUUID());
        if (last != null && (last == fever || Math.abs(last - fever) < 3 && fever != 0) && now % 600 >= 20) return;
        if (last == null && fever == 0) return;
        SENT.put(player.getUUID(), fever);
        Net.send(player, new SickPayload(SickPayload.FEVER, fever));
    }

    /** Well again: it's all over, at once. */
    static void over(ServerPlayer player, HauntData data) {
        data.fever = 0f;
        if (SENT.remove(player.getUUID()) != null) Net.send(player, new SickPayload(SickPayload.FEVER, 0));
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    // ================================================================ hearing and seeing things

    private static void imagine(ServerPlayer player, int felt) {
        if (felt <= 0) return;
        RandomSource r = player.getRandom();
        if (r.nextInt(felt >= 3 ? 50 : felt == 2 ? 85 : 150) == 0) hear(player);
        if (felt >= 2 && r.nextInt(felt >= 3 ? 110 : 200) == 0) see(player);
    }

    /** Something behind them that only they hear: a cough, a whisper at the ear, or a few steps; or it's their own ears, ringing. */
    public static void hear(ServerPlayer player) {
        RandomSource r = player.getRandom();
        Vec3 back = player.getViewVector(1f).multiply(-1, 0, -1).normalize();
        switch (r.nextInt(7)) {
            case 0, 1 -> only(player, ModSounds.COUGH, player.getEyePosition().add(back.yRot((r.nextFloat() - 0.5f) * 1.2f).scale(3 + r.nextInt(4))), 0.8f, 0.82f + r.nextFloat() * 0.1f);
            case 2, 3 -> only(player, ModSounds.WHISPER, player.getEyePosition().add(back.scale(0.9)), 0.6f, 0.95f + r.nextFloat() * 0.1f);
            case 4, 5 -> ring(player);
            default -> {
                for (int i = 0; i < 3; i++) {
                    double away = 5.5 - i * 1.3;
                    Correspondence.later(player, 1 + i * 11, p -> only(p, ModSounds.FOOTSTEP, p.position().add(back.scale(away)), 0.7f, 0.9f));
                }
            }
        }
    }

    /** A dull thud, and their ears ring for a few seconds. It's in their head, so it goes where they go. */
    public static void ring(ServerPlayer player) {
        player.connection.send(new ClientboundSoundEntityPacket(ModSounds.EAR_RINGING, SoundSource.PLAYERS, player, 0.7f, 1f, player.getRandom().nextLong()));
    }

    /** Something tall at the edge of their view, gone when they turn (their side of the game does it: see client/MindClient). */
    public static void see(ServerPlayer player) {
        Net.send(player, new MindPayload(MindPayload.FAKE_HIM, 20 * 5));
    }

    private static void only(ServerPlayer player, Holder<SoundEvent> what, Vec3 at, float volume, float pitch) {
        player.connection.send(new ClientboundSoundPacket(what, SoundSource.HOSTILE, at.x, at.y, at.z, volume, pitch, player.getRandom().nextLong()));
    }

    // ================================================================ bad nights

    /** Sick enough (and no tonic in them) that sleep does them no good. */
    public static boolean sleepsBadly(ServerPlayer player, HauntData data, long now) {
        return Sickness.felt(player, data) >= 2 && now >= data.sickCalmUntil;
    }

    /** No healing in their sleep. */
    public static void onHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.isSleeping()) return;
        if (sleepsBadly(p, p.getData(ModAttachments.HAUNT), p.getServer().overworld().getGameTime())) event.setCanceled(true);
    }

    /**
     * They've slept the night, sick: they wake up tired, and perhaps it isn't over (a nightmare), or they aren't in bed.
     * True if something came of it (so nothing else does this morning).
     */
    public static boolean badNight(ServerPlayer player, HauntData data, long now) {
        if (!sleepsBadly(player, data, now) || player.level().dimension() != Level.OVERWORLD || player.isSpectator() || data.forest.active) return false;
        player.causeFoodExhaustion(8f);
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 20 * 90, 0, true, false));
        boolean worst = Sickness.felt(player, data) >= Sickness.WORST;
        RandomSource r = player.getRandom();
        if (r.nextInt(worst ? 2 : 4) == 0) {
            Correspondence.later(player, 10, Symptoms::sleepwalk);
            return true;
        }
        if (r.nextInt(2) == 0 && !HauntManager.hasActiveSighting(player)) {
            Correspondence.later(player, 10, Nightmare::begin);
            return true;
        }
        player.displayClientMessage(Component.literal("You slept, but you don't feel any better.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
        return false;
    }

    /** They come to standing outside, facing the trees. False (and nothing happens) if there's nowhere safe near a tree. */
    public static boolean sleepwalk(ServerPlayer player) {
        if (player.isPassenger() || player.isSleeping() || !player.isAlive()) return false;
        Spot to = outside(player);
        if (to == null) return false;
        Net.send(player, new BlackoutPayload(70));
        player.teleportTo(player.serverLevel(), to.feet().getX() + 0.5, to.feet().getY(), to.feet().getZ() + 0.5, to.yaw(), 0f);
        player.setYHeadRot(to.yaw());
        player.resetFallDistance();
        Correspondence.later(player, 60, p -> p.sendSystemMessage(
                Component.literal("You're outside. You don't remember getting out of bed.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC)));
        if (player.getRandom().nextInt(3) == 0) Correspondence.later(player, 110, Symptoms::see);
        return true;
    }

    /** Where they wake up standing, and which way they're facing. */
    public record Spot(BlockPos feet, float yaw) {}

    /**
     * Open ground near where they slept, with a tree a few blocks off to face: nothing to drown, burn or fall in, and no
     * monster close by. Null if there's no such place.
     */
    public static Spot outside(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        RandomSource r = player.getRandom();
        for (int i = 0; i < 60; i++) {
            double angle = r.nextDouble() * Math.PI * 2, d = WALK_NEAR + r.nextDouble() * (WALK_FAR - WALK_NEAR);
            BlockPos feet = ground(level, Mth.floor(player.getX() + Math.cos(angle) * d), Mth.floor(player.getZ() + Math.sin(angle) * d));
            if (feet == null || Math.abs(feet.getY() - player.getY()) > 12) continue;
            BlockPos tree = tree(level, feet);
            if (tree == null || !level.getEntitiesOfClass(Monster.class, new net.minecraft.world.phys.AABB(feet).inflate(14)).isEmpty()) continue;
            return new Spot(feet, (float) Math.toDegrees(Math.atan2(-(tree.getX() - feet.getX()), tree.getZ() - feet.getZ())));
        }
        return null;
    }

    /** The open ground at (x, z), if it's plain earth, sand, stone or snow with room to stand, and level all round it. */
    private static BlockPos ground(ServerLevel level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        BlockPos feet = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        if (level.getBlockState(feet.below()).is(net.minecraft.world.level.block.Blocks.SNOW)) feet = feet.below();
        BlockState under = level.getBlockState(feet.below());
        if (!under.is(BlockTags.DIRT) && !under.is(BlockTags.SAND) && !under.is(BlockTags.BASE_STONE_OVERWORLD) && !under.is(BlockTags.SNOW)) return null;
        for (BlockPos q : new BlockPos[] {feet, feet.above()}) {
            BlockState s = level.getBlockState(q);
            if (!s.getFluidState().isEmpty() || s.is(BlockTags.FIRE) || s.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)
                    || s.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW) || s.is(BlockTags.LEAVES)) return null;
            if (!s.getCollisionShape(level, q).isEmpty() && !s.is(net.minecraft.world.level.block.Blocks.SNOW)) return null;
        }
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) { // (no drop right beside them)
            BlockPos n = feet.relative(side, 2);
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, n.getX(), n.getZ()) < feet.getY() - 3) return null;
        }
        return feet;
    }

    /** A real tree (a trunk with leaves on it, not the wall of a cabin) three to nine blocks from {@code feet}: its foot; or null. */
    private static BlockPos tree(ServerLevel level, BlockPos feet) {
        BlockPos best = null;
        for (BlockPos q : BlockPos.betweenClosed(feet.offset(-9, 1, -9), feet.offset(9, 1, 9))) {
            double d = q.distSqr(feet);
            if (d < 9 || d > 81 || best != null && d >= best.distSqr(feet) || !level.getBlockState(q).is(BlockTags.LOGS)) continue;
            BlockPos.MutableBlockPos top = q.mutable();
            for (int i = 0; i < 30 && level.getBlockState(top).is(BlockTags.LOGS); i++) top.move(0, 1, 0);
            if (level.getBlockState(top).is(BlockTags.LEAVES) || level.getBlockState(top.below().north()).is(BlockTags.LEAVES)
                    || level.getBlockState(top.below().west()).is(BlockTags.LEAVES)) best = q.immutable();
        }
        return best;
    }
}
