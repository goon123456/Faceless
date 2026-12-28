package com.faceless.death;

import com.faceless.Faceless;
import com.faceless.entity.CorpseEntity;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModBlocks;
import com.faceless.registry.ModSounds;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Carrying a body over your shoulder. Anyone can: sneak and use an empty hand on a body (lying down, or on a hook or a
 * branch) to lift it. It's heavy: you walk slower (his proxies, used to it, not as slow). Then:
 * <ul>
 *   <li>use a meat hook, and it goes on the hook (see {@link com.faceless.block.MeatHookBlock});</li>
 *   <li>use the underside of a tree's branch or leaves, and it's hanged from there (a person by the neck, an animal by its feet);</li>
 *   <li>sneak and use the ground, and it slides off your shoulder.</li>
 * </ul>
 * All the while it's still the same body in the world, riding along with whoever carries it, so everyone sees it on
 * their shoulder and it's saved like any other. Where it lies on the shoulder is worked out the same way by the server
 * (when it's set down) and by every player's game (drawing it), see {@link #drape}.
 */
public final class Carrying {
    private Carrying() {}

    private static final ResourceLocation SLOW = Faceless.id("carrying");

    /** Client: the body each player (by entity id) has over their shoulder, as this game sees it. */
    public static final java.util.Map<Integer, CorpseEntity> CLIENT_CARRIED = new java.util.HashMap<>();

    /** Client: the body {@code player} has over their shoulder, or null. */
    @Nullable
    public static CorpseEntity clientCarried(Player player) {
        CorpseEntity c = CLIENT_CARRIED.get(player.getId());
        return c != null && !c.isRemoved() && c.level() == player.level() && c.carried() && c.carrier() == player ? c : null;
    }

    // ================================================================ lifting it

    /** Sneak and use an empty hand on a body: up it goes. True if anything happened (or should have: nothing opens). */
    public static boolean tryPickUp(ServerPlayer player, CorpseEntity body) {
        if (!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) return false;
        if (body.carried()) return true;
        if (carried(player) != null) {
            tell(player, "Your arms are full.");
            return true;
        }
        if (body.preserved()) {
            tell(player, "It won't come away.");
            return true;
        }
        if (!liftable(body)) {
            tell(player, "Too heavy to lift.");
            return true;
        }
        boolean hooked = body.lie() == CorpseEntity.Lie.HOOKED;
        body.pickUp(player);
        slow(player, true);
        player.level().playSound(null, player.blockPosition(), (hooked ? ModSounds.BODY_UNHOOK : ModSounds.BODY_LIFT).get(), SoundSource.PLAYERS, 0.9f, 1f);
        com.faceless.config.FacelessConfig.hint(player, Component.literal("Carrying " + body.name().getString()
                + ". Sneak and use the ground to set them down.").withStyle(ChatFormatting.GRAY));
        return true;
    }

    /** Not too big to get over a shoulder: people (not much taller than one), and animals up to a cow. */
    public static boolean liftable(CorpseEntity body) {
        double[] size = body.size();
        if (body.shape().person()) return size[1] <= 2.3;
        return size[0] <= 1.0 && size[1] <= 1.5;
    }

    /** The body {@code player} is carrying, or null. */
    @Nullable
    public static CorpseEntity carried(Player player) {
        for (CorpseEntity c : player.level().getEntitiesOfClass(CorpseEntity.class, player.getBoundingBox().inflate(6))) {
            if (c.carried() && c.carrier() == player) return c;
        }
        return null;
    }

    // ================================================================ putting it somewhere

    /** Using a block while carrying: the underside of a branch hangs it there; sneaking, it's set down. */
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) return;
        CorpseEntity body = carried(player);
        if (body == null) return;
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        if (state.is(ModBlocks.MEAT_HOOK.get())) return; // (the hook takes it itself)
        if (event.getFace() == Direction.DOWN && branch(state) && level.getBlockState(pos.below()).isAir()) {
            hang(player, body, pos);
        } else if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
            putDown(player, body);
        } else {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /** What a body can be strung up from: a tree's branch, or its leaves (or his own spindly tree). */
    public static boolean branch(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || Anchors.spindly(state);
    }

    /** Off the shoulder, onto the ground. */
    public static void putDown(ServerPlayer player, CorpseEntity body) {
        body.setDown(player);
        slow(player, false);
        player.level().playSound(null, body.blockPosition(), ModSounds.BODY_DROP.get(), SoundSource.PLAYERS, 1f, 0.95f + player.getRandom().nextFloat() * 0.1f);
        com.faceless.haunt.Proxy.onBodyPlaced(player, body);
    }

    /** Onto a meat hook (if nothing's on it already). True if they had a body to hang there. */
    public static boolean hook(ServerPlayer player, BlockPos hook) {
        CorpseEntity body = carried(player);
        if (body == null) return false;
        ServerLevel level = player.serverLevel();
        if (taken(level, hook)) {
            tell(player, "Something's already on it.");
            return true;
        }
        var state = level.getBlockState(hook);
        Direction facing = state.hasProperty(com.faceless.block.MeatHookBlock.FACING) ? state.getValue(com.faceless.block.MeatHookBlock.FACING) : Direction.UP;
        // facing the way the hook's point curves: away from the wall it's on (or south, under a ceiling)
        body.hangFrom(CorpseEntity.Lie.HOOKED, hook, (facing == Direction.UP ? Direction.SOUTH : facing.getOpposite()).toYRot());
        slow(player, false);
        level.playSound(null, hook, ModSounds.BODY_HOOK.get(), SoundSource.BLOCKS, 1f, 1f);
        if (!body.cut() && body.blood() > 0) {
            com.faceless.config.FacelessConfig.hint(player, Component.literal("Cut it with a blade (right-click) to bleed it into a cauldron below.")
                    .withStyle(ChatFormatting.GRAY));
        }
        com.faceless.haunt.Proxy.onBodyPlaced(player, body);
        return true;
    }

    /** Hanged from the branch (or leaves) at {@code branch}: a person by the neck, an animal by its feet. */
    public static void hang(ServerPlayer player, CorpseEntity body, BlockPos branch) {
        ServerLevel level = player.serverLevel();
        if (taken(level, branch)) {
            tell(player, "Something's already hanging there.");
            return;
        }
        body.hangFrom(CorpseEntity.Lie.HANGING, branch, player.getYRot() + 180f);
        slow(player, false);
        level.playSound(null, branch, ModSounds.BODY_HANG.get(), SoundSource.BLOCKS, 1f, 1f);
        com.faceless.haunt.Proxy.onBodyPlaced(player, body);
    }

    /** Something's already hanging from {@code anchor}. */
    private static boolean taken(ServerLevel level, BlockPos anchor) {
        return !level.getEntitiesOfClass(CorpseEntity.class, new AABB(anchor).inflate(3), c -> anchor.equals(c.anchor())).isEmpty();
    }

    // ================================================================ for admins (the body command)

    /** Lifts the nearest body within reach (no sneaking needed). */
    public static boolean liftNearest(ServerPlayer player) {
        if (carried(player) != null) return false;
        CorpseEntity best = null;
        for (CorpseEntity c : player.level().getEntitiesOfClass(CorpseEntity.class, player.getBoundingBox().inflate(6))) {
            if (!c.carried() && liftable(c) && (best == null || c.distanceToSqr(player) < best.distanceToSqr(player))) best = c;
        }
        if (best == null) return false;
        best.pickUp(player);
        slow(player, true);
        return true;
    }

    /** Puts the body they carry on the nearest free meat hook within reach. */
    public static boolean hookNearest(ServerPlayer player) {
        if (carried(player) == null) return false;
        for (BlockPos p : BlockPos.withinManhattan(player.blockPosition(), 5, 4, 5)) {
            if (player.level().getBlockState(p).is(ModBlocks.MEAT_HOOK.get()) && !taken(player.serverLevel(), p)) return hook(player, p.immutable());
        }
        return false;
    }

    /** Strings the body they carry up from the nearest branch (or leaves) above them with room under it. */
    public static boolean hangNearest(ServerPlayer player) {
        CorpseEntity body = carried(player);
        if (body == null) return false;
        ServerLevel level = player.serverLevel();
        for (BlockPos p : BlockPos.withinManhattan(player.blockPosition().above(3), 5, 3, 5)) {
            if (branch(level.getBlockState(p)) && level.getBlockState(p.below()).isAir() && level.getBlockState(p.below(2)).isAir()
                    && !taken(level, p)) {
                hang(player, body, p.immutable());
                return !body.carried();
            }
        }
        return false;
    }

    // ================================================================ the weight of it

    /** Every second, for every player: slowed while carrying, not otherwise. */
    public static void everySecond(ServerPlayer player) {
        slow(player, carried(player) != null);
    }

    static void slow(ServerPlayer player, boolean on) {
        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || on == speed.hasModifier(SLOW)) return;
        if (!on) {
            speed.removeModifier(SLOW);
            return;
        }
        boolean his = player.getData(ModAttachments.HAUNT).proxy;
        speed.addTransientModifier(new AttributeModifier(SLOW, his ? -0.15 : -0.3, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static void tell(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), true);
    }

    // ================================================================ over the shoulder

    /**
     * Where a carried body's points are, in the world ({x[], y[], z[]}, as a ragdoll's): over the right shoulder of
     * someone standing at {@code (x, y, z)} with their body turned {@code yawDeg}. A person is folded over it at the
     * hips, head and arms hanging down their back, legs down their front; an animal lies across both shoulders behind
     * the neck, on its side, legs forward. {@code step} is how far into a stride they are (radians: one step each pi)
     * and {@code stride} how hard they're walking (0..1): the body bounces and swings with them. {@code swingF} and
     * {@code swingS} (radians): how far what hangs is swinging, forward and to their right, as it lags behind their
     * moves. {@code letGo}: the moment it's set down (its legs come out of the fold).
     */
    public static double[][] drape(Ragdoll.Shape shape, double k, double w, double h, double x, double y, double z, double yawDeg,
                                   double step, double stride, double swingF, double swingS, boolean crouching, boolean letGo) {
        double a = Math.toRadians(yawDeg);
        double[] f = {-Math.sin(a), 0, Math.cos(a)};   // the way they face
        double[] r = {-Math.cos(a), 0, -Math.sin(a)};  // their right
        double[] up = {0, 1, 0};
        double swing = Math.sin(step) * stride, bob = Math.abs(Math.sin(step)) * stride;
        double shoulder = (crouching ? 1.15 : 1.43) - bob * 0.05;
        if (shape == Ragdoll.Shape.BOX) return across(w, h, x, y + shoulder, z, f, r, up, swingF, swingS);
        double[][] p = new double[3][9];
        // its hips over the right shoulder (its belly on it)
        double[] hip = {x + r[0] * 0.3, y + shoulder + 2.4 * k, z + r[2] * 0.3};
        // the trunk hangs down their back, a little out from it; it faces their back
        double ta = 0.42 + 0.09 * swing - swingF;
        double[] trunk = sideways(new double[] {-f[0] * Math.sin(ta), -Math.cos(ta), -f[2] * Math.sin(ta)}, r, swingS);
        double[] front = {f[0] * Math.cos(ta), -Math.sin(ta), f[2] * Math.cos(ta)};
        double along = front[0] * trunk[0] + front[1] * trunk[1] + front[2] * trunk[2];
        front = unit(new double[] {front[0] - trunk[0] * along, front[1] - trunk[1] * along, front[2] - trunk[2] * along});
        double[] right = cross(front, trunk);
        double[] back = {-front[0], -front[1], -front[2]};
        Ragdoll.Shape s = shape;
        put(p, Ragdoll.HIP_L, hip, right, trunk, back, -s.hipHalf * k, 0, 0);
        put(p, Ragdoll.HIP_R, hip, right, trunk, back, s.hipHalf * k, 0, 0);
        put(p, Ragdoll.SH_L, hip, right, trunk, back, -s.shHalf * k, (s.shY - s.hipY) * k, 0);
        put(p, Ragdoll.SH_R, hip, right, trunk, back, s.shHalf * k, (s.shY - s.hipY) * k, 0);
        // the head hangs on, lolling toward their back
        put(p, Ragdoll.HEAD, hip, right, trunk, back, 0, (s.headY - s.hipY) * k, -0.6 * k);
        if (s.arms) {
            // arms hang straight down, swinging as they walk
            double sw = 0.32 * swing - 0.06 + swingF * 1.3;
            double[] hang = sideways(new double[] {f[0] * Math.sin(sw), -Math.cos(sw), f[2] * Math.sin(sw)}, r, swingS * 1.3);
            for (int[] arm : new int[][] {{Ragdoll.HAND_L, Ragdoll.SH_L}, {Ragdoll.HAND_R, Ragdoll.SH_R}}) {
                for (int c = 0; c < 3; c++) p[c][arm[0]] = p[c][arm[1]] + hang[c] * s.armLen * k;
            }
        } else {
            put(p, Ragdoll.HAND_L, hip, right, trunk, back, -2 * k, (s.shY - 5 - s.hipY) * k, -4 * k);
            put(p, Ragdoll.HAND_R, hip, right, trunk, back, 2 * k, (s.shY - 5 - s.hipY) * k, -4 * k);
        }
        // legs down their front (let out of the fold when it's set down)
        double la = (letGo ? 1.22 : 0.5) - 0.12 * swing + swingF;
        double[] leg = sideways(new double[] {f[0] * Math.sin(la), -Math.cos(la), f[2] * Math.sin(la)}, r, swingS);
        for (int[] l : new int[][] {{Ragdoll.FOOT_L, Ragdoll.HIP_L}, {Ragdoll.FOOT_R, Ragdoll.HIP_R}}) {
            for (int c = 0; c < 3; c++) p[c][l[0]] = p[c][l[1]] + leg[c] * s.legLen * k;
        }
        return p;
    }

    /** An animal (a creature's box) across the shoulders at height {@code y}: on its side, its back behind them, legs in front. */
    private static double[][] across(double w, double h, double x, double y, double z, double[] f, double[] r, double[] up,
                                     double swingF, double swingS) {
        // its back tipped behind them (and a little up), its legs pointing forward and down over their shoulders;
        // all of it back behind the head, where the shoulders take its weight (rocking a little as they move)
        double tip = 0.35 - swingF * 0.5;
        x -= f[0] * 0.38;
        z -= f[2] * 0.38;
        y -= 0.12;
        double[] length = unit(new double[] {r[0], swingS * 0.45, r[2]});
        double[] top = {-f[0] * Math.cos(tip), Math.sin(tip), -f[2] * Math.cos(tip)};
        double along = top[0] * length[0] + top[1] * length[1] + top[2] * length[2];
        top = unit(new double[] {top[0] - length[0] * along, top[1] - length[1] * along, top[2] - length[2] * along});
        double[] side = cross(top, length);
        // its middle (the top part of its box: not its legs) on the shoulders, behind the neck
        double lift = w * 0.5 + 0.04;
        double[] bottom = {x - top[0] * h * 0.72 + side[0] * lift, y - top[1] * h * 0.72 + side[1] * lift,
                z - top[2] * h * 0.72 + side[2] * lift};
        return Ragdoll.boxPoints(w, h, bottom, side, top, length);
    }

    private static void put(double[][] p, int i, double[] at, double[] right, double[] up, double[] back, double lx, double ly, double lz) {
        for (int c = 0; c < 3; c++) p[c][i] = at[c] + right[c] * lx + up[c] * ly + back[c] * lz;
    }

    /** {@code dir} swung {@code amount} toward {@code right} (and kept a unit direction). */
    private static double[] sideways(double[] dir, double[] right, double amount) {
        return unit(new double[] {dir[0] + right[0] * amount, dir[1] + right[1] * amount, dir[2] + right[2] * amount});
    }

    private static double[] unit(double[] v) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return l < 1e-9 ? new double[] {0, -1, 0} : new double[] {v[0] / l, v[1] / l, v[2] / l};
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
}
