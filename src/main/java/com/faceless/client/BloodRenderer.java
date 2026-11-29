package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.block.BloodBlockEntity;
import com.faceless.block.BloodBlockEntity.Splat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Draws the blood in a block: each splatter is its design (a sprite on the block atlas, so it's mipmapped like the
 * blocks around it), turned, flipped and sized, then trimmed to this block (a big splatter's other parts are drawn by
 * the blocks next door, so it lies across them in one piece). Laid flat on the floor (or the wall), pulled toward
 * you a hair so it never flickers against it.
 *
 * Fresh, it's red; it darkens to brown as it dries, then fades. In the rain it thins (you see the ground through it)
 * and wall blood runs.
 */
public class BloodRenderer implements BlockEntityRenderer<BloodBlockEntity> {
    /** Translucent, lit like the world, on the block atlas; doesn't write depth, so splatters layer cleanly. */
    public static final RenderType DECAL = RenderType.create(Faceless.MODID + "_blood", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
            1536, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(InventoryMenu.BLOCK_ATLAS, false, true))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    .setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private static final ResourceLocation[][] SPRITES = new ResourceLocation[7][];

    static {
        for (int k = 0; k < SPRITES.length; k++) {
            SPRITES[k] = new ResourceLocation[BloodBlockEntity.designs(k)];
            for (int i = 0; i < SPRITES[k].length; i++) SPRITES[k][i] = Faceless.id("block/splatter/" + BloodBlockEntity.kindName(k) + "_" + i);
        }
    }

    public BloodRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public int getViewDistance() {
        return 48;
    }

    @Override
    public void render(BloodBlockEntity be, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, int overlay) {
        List<Splat> splats = be.splats();
        Level level = be.getLevel();
        if (splats.isEmpty() || level == null) return;
        long now = level.getGameTime();
        if (be.clientCheckedAt != now) lookAround(be, level, now);
        TextureAtlas atlas = Minecraft.getInstance().getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
        VertexConsumer out = buffers.getBuffer(DECAL);
        PoseStack.Pose pose = poseStack.last();
        float older = DevTune.get("bloodAge", 0f); // (development only: see it dry without waiting a day)
        for (int i = 0; i < splats.size(); i++) {
            Splat s = splats.get(i);
            float life = (be.age(s, now) + older) / BloodBlockEntity.LIFETIME;
            if (life >= 1f) continue;
            // red, darkening to brown as it dries, then fading away; thinner in the rain
            float dry = Mth.clamp(life / 0.6f, 0f, 1f);
            dry = dry * (2f - dry);
            float r = Mth.lerp(dry, 1f, 0.55f), g = Mth.lerp(dry, 1f, 0.45f), b = Mth.lerp(dry, 1f, 0.42f);
            float a = (life < 0.7f ? 1f : 1f - (life - 0.7f) / 0.3f) * (1f - 0.35f * be.clientWet);
            float size = s.size();
            if (s.kind() == BloodBlockEntity.POOL) {
                // a pool spreads out from where they fell
                float grow = Mth.clamp((now - s.born() + partialTick) / BloodBlockEntity.SPREAD, 0f, 1f);
                size *= 0.25f + 0.75f * (1f - (1f - grow) * (1f - grow));
            }
            TextureAtlasSprite sprite = atlas.getSprite(sprite(s.kind(), s.design()));
            draw(out, pose, s, sprite, s.cx(), s.cy(), s.rot(), size, s.flip(), r, g, b, a, light, be.clientFloorY);
            // in the rain, fresh blood on a wall runs down from it
            if (!s.onFloor() && s.kind() == BloodBlockEntity.WALL && be.clientWet > 0.05f && life < 0.5f) {
                TextureAtlasSprite run = atlas.getSprite(sprite(BloodBlockEntity.RUN, s.design() * 7 + 3));
                float runSize = Math.min(1f, s.size());
                draw(out, pose, s, run, s.cx(), s.cy() + runSize * 0.5f, 0f, runSize, s.flip(), r, g, b, a * be.clientWet * 0.55f * (1f - life * 2f),
                        light, 0f);
            }
        }
    }

    private static ResourceLocation sprite(int kind, int design) {
        ResourceLocation[] of = SPRITES[kind];
        return of[Math.floorMod(design, of.length)];
    }

