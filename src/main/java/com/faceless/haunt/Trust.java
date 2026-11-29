package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModEntities;
import com.faceless.registry.ModSounds;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * How he really comes to love you: not through gifts (those only go so far; see Romance), but
 * through a few rare moments of trust.
 *
 * - Answer when he calls: some nights he asks you to come to the trees. Go, and stand with him.
 * - Keep his secret: on a server, days pass without you telling anyone about him.
 * - Defend his things: rebuild his shrine, stop whoever broke it, keep monsters away from it.
 *
 * He has his own pace, too: push too hard in one day and he withdraws for a while.
 */
public final class Trust {
    private Trust() {}

    /** Gestures in one day before it's too much. */
    public static final int TOO_MANY_GESTURES = 8;
    /** Times in one day you can chase his sightings away before it's too much. */
    public static final int TOO_MANY_CHASES = 3;
    public static final long CALL_TIME = 3600;   // three minutes to get there
    public static final int MEETING_SECONDS = 10;

    // ================================================================ trust

    /** A real step closer. Bigger than any gift, and not capped like gifts are; halved while he's withdrawn. */
    public static void gain(ServerPlayer player, int amount, String line) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (withdrawn(data, now)) amount = Math.max(1, amount / 2);
        Romance.raw(player, amount);
        Romance.whisper(player, line);
    }

    public static boolean withdrawn(HauntData data, long now) {
        return now < data.withdrawnUntil;
    }

    // ================================================================ his pace

    /** A gesture (a gift, a kind word, a letter...). Too many in one day and he pulls back. */
    public static void gesture(ServerPlayer player, HauntData data, long now) {
        rollDay(data, now);
        if (++data.gesturesToday > TOO_MANY_GESTURES) withdraw(player, data, now);
    }

    /** You walked right up to where he stood and made him vanish. Chase him too often and he pulls back. */
    public static void chased(ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        rollDay(data, now);
        if (Romance.tier(player).ordinal() >= Romance.Tier.CURIOUS.ordinal() && ++data.chasesToday > TOO_MANY_CHASES) {
            withdraw(player, data, now);
        }
    }

    private static void rollDay(HauntData data, long now) {
        long day = now / HauntData.DAY;
        if (day != data.paceDay) {
            data.paceDay = day;
            data.gesturesToday = 0;
            data.chasesToday = 0;
        }
    }

    static void withdraw(ServerPlayer player, HauntData data, long now) {
        if (withdrawn(data, now)) return;
        data.withdrawnUntil = now + HauntData.DAY;
        data.gesturesToday = 0;
        data.chasesToday = 0;
        Romance.whisper(player, "too much. too fast. leave me alone for a while.");
    }

    // ================================================================ every second

    public static void tick(ServerPlayer player, HauntData data, long now) {
        if (player.level().dimension() != Level.OVERWORLD) return;
        if (data.secretSince == 0) data.secretSince = now;
        Romance.Tier tier = Romance.tier(player);
        boolean curious = tier.ordinal() >= Romance.Tier.CURIOUS.ordinal();
        if (curious && othersOnline(player)) data.secretWitnessed = true;
        if (curious && data.secretWitnessed && now - data.secretSince >= 3 * HauntData.DAY) {
            data.secretSince = now;
            data.secretWitnessed = false;
            gain(player, 6, "you didn't tell anyone about me. good. it's ours.");
        }
        callTick(player, data, tier, now);
    }

    static boolean othersOnline(ServerPlayer player) {
        return player.getServer().getPlayerList().getPlayerCount() > 1;
    }

    // ================================================================ keep his secret

    /** You talked about him where other people could hear. */
    public static void told(ServerPlayer player) {
        if (!othersOnline(player)) return;
        com.faceless.ai.Events.note(player, "told", "they talked about you to other people");
        HauntData data = player.getData(ModAttachments.HAUNT);
        data.secretSince = player.getServer().overworld().getGameTime();
        data.secretWitnessed = false;
        if (Romance.tier(player).ordinal() >= Romance.Tier.CURIOUS.ordinal()) {
            Romance.add(player, -3, "he heard you tell them about him.");
        }
    }

    // ================================================================ answer when he calls

    private static void callTick(ServerPlayer player, HauntData data, Romance.Tier tier, long now) {
        ServerLevel level = player.serverLevel();
        if (data.callUntil > 0) {
            BlockPos at = new BlockPos(data.callX, data.callY, data.callZ);
            FacelessEntity him = meetingFor(player);
            if (him == null) {
                if (now > data.callUntil) {
                    endCall(data);
                    Romance.add(player, -2, "you didn't come.");
                    return;
                }
                if (player.blockPosition().distSqr(at) < 10 * 10) {
                    // You came. He's there.
                    FacelessEntity f = ModEntities.FACELESS.get().create(level);
                    if (f != null) {
                        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
                        f.init(player, 1);
                        f.setMeeting(true);
                        level.addFreshEntity(f);
                        data.meetSeconds = 0;
                    }
                } else if (now % 200 < 20) {
                    // His whisper, from where he's waiting, so you can find him.
                    player.connection.send(new ClientboundSoundPacket(ModSounds.WHISPER, SoundSource.HOSTILE,
                            at.getX() + 0.5, at.getY() + 2, at.getZ() + 0.5, 3f, 0.8f, player.getRandom().nextLong()));
                }
                return;
            }
            // Standing with him.
            double d = player.distanceTo(him);
            if (d > 20 || (player.isSprinting() && d > 12)) {
                him.discard();
                endCall(data);
                Romance.add(player, -2, "you ran.");
                return;
            }
            if (d < 14 && ++data.meetSeconds >= MEETING_SECONDS) {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, him.getX(), him.getY() + 1.5, him.getZ(),
                        20, 0.3, 0.8, 0.3, 0.01);
                him.discard();
                endCall(data);
                gain(player, 12, "you came. you stayed.");
            }
            return;
        }
        // A new call: some nights, if he's curious about you, not while he's withdrawn, never in a breather.
        if (tier.ordinal() < Romance.Tier.CURIOUS.ordinal() || level.isDay() || withdrawn(data, now) || Dread.resting(data, now)) return;
        if (data.nextCall == 0) {
            data.nextCall = now + HauntData.DAY * FacelessConfig.rarity();
            return;
        }
        if (now < data.nextCall || HauntManager.hasActiveSighting(player)) return;
        if (startCall(player, data, now)) data.nextCall = now + HauntData.DAY * FacelessConfig.rarity() * (1 + player.getRandom().nextInt(2));
    }

    /** He asks you to come to the trees (also used by /faceless call). */
    public static boolean startCall(ServerPlayer player, HauntData data, long now) {
        Vec3 spot = SightingFinder.find(player, 30, 60, true, true);
        if (spot == null) spot = SightingFinder.find(player, 20, 60, false, true);
        if (spot == null) return false;
        data.callX = (int) Math.floor(spot.x);
        data.callY = (int) Math.floor(spot.y);
        data.callZ = (int) Math.floor(spot.z);
        data.callUntil = now + CALL_TIME;
        Romance.whisper(player, "come to the trees. i'll be waiting. follow my voice.");
        return true;
    }

    private static void endCall(HauntData data) {
        data.callUntil = 0;
        data.meetSeconds = 0;
    }

    private static FacelessEntity meetingFor(ServerPlayer player) {
        var list = player.serverLevel().getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(64),
                f -> f.isVictim(player) && f.isMeeting());
        return list.isEmpty() ? null : list.get(0);
    }

    // ================================================================ defend his things

    /** Rebuilding his shrine: a barrel placed where his used to be, within two days of it being broken. */
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getPlacedBlock().is(Blocks.BARREL)) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (data.hasShrine || data.shrineLostAt == 0 || now - data.shrineLostAt > 2 * HauntData.DAY) return;
        BlockPos oldBarrel = new BlockPos(data.shrineX, data.shrineY, data.shrineZ).east();
        if (event.getPos().distSqr(oldBarrel) > 3 * 3) return;
        BlockPos barrel = event.getPos();
        data.hasShrine = true;
        data.shrineX = barrel.getX() - 1; // the barrel stands east of the stump
        data.shrineY = barrel.getY();
        data.shrineZ = barrel.getZ();
        data.shrineLostAt = 0;
        gain(player, 10, "you fixed it. for me.");
    }

    /** Someone else breaking a shrine: its owner has a minute to do something about it. */
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer breaker)) return;
        for (ServerPlayer owner : breaker.getServer().getPlayerList().getPlayers()) {
            if (owner == breaker) continue;
            HauntData od = owner.getData(ModAttachments.HAUNT);
            if (!od.hasShrine) continue;
            BlockPos stump = new BlockPos(od.shrineX, od.shrineY, od.shrineZ);
            if (event.getPos().distSqr(stump) <= 3 * 3) {
                od.wrecker = breaker.getUUID();
                od.wreckerUntil = owner.getServer().overworld().getGameTime() + 1200;
            }
        }
    }

    /** Striking whoever just broke his shrine. */
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer owner)) return;
        HauntData data = owner.getData(ModAttachments.HAUNT);
        long now = owner.getServer().overworld().getGameTime();
        UUID target = event.getEntity().getUUID();
        if (data.wrecker != null && data.wrecker.equals(target) && now < data.wreckerUntil) {
            data.wrecker = null;
            gain(owner, 6, "you protected my things.");
        }
    }

    /** Killing monsters near his shrine at night, at most once a day. */
    public static void onKill(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer owner) || !(event.getEntity() instanceof Enemy)) return;
        if (event.getEntity() instanceof FacelessEntity) return;
        HauntData data = owner.getData(ModAttachments.HAUNT);
        long now = owner.getServer().overworld().getGameTime();
        if (!data.hasShrine || owner.serverLevel().isDay() || now - data.lastDefended < HauntData.DAY) return;
        BlockPos stump = new BlockPos(data.shrineX, data.shrineY, data.shrineZ);
        if (event.getEntity().blockPosition().distSqr(stump) > 10 * 10) return;
        if (Romance.tier(owner).ordinal() < Romance.Tier.CURIOUS.ordinal()) return;
        data.lastDefended = now;
        gain(owner, 3, "you kept them away from my things.");
    }
}
