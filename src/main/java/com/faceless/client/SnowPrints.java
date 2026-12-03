package com.faceless.client;

import com.faceless.Faceless;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Footprints in the snow: whoever walks across it (you, the others, the animals, him) leaves a trail of prints that
 * stay a few minutes and fill in. Only drawn: no block changes. His are the ones you find with nobody at the end of
 * them.
 */
public final class SnowPrints {
    private SnowPrints() {}

    private static final ResourceLocation PRINT = Faceless.id("textures/misc/snow_print.png");
    /** An animal's (or any mob's) mark: a small square press in the snow, not a foot. */
    private static final ResourceLocation MARK = com.faceless.Faceless.id("textures/misc/snow_mark.png");
    /** How long a print stays (ticks), and how many at most. */
    private static final int LASTS = 20 * 60 * 3, MOST = 600;

    private record Print(double x, double y, double z, float yaw, float size, long made, boolean foot) {}

    private static final ArrayDeque<Print> PRINTS = new ArrayDeque<>();
    /** Where each walker last left a print, and which foot it was. */
    private static final Map<UUID, Vec3> LAST = new HashMap<>();
    private static final Map<UUID, Boolean> LEFT = new HashMap<>();
    private static ClientLevel world;

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PRINTS.clear();
        LAST.clear();
    }

    /** Where the snow's top is, if this is snow underfoot (NaN if not). */
    static double snowTop(ClientLevel level, BlockPos feet) {
        for (BlockPos at : new BlockPos[] {feet, feet.below()}) {
            BlockState s = level.getBlockState(at);
            if (s.is(Blocks.SNOW) || s.is(BlockTags.SNOW) || s.is(Blocks.POWDER_SNOW)) {
                // (the top you see: a snow layer's feet sink a little lower than its surface)
                double top = s.getShape(level, at).max(net.minecraft.core.Direction.Axis.Y);
                return at.getY() + (top <= 0 ? 1.0 / 8 : top);
            }
        }
        return Double.NaN;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != world) {
            world = level;
            PRINTS.clear();
            LAST.clear();
        }
        if (level == null || mc.player == null || mc.isPaused()) return;
        long now = level.getGameTime();
        while (!PRINTS.isEmpty() && now - PRINTS.peekFirst().made() > LASTS) PRINTS.removeFirst();
        if (now % 2 != 0) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(48), e -> e.onGround() && !e.isSpectator())) {
            Vec3 at = e.position();
            Vec3 last = LAST.get(e.getUUID());
            // how big they are: a cat or a chicken is small and light-footed, a player is a foot, a horse a hoof
            float build = Mth.clamp((float) Math.sqrt(e.getBbHeight() / 1.8f), 0.4f, 1.2f);
            float stride = Math.max(0.3f, (e.getBbWidth() * 0.6f + 0.25f) * build);
            if (last != null && last.distanceToSqr(at) < stride * stride) continue;
            LAST.put(e.getUUID(), at);
            if (last == null) continue;
            double top = snowTop(level, BlockPos.containing(at.x, at.y + 0.01, at.z));
            if (Double.isNaN(top)) continue;
            boolean left = !LEFT.getOrDefault(e.getUUID(), false);
            LEFT.put(e.getUUID(), left);
            float yaw = (float) Math.atan2(at.x - last.x, at.z - last.z);
            float side = (left ? 1 : -1) * 0.11f * build * Math.max(1f, e.getBbWidth() / 0.6f);
            double ox = Math.cos(yaw) * side, oz = -Math.sin(yaw) * side;
            float size = Mth.clamp(e.getBbWidth() * 0.42f * build, 0.08f, 0.42f);
            PRINTS.addLast(new Print(at.x + ox, top + 0.012, at.z + oz, yaw, size, now, e instanceof net.minecraft.world.entity.player.Player));
            if (PRINTS.size() > MOST) PRINTS.removeFirst();
        }
    }

    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || PRINTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        long now = mc.level.getGameTime();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack ps = new PoseStack();
        PoseStack.Pose pose = ps.last();
        for (int pass = 0; pass < 2; pass++) {
        boolean feet = pass == 0;
        ResourceLocation tex = feet ? PRINT : MARK;
        VertexConsumer buf = buffers.getBuffer(RenderType.entityTranslucent(tex));
        for (Print p : PRINTS) {
            if (p.foot() != feet) continue;
            double dx = p.x() - cam.x, dz = p.z() - cam.z;
            if (dx * dx + dz * dz > 48 * 48) continue;
            float age = (now - p.made()) / (float) LASTS;
            float a = Mth.clamp(1f - age * age, 0f, 1f); // (they fill in, slowly at first)
            float hw = p.size() * (feet ? 0.32f : 0.4f), hl = p.size() * (feet ? 0.85f : 0.4f), s = Mth.sin(p.yaw()), c = Mth.cos(p.yaw());
            float x = (float) dx, y = (float) (p.y() - cam.y), z = (float) dz;
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p.x(), p.y() + 0.5, p.z()));
            // the print's corners: across (cos, -sin) and along (sin, cos) the way they were walking
            float[][] k = {{-hw, hl, 0, 0}, {hw, hl, 1, 0}, {hw, -hl, 1, 1}, {-hw, -hl, 0, 1}}; // (wound to face up)
            for (int side = 0; side < 2; side++) for (int i = 0; i < 4; i++) { // (both ways round: whichever the game counts as the front)
                float[] q = k[side == 0 ? i : 3 - i];
                float wx = x + q[0] * c + q[1] * s, wz = z - q[0] * s + q[1] * c;
                buf.addVertex(pose, wx, y, wz).setColor(1f, 1f, 1f, a).setUv(q[2], q[3]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
            }
        }
        buffers.endBatch(RenderType.entityTranslucent(tex));
        }
    }
}
