package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModSounds;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * He hears you. At night, running, digging, banging doors and fighting all make noise; it fades
 * when you're quiet. Make enough and he comes to see what it was: footsteps out in the dark,
 * getting closer, and he shows himself sooner than he would have. (Capped, so he doesn't come
 * more often overall.)
 */
public final class Noise {
    private Noise() {}

    public static final float ALERT = 40f;

    public static void make(ServerPlayer player, float amount) {
        if (player.level().dimension() != Level.OVERWORLD || player.serverLevel().isDay()) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        data.noise = Math.min(100f, data.noise + amount);
    }

    /** Called every second for a haunted player in the overworld. */
    public static void tick(ServerPlayer player, HauntData data, int stage, long now) {
        if (player.isSprinting() && player.onGround()) make(player, 4f);
        data.noise *= 0.95f;
        if (stage < 2 || data.noise < ALERT || now < data.nextAlert || Dread.resting(data, now)) return;
        alert(player, data, now);
    }

    /** He heard you: footsteps in the dark, coming closer, and he'll show himself soon. */
    public static void alert(ServerPlayer player, HauntData data, long now) {
        data.noise = 0f;
        data.nextAlert = now + HauntData.DAY * FacelessConfig.rarity() / 2;
        Dread.cue(data, 25f);
        data.nextSighting = Math.min(data.nextSighting < 0 ? Long.MAX_VALUE : data.nextSighting,
                now + 400 + player.getRandom().nextInt(400));
        Vec3 back = player.getViewVector(1f).multiply(1, 0, 1).normalize().scale(-1);
        for (int i = 0; i < 4; i++) {
            double dist = 22 - i * 3;
            int delay = 10 + i * 15;
            Correspondence.later(player, delay, p -> {
                Vec3 at = p.position().add(back.scale(dist));
                p.connection.send(new ClientboundSoundPacket(ModSounds.FOOTSTEP, SoundSource.HOSTILE, at.x, at.y, at.z,
                        1.4f, 0.85f + p.getRandom().nextFloat() * 0.1f, p.getRandom().nextLong()));
            });
        }
    }

    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer p)) return;
        make(p, 3f);
        Homes.noise(p, event.getPos().getCenter(), 45f, 14);
    }

    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var block = event.getLevel().getBlockState(event.getPos()).getBlock();
        if (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock) Homes.noise(p, event.getPos().getCenter(), 34f, 11);
        else if (block instanceof net.minecraft.world.level.block.AbstractChestBlock || block instanceof net.minecraft.world.level.block.BarrelBlock) Homes.noise(p, event.getPos().getCenter(), 26f, 8);
        if (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock) make(p, 5f);
    }

    public static void onFight(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer attacker) make(attacker, 6f);
        if (event.getEntity() instanceof ServerPlayer victim) make(victim, 6f);
    }
}
