package com.faceless.client;

import com.faceless.Faceless;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.Tags;

/**
 * Rain on the windows. Glass near you with the rain falling against it is beaded with drops on its outside face, and
 * a few run down. Only drawn (nothing in the world changes), only while it rains, and it dries off a little after.
 */
public final class WindowDrops {
    private WindowDrops() {}

    private static final ResourceLocation BEADS = Faceless.id("textures/misc/glass_beads.png");
    private static final ResourceLocation RUNS = Faceless.id("textures/misc/glass_runs.png");
    private static final int REACH = 9;

    /** A wet pane: the glass, and the side the rain is on. */
    private record Face(BlockPos pos, Direction side, boolean pane) {}

    private static List<Face> faces = List.of();
    /** 0..1: how wet the glass is (comes on with the rain, dries after it). */
    private static float wet;
    private static int ticks;

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            faces = List.of();
            wet = 0;
            return;
        }
        if (mc.isPaused()) return;
        boolean raining = mc.level.getRainLevel(1f) > 0.2f;
        wet = Math.clamp(wet + (raining ? 0.01f : -0.002f), 0f, 1f);
        if (ticks++ % 20 != 0) return;
        if (!raining) {
            if (wet <= 0) faces = List.of();
            return; // (what was wet stays wet while it dries)
        }
        List<Face> found = new ArrayList<>();
        BlockPos me = mc.player.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(me.offset(-REACH, -4, -REACH), me.offset(REACH, 6, REACH))) {
            BlockState state = mc.level.getBlockState(p);
            boolean pane = state.is(Tags.Blocks.GLASS_PANES);
            if (!pane && !state.is(Tags.Blocks.GLASS_BLOCKS)) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos out = p.relative(d);
                if (!mc.level.getBlockState(out).getCollisionShape(mc.level, out).isEmpty()) continue;
                // the rain falls right against it, or a step out (under the eaves it still blows in)
                if (mc.level.isRainingAt(out) || mc.level.isRainingAt(out.relative(d))) found.add(new Face(p.immutable(), d, pane));
            }
        }
        faces = found;
    }

    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || faces.isEmpty() || wet <= 0.02f) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack ps = new PoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float time = (mc.level.getGameTime() % 24000) + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (int layer = 0; layer < 2; layer++) {
            VertexConsumer buf = buffers.getBuffer(RenderType.entityTranslucent(layer == 0 ? BEADS : RUNS));
            for (Face f : faces) {
                if (f.pos.distToCenterSqr(cam) > 24 * 24) continue;
                int seed = Math.floorMod(f.pos.getX() * 31 + f.pos.getY() * 17 + f.pos.getZ() * 13 + f.side.get2DDataValue(), 64);
                float v0, v1, u0 = (seed & 1) == 0 ? 0f : 1f, u1 = 1f - u0;
                if (layer == 0) {
                    v0 = (seed & 2) == 0 ? 0f : 1f;
                    v1 = 1f - v0;
                } else {
                    // the runs slide down, each pane in its own time
                    float off = ((time * (0.004f + (seed % 5) * 0.0012f) + seed / 64f) % 1f) * 0.5f;
                    v0 = 0.5f - off;
                    v1 = v0 + 0.5f;
                }
                ps.pushPose();
                ps.translate(f.pos.getX() - cam.x, f.pos.getY() - cam.y, f.pos.getZ() - cam.z);
                quad(ps, buf, f.side, f.pane ? 0.5f + 1.02f / 16f : 1.002f, u0, v0, u1, v1, wet * 0.85f,
                        LevelRenderer.getLightColor(mc.level, f.pos.relative(f.side)));
                ps.popPose();
            }
        }
        buffers.endBatch();
    }

    /** A block-sized square facing {@code side}, {@code out} from the block's far edge (0..1 across the block). */
    private static void quad(PoseStack ps, VertexConsumer buf, Direction side, float out, float u0, float v0, float u1, float v1, float alpha, int light) {
        PoseStack.Pose pose = ps.last();
        int nx = side.getStepX(), nz = side.getStepZ();
        // the plane's fixed coordinate along the side's axis
        float d = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? out : 1f - out;
        float[][] c = new float[4][];
        for (int i = 0; i < 4; i++) {
            float a = i == 0 || i == 3 ? 0f : 1f, y = i < 2 ? 1f : 0f;
            c[i] = side.getAxis() == Direction.Axis.X ? new float[] {d, y, a} : new float[] {a, y, d};
        }
        float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        for (int i = 0; i < 4; i++) {
            buf.addVertex(pose, c[i][0], c[i][1], c[i][2]).setColor(1f, 1f, 1f, alpha).setUv(uv[i][0], uv[i][1])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, 0, nz);
        }
    }
}