    /** Once a tick: is it raining on it (it soaks in slowly, and dries off slowly), and how low is the floor it's on. */
    private static void lookAround(BloodBlockEntity be, Level level, long now) {
        long since = be.clientCheckedAt == Long.MIN_VALUE ? 1 : Math.min(200, now - be.clientCheckedAt);
        be.clientCheckedAt = now;
        BlockPos pos = be.getBlockPos();
        if (level.isRainingAt(pos)) {
            be.clientWet = Math.min(1f, be.clientWet + 0.01f * since);
            be.clientRain += 3f * since; // (the server catches up every so often)
        } else {
            be.clientWet = Math.max(0f, be.clientWet - 0.004f * since);
        }
        // on a path or farmland (a little lower than a full block), lie on it, not above it
        VoxelShape below = level.getBlockState(pos.below()).getCollisionShape(level, pos.below());
        be.clientFloorY = below.isEmpty() ? 0f : (float) Math.min(0.0, below.max(Direction.Axis.Y) - 1.0);
    }

    // ---------------------------------------------------------------- one splatter, trimmed to the block

    private static final float[] X = new float[16], Y = new float[16], U = new float[16], V = new float[16];
    private static final float[] X2 = new float[16], Y2 = new float[16], U2 = new float[16], V2 = new float[16];

    private static void draw(VertexConsumer out, PoseStack.Pose pose, Splat s, TextureAtlasSprite sprite, float cx, float cy, float rot, float size,
                             byte flip, float r, float g, float b, float a, int light, float floorY) {
        if (a <= 0.01f) return;
        float cos = Mth.cos(rot), sin = Mth.sin(rot);
        for (int k = 0; k < 4; k++) {
            float su = (k == 1 || k == 2) ? 1f : 0f, sv = k >= 2 ? 1f : 0f;
            float gx = (su - 0.5f) * size, gy = (sv - 0.5f) * size;
            X[k] = cx + gx * cos - gy * sin;
            Y[k] = cy + gx * sin + gy * cos;
            switch (flip) {
                case BloodBlockEntity.MIRROR -> { U[k] = 1f - su; V[k] = sv; }
                case BloodBlockEntity.TRANSPOSE -> { U[k] = sv; V[k] = su; }
                default -> { U[k] = su; V[k] = sv; }
            }
        }
        int n = 4;
        n = clip(X, Y, U, V, n, X2, Y2, U2, V2, true, 0f, true);
        n = clip(X2, Y2, U2, V2, n, X, Y, U, V, true, 1f, false);
        n = clip(X, Y, U, V, n, X2, Y2, U2, V2, false, 0f, true);
        n = clip(X2, Y2, U2, V2, n, X, Y, U, V, false, 1f, false);
        if (n < 3) return;
        // as quads: a fan from the first corner (the last one doubled up if there's a triangle left over)
        for (int k = 1; k + 1 < n; k += 2) {
            vertex(out, pose, s, 0, sprite, r, g, b, a, light, floorY);
            vertex(out, pose, s, k, sprite, r, g, b, a, light, floorY);
            vertex(out, pose, s, k + 1, sprite, r, g, b, a, light, floorY);
            vertex(out, pose, s, Math.min(k + 2, n - 1), sprite, r, g, b, a, light, floorY);
        }
    }

    /** Keeps the part of the shape on one side of a line ({@code x = bound} or {@code y = bound}). Returns how many corners are left. */
    private static int clip(float[] ix, float[] iy, float[] iu, float[] iv, int n, float[] ox, float[] oy, float[] ou, float[] ov,
                            boolean onX, float bound, boolean keepAbove) {
        int m = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float di = (onX ? ix[i] : iy[i]) - bound, dj = (onX ? ix[j] : iy[j]) - bound;
            if (!keepAbove) { di = -di; dj = -dj; }
            if (di >= 0) {
                ox[m] = ix[i]; oy[m] = iy[i]; ou[m] = iu[i]; ov[m] = iv[i];
                m++;
            }
            if ((di >= 0) != (dj >= 0)) {
                float t = di / (di - dj);
                ox[m] = Mth.lerp(t, ix[i], ix[j]); oy[m] = Mth.lerp(t, iy[i], iy[j]);
                ou[m] = Mth.lerp(t, iu[i], iu[j]); ov[m] = Mth.lerp(t, iv[i], iv[j]);
                m++;
            }
        }
        return m;
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Splat s, int k, TextureAtlasSprite sprite, float r, float g, float b, float a,
                               int light, float floorY) {
        float x, y, z, nx, ny, nz;
        if (s.onFloor()) {
            x = X[k]; y = floorY + 0.002f; z = Y[k];
            nx = 0; ny = 1; nz = 0;
        } else {
            Direction face = s.face();
            Direction right = face.getCounterClockWise();
            float along = right.getAxisDirection() == Direction.AxisDirection.POSITIVE ? X[k] : 1f - X[k];
            float depth = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0.002f : 0.998f;
            y = 1f - Y[k];
            if (face.getAxis() == Direction.Axis.X) { x = depth; z = along; } else { x = along; z = depth; }
            nx = face.getStepX(); ny = 0; nz = face.getStepZ();
        }
        out.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(sprite.getU(U[k]), sprite.getV(V[k])).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }
}
