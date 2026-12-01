package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.item.FlashlightItem;
import com.faceless.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Light you carry lights the way. A torch or a lantern in either hand lights the ground round you as you go (a lantern
 * further than a torch); a flashlight, switched on, throws a beam where you point it. It's real light, there for
 * everyone, made of the game's own invisible light, set only in empty air and taken away again a moment after you've
 * moved on.
 *
 * <p>He can put a carried flame out (see {@link #snuff}): a torch is simply gone; a lantern goes dark until it's lit
 * again with flint and steel. He can't do anything about a flashlight.
 */
public final class CarriedLight {
    private CarriedLight() {}

    /** A lantern that's been put out carries this. */
    public static final String OUT = "faceless_out";
    private static final int LINGER = 5;
    /** How far the flashlight reaches, and how near he has to be before it starts to fail. */
    public static final double BEAM = 16, HIM_FLICKER = 26;
    private static final Map<UUID, double[]> HIM = new ConcurrentHashMap<>();

    /** How far off he is from {@code player} (looked for twice a second; a long way if he isn't about). */
    static double himNear(ServerPlayer player, long now) {
        double[] known = HIM.get(player.getUUID());
        if (known != null && now - known[0] < 10) return known[1];
        double near = 999;
        for (var him : player.serverLevel().getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, player.getBoundingBox().inflate(HIM_FLICKER),
                f -> f.isVictim(player))) {
            near = Math.min(near, him.distanceTo(player));
        }
        HIM.put(player.getUUID(), new double[] {now, near});
        return near;
    }

    private static final class Lit {
        final ResourceKey<Level> where;
        final BlockPos pos;
        long expires;

        Lit(ResourceKey<Level> where, BlockPos pos, long expires) {
            this.where = where;
            this.pos = pos;
            this.expires = expires;
        }
    }

    private static final Map<UUID, List<Lit>> LIGHTS = new ConcurrentHashMap<>();

    /** How brightly {@code stack} burns in the hand (0: it doesn't; the flashlight's beam is its own thing). */
    public static int glow(ItemStack stack) {
        if (stack.isEmpty() || out(stack)) return 0;
        if (stack.is(Items.LANTERN)) return 15;
        if (stack.is(Items.TORCH)) return 13;
        if (stack.is(Items.SOUL_LANTERN)) return 12;
        if (stack.is(Items.SOUL_TORCH)) return 10;
        if (stack.is(Items.GLOWSTONE) || stack.is(Items.SHROOMLIGHT) || stack.is(Items.SEA_LANTERN) || stack.is(Items.JACK_O_LANTERN)
                || stack.is(Items.LAVA_BUCKET) || stack.is(Items.END_ROD)) return 13;
        if (stack.is(Items.REDSTONE_TORCH) || stack.is(Items.GLOW_BERRIES)) return 7;
        return 0;
    }

    public static boolean out(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(OUT);
    }

    /** A flame he can put out. */
    public static boolean flame(ItemStack stack) {
        return !out(stack) && (stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH) || stack.is(Items.LANTERN) || stack.is(Items.SOUL_LANTERN));
    }

    public static boolean carrying(ServerPlayer player) {
        return glow(player.getMainHandItem()) > 0 || glow(player.getOffhandItem()) > 0
                || FlashlightItem.isLit(player.getMainHandItem()) || FlashlightItem.isLit(player.getOffhandItem());
    }

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 2 == 0) tick(player);
    }

    /** Ten times a second for each player: the light they carry is where they are now, and not where they were. */
    public static void tick(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        List<Lit> lights = LIGHTS.get(player.getUUID());
        boolean wanted = FacelessConfig.carriedLight() && !player.isSpectator() && player.isAlive() && !DeadForest.isForest(level);
        if (wanted) {
            int glow = Math.max(glow(player.getMainHandItem()), glow(player.getOffhandItem()));
            boolean beam = FlashlightItem.isLit(player.getMainHandItem()) || FlashlightItem.isLit(player.getOffhandItem());
            if (glow > 0 || beam) {
                if (lights == null) LIGHTS.put(player.getUUID(), lights = new ArrayList<>());
                Vec3 eye = player.getEyePosition();
                if (glow > 0) shine(level, lights, eye, glow, now);
                if (beam) {
                    // A beam, not a floodlight: a spot where it lands and a dim trail to it, sixteen blocks at most. And
                    // when he's near it stutters: the closer he is, the more of the time it's out.
                    double near = himNear(player, now);
                    drain(player, near < HIM_FLICKER);
                    boolean out = near < HIM_FLICKER && player.getRandom().nextDouble() < 0.15 + 0.55 * (1 - near / HIM_FLICKER);
                    if (!out) {
                        int dim = near < HIM_FLICKER ? player.getRandom().nextInt(3) : 0;
                        Vec3 look = player.getViewVector(1f);
                        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(BEAM)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                        double reach = hit.getType() == HitResult.Type.MISS ? BEAM : hit.getLocation().distanceTo(eye);
                        for (double d = 4; d < reach - 2; d += 4) shine(level, lights, eye.add(look.scale(d)), 9 - dim, now);
                        shine(level, lights, eye.add(look.scale(Math.max(1.0, reach - 0.7))), 12 - dim, now);
                    }
                }
            }
        }
        if (lights == null) return;
        lights.removeIf(lit -> {
            if (lit.expires > now && wanted && lit.where == level.dimension()) return false;
            ServerLevel there = player.getServer().getLevel(lit.where);
            if (there != null && there.isLoaded(lit.pos) && there.getBlockState(lit.pos).is(Blocks.LIGHT)) {
                there.setBlock(lit.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            return true;
        });
        if (lights.isEmpty()) LIGHTS.remove(player.getUUID());
    }

    /** Keeps a light at (or next to) {@code point}: one of ours that's already there is kept going; else a new one, in empty air only. */
    private static void shine(ServerLevel level, List<Lit> lights, Vec3 point, int strength, long now) {
        BlockPos pos = BlockPos.containing(point);
        for (Lit lit : lights) {
            if (lit.where == level.dimension() && lit.pos.distSqr(pos) <= 2) {
                lit.expires = now + LINGER;
                BlockState is = level.getBlockState(lit.pos);
                if (is.is(Blocks.LIGHT) && is.getValue(LightBlock.LEVEL) != strength) {
                    level.setBlock(lit.pos, is.setValue(LightBlock.LEVEL, strength), Block.UPDATE_ALL);
                }
                return;
            }
        }
        for (BlockPos at : new BlockPos[] {pos, pos.above(), pos.below()}) {
            if (!level.getBlockState(at).isAir()) continue;
            level.setBlock(at, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, strength), Block.UPDATE_ALL);
            lights.add(new Lit(level.dimension(), at.immutable(), now + LINGER));
            return;
        }
    }

    private static void darken(MinecraftServer server, UUID player) {
        List<Lit> lights = LIGHTS.remove(player);
        if (lights == null) return;
        for (Lit lit : lights) {
            ServerLevel there = server.getLevel(lit.where);
            if (there != null && there.isLoaded(lit.pos) && there.getBlockState(lit.pos).is(Blocks.LIGHT)) {
                there.setBlock(lit.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            darken(player.getServer(), player.getUUID());
            HIM.remove(player.getUUID());
        }
    }

    public static void onStopping(ServerStoppingEvent event) {
        for (UUID id : new ArrayList<>(LIGHTS.keySet())) darken(event.getServer(), id);
    }

    // ================================================================ he puts it out

    /**
     * The flame {@code player} is carrying goes out: a torch is gone (one of them), a lantern goes dark until it's lit
     * again. False if they aren't carrying one. (A flashlight isn't a flame.)
     */
    public static boolean snuff(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (!flame(stack)) continue;
            boolean lantern = stack.is(Items.LANTERN) || stack.is(Items.SOUL_LANTERN);
            if (lantern) {
                ItemStack one = stack.split(1);
                CustomData.update(DataComponents.CUSTOM_DATA, one, tag -> tag.putBoolean(OUT, true));
                one.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
                        Component.literal("Out. Flint and steel lights it again.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC))));
                if (stack.isEmpty()) player.setItemInHand(hand, one);
                else if (!player.getInventory().add(one)) player.drop(one, false);
            } else {
                stack.shrink(1);
            }
            Vec3 at = player.getEyePosition().add(player.getViewVector(1f).scale(0.5));
            player.serverLevel().sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y - 0.2, at.z, 6, 0.08, 0.08, 0.08, 0.01);
            player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.7f, 1.3f);
            FacelessConfig.hint(player, Component.literal(lantern ? "Your lantern goes out." : "Your torch goes out.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            com.faceless.ai.Events.note(player, "snuffed", "you put out the light they were carrying");
            return true;
        }
        return false;
    }

    /** Flint and steel, with a dark lantern in the other hand: it's lit again. */
    public static void onUse(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getItemStack().is(Items.FLINT_AND_STEEL)) return;
        InteractionHand other = event.getHand() == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack lantern = player.getItemInHand(other);
        if (!out(lantern)) return;
        relight(lantern);
        event.getItemStack().hurtAndBreak(1, player, net.minecraft.world.entity.LivingEntity.getSlotForHand(event.getHand()));
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.8f, 1.1f);
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
    }

    public static void relight(ItemStack lantern) {
        CustomData.update(DataComponents.CUSTOM_DATA, lantern, tag -> tag.remove(OUT));
        CustomData data = lantern.get(DataComponents.CUSTOM_DATA);
        if (data != null && data.isEmpty()) lantern.remove(DataComponents.CUSTOM_DATA);
        lantern.remove(DataComponents.LORE);
    }

    /** A dark lantern can't be hung up (it would be burning again): light it first. */
    public static void onPlace(PlayerInteractEvent.RightClickBlock event) {
        if (!out(event.getItemStack())) return;
        if (event.getEntity() instanceof ServerPlayer player) {
            player.displayClientMessage(Component.literal("It's out. Light it with flint and steel first.").withStyle(ChatFormatting.GRAY), true);
        }
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
    }

    /**
     * A lit flashlight (out in the world: in his forest it has its own battery) runs down: a little every two seconds,
     * three times as fast with him near. Flat, it goes out, and won't come on again without fresh batteries.
     */
    private static void drain(ServerPlayer player, boolean himNear) {
        if (player.isCreative() || player.tickCount % (himNear ? 14 : 40) != 0) return;
        for (net.minecraft.world.InteractionHand h : net.minecraft.world.InteractionHand.values()) {
            net.minecraft.world.item.ItemStack s = player.getItemInHand(h);
            if (!FlashlightItem.isLit(s)) continue;
            s.setDamageValue(Math.min(s.getMaxDamage() - 1, s.getDamageValue() + 1));
            if (FlashlightItem.flat(s)) {
                FlashlightItem.setOn(s, false);
                player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.STONE_BUTTON_CLICK_OFF,
                        net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 0.8f);
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("item.faceless.flashlight.dead")
                        .withStyle(net.minecraft.ChatFormatting.GRAY), true);
            }
            return;
        }
    }
}
