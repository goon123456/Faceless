package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.world.Ground;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Draws all the standing water there is near you: the puddle blocks (which have no picture of their own any more) and
 * the water lying under plants. With the mod's own shader it's a mirror at a low angle and only wet ground from
 * above, with rain rings on it; with a shader pack running, or if that shader won't load, it's the flat animated
 * picture it always was.
 */
public final class PuddleSurface {
    private PuddleSurface() {}

    private static final ResourceLocation SHADER = Faceless.id("puddle");
    /** How far off water is drawn (blocks), and how far above the ground its surface lies. */
    private static final float REACH = 64f, SURFACE = 0.01f;
    private static final int[] AROUND_X = {0, 1, 0, -1, 1, 1, -1, -1}, AROUND_Z = {-1, 0, 1, 0, -1, 1, 1, -1}; // N E S W NE SE SW NW
    private static final int[] CORNER_X = {0, 0, 1, 1}, CORNER_Z = {0, 1, 1, 0};

    @Nullable private static ShaderInstance shader;
    @Nullable private static VertexBuffer mesh;
    private static boolean meshEmpty = true, meshRaining;
    private static int meshVersion = -1, meshMadeAt = -100000, baseTick, anchorX, anchorY, anchorZ;
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 16);
    private static final Long2ByteOpenHashMap RAINED_ON = new Long2ByteOpenHashMap();
    /** How much the wet ground under each bit of water shines (stone and the like 100, earth 30), worked out once a mesh. */
    private static final Long2ByteOpenHashMap GLOSS = new Long2ByteOpenHashMap();
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();
    private static final Matrix4f INVERSE = new Matrix4f();

    @Nullable private static Vec3 skyColor;
    private static int skyAt = Integer.MIN_VALUE;
    @Nullable private static TextureTarget copy;
    @Nullable private static Integer copyDepth;
    private static boolean copyUnchecked, copyBroken;
    private static final TextureAtlasSprite[] SPRITES = new TextureAtlasSprite[48];

    static {
        RAINED_ON.defaultReturnValue((byte) -1);
        GLOSS.defaultReturnValue((byte) -1);
    }

    /** Is the water being drawn with the mod's own shader (so the rain's rings are in it already)? */
    public static boolean fine() {
        return shader != null && !ShaderPacks.inUse() && DevTune.get("puddle.plain", 0f) < 0.5f;
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        shader = null; // (the old one is closed by the game straight after this)
        java.util.Arrays.fill(SPRITES, null);
        try {
            ShaderInstance made = new ShaderInstance(event.getResourceProvider(), SHADER, DefaultVertexFormat.BLOCK);
            // (the game only logs a program that compiled but didn't link: ask)
            if (GlStateManager.glGetProgrami(made.getId(), 35714) == 0) {
                made.close();
                throw new IOException("the program didn't link");
            }
            event.registerShader(made, loaded -> shader = loaded);
        } catch (IOException | RuntimeException e) {
            Faceless.LOGGER.warn("The puddle shader didn't load: puddles are drawn the plain way", e);
        }
    }

    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        LongOpenHashSet cells = PuddleField.cells();
        Long2IntOpenHashMap going = PuddleField.going();
        if (cells.isEmpty() && going.isEmpty()) return;
        Vec3 cam = event.getCamera().getPosition();
        ShaderInstance s = shader;
        if (s == null || !fine()) {
            plain(mc, level, cam, cells);
            return;
        }

        int now = PuddleField.ticks();
        double far = (cam.x - anchorX) * (cam.x - anchorX) + (cam.z - anchorZ) * (cam.z - anchorZ);
        // made again when the water has changed (at most twice a second), when the rain starts or stops, when the
        // camera has gone a good way from where it was made around, and now and then anyway (the light changes)
        if (PuddleField.version() != meshVersion && now - meshMadeAt >= 10 || level.isRaining() != meshRaining || now - meshMadeAt >= 200
                || far > 24 * 24 || Math.abs(cam.y - anchorY) > 24) {
            build(level, cam, cells, going, now);
        }
        if (meshEmpty || mesh == null) return;

        // everything waiting to be drawn goes down first, so it's in the picture the water mirrors
        mc.renderBuffers().bufferSource().endBatch();
        boolean mirror = DevTune.get("puddle.skyonly", 0f) < 0.5f && copyScene(mc);
        if (mirror && copy != null) {
            // what only the water shows (see WaterScares): drawn into the copy, and the main picture bound again after
            copy.bindWrite(false);
            WaterScares.drawIntoMirror(mc, cam, event.getPartialTick().getGameTimeDeltaPartialTick(false));
            mc.getMainRenderTarget().bindWrite(false);
        }

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float rain = level.getRainLevel(partial), thunder = level.getThunderLevel(partial);
        Wind.Now wind = Wind.now(level);
        // (the sky's colour is a lot of sums: once a tick is plenty)
        if (skyAt != now || skyColor == null) {
            skyAt = now;
            skyColor = level.getSkyColor(cam, partial);
        }
        Vec3 sky = skyColor;
        float[] fog = RenderSystem.getShaderFogColor();
        float angle = level.getSunAngle(partial), sunX = -Mth.sin(angle), sunY = Mth.cos(angle);
        boolean day = sunY >= 0f;
        float shows = (1f - rain) * Mth.clamp(Math.abs(sunY) * 6f, 0f, 1f) * (day ? 1f : 0.3f * level.getMoonBrightness());

        s.safeGetUniform("CamOffset").set((float) (anchorX - cam.x), (float) (anchorY - cam.y), (float) (anchorZ - cam.z));
        s.safeGetUniform("WorldOffset").set((float) Math.floorMod(anchorX, 1024), (float) Math.floorMod(anchorZ, 1024));
        s.safeGetUniform("Ticks").set(now - baseTick + partial);
        s.safeGetUniform("Seconds").set((level.getGameTime() % 72000L + partial) / 20f);
        s.safeGetUniform("InvProjMat").set(INVERSE.set(event.getProjectionMatrix()).invert());
        s.safeGetUniform("SkyColor").set((float) sky.x, (float) sky.y, (float) sky.z);
        s.safeGetUniform("HorizonColor").set(fog[0], fog[1], fog[2]);
        s.safeGetUniform("SkyFogEnd").set(mc.gameRenderer.getRenderDistance());
        s.safeGetUniform("SunDir").set(day ? sunX : -sunX, day ? sunY : -sunY, 0f, shows);
        if (day) s.safeGetUniform("SunColor").set(1f, 0.95f, 0.8f);
        else s.safeGetUniform("SunColor").set(0.55f, 0.62f, 0.8f);
        s.safeGetUniform("Weather").set(Mth.clamp(rain * (0.75f + 0.25f * thunder), 0f, 1f), (float) Mth.clamp(wind.strength(), 0, 1.2), (float) wind.x(), (float) wind.z());
        s.safeGetUniform("Tune").set(DevTune.get("puddle.mirror", 2.2f), DevTune.get("puddle.dark", 0.42f), DevTune.get("puddle.rings", 0.02f), mirror ? 1f : 0f);
        s.safeGetUniform("FadeEnd").set(REACH);
        s.safeGetUniform("FilmEnd").set((float) PuddleField.FILM_REACH);
        if (mirror && copy != null) {
            s.setSampler("SceneSampler", copy);
            s.setSampler("SceneDepthSampler", copyDepth);
        }

        mc.gameRenderer.lightTexture().turnOnLightLayer();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(515);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.polygonOffset(-1f, -10f);
        RenderSystem.enablePolygonOffset();
        mesh.bind();
        mesh.drawWithShader(event.getModelViewMatrix(), event.getProjectionMatrix(), s);
        VertexBuffer.unbind();
        RenderSystem.polygonOffset(0f, 0f);
        RenderSystem.disablePolygonOffset();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        mc.gameRenderer.lightTexture().turnOffLightLayer();
    }

    /**
     * Copies the picture so far (colour and depth) to a texture of our own, to mirror from. False if that can't be
     * done just now (then the water mirrors only the sky).
     */
    private static boolean copyScene(Minecraft mc) {
        if (copyBroken) return false;
        RenderTarget main = mc.getMainRenderTarget();
        int bound = GlStateManager.getBoundFramebuffer();
        if (bound != main.frameBufferId) return false; // (the world is being drawn somewhere else: don't guess)
        if (copy == null || copy.width != main.width || copy.height != main.height || copy.isStencilEnabled() != main.isStencilEnabled()) {
            if (copy != null) copy.destroyBuffers();
            copy = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
            if (main.isStencilEnabled()) copy.enableStencil();
            copy.setFilterMode(9729);
            copyDepth = copy.getDepthTextureId();
            copyUnchecked = true;
            GlStateManager._getError();
        }
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(true, true, true, true);
        GlStateManager._glBindFramebuffer(36008, main.frameBufferId);
        GlStateManager._glBindFramebuffer(36009, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, copy.width, copy.height, 16384 | 256, 9728);
        GlStateManager._glBindFramebuffer(36160, bound);
        RenderSystem.viewport(0, 0, main.viewWidth, main.viewHeight);
        if (copyUnchecked) {
            copyUnchecked = false;
            if (GlStateManager._getError() != 0) {
                copyBroken = true;
                Faceless.LOGGER.warn("Couldn't copy the picture for the puddles to mirror: they mirror the sky only");
                return false;
            }
        }
        return true;
    }

    private static boolean water(LongOpenHashSet cells, Long2IntOpenHashMap going, long pos) {
        return cells.contains(pos) || going.containsKey(pos);
    }

    /** Makes the mesh again: one square per block of water within reach, around where the camera is now. */
    private static void build(ClientLevel level, Vec3 cam, LongOpenHashSet cells, Long2IntOpenHashMap going, int now) {
        meshVersion = PuddleField.version();
        meshMadeAt = baseTick = now;
        anchorX = Mth.floor(cam.x);
        anchorY = Mth.floor(cam.y);
        anchorZ = Mth.floor(cam.z);
        RAINED_ON.clear();
        GLOSS.clear();
        boolean raining = meshRaining = level.isRaining();
        BufferBuilder b = new BufferBuilder(BYTES, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        for (LongIterator it = cells.iterator(); it.hasNext();) square(b, level, cells, going, it.nextLong(), raining);
        for (LongIterator it = going.keySet().iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (!cells.contains(pos)) square(b, level, cells, going, pos, raining);
        }
        MeshData data = b.build();
        meshEmpty = data == null;
        if (data == null) return;
        if (mesh == null) mesh = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
        mesh.bind();
        mesh.upload(data);
        VertexBuffer.unbind();
    }

    private static void square(BufferBuilder b, ClientLevel level, LongOpenHashSet cells, Long2IntOpenHashMap going, long pos, boolean raining) {
        int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
        if (Math.abs(x - anchorX) > REACH + 26 || Math.abs(z - anchorZ) > REACH + 26 || Math.abs(y - anchorY) > 72) return;
        int mask = 0;
        for (int i = 0; i < 8; i++) if (water(cells, going, BlockPos.asLong(x + AROUND_X[i], y, z + AROUND_Z[i]))) mask |= 1 << i;
        int light = LevelRenderer.getLightColor(level, AT.set(x, y, z));
        // (a worn path is a shade lower than a block: the wet lies down on it)
        float sunk = level.getBlockState(AT.set(x, y - 1, z)).is(Blocks.DIRT_PATH) ? 1f / 16f : 0f;
        for (int k = 0; k < 4; k++) {
            int cx = x + CORNER_X[k], cz = z + CORNER_Z[k];
            // at a corner: the latest coming, the earliest going, the rain, the fullness and the shine of the (up to
            // four) blocks of water that meet there (so none of them changes at a block's edge)
            int born = PuddleField.OLD, went = PuddleField.NEVER, n = 0, wet = 0;
            float full = 0f, gloss = 0f;
            for (int dx = -1; dx <= 0; dx++) {
                for (int dz = -1; dz <= 0; dz++) {
                    long q = BlockPos.asLong(cx + dx, y, cz + dz);
                    if (!water(cells, going, q)) continue;
                    n++;
                    born = Math.max(born, PuddleField.born(q));
                    went = Math.min(went, PuddleField.gone(q));
                    full += PuddleField.fullness(q);
                    byte g = GLOSS.get(q);
                    if (g < 0) GLOSS.put(q, g = (byte) (Ground.material(level.getBlockState(AT.set(cx + dx, y - 1, cz + dz))) == Ground.HOLDS ? 100 : 30));
                    gloss += g;
                    if (raining) {
                        byte r = RAINED_ON.get(q);
                        if (r < 0) RAINED_ON.put(q, r = (byte) (level.isRainingAt(AT.set(cx + dx, y + 1, cz + dz)) ? 1 : 0));
                        wet += r;
                    }
                }
            }
            b.addVertex(cx - anchorX, y - anchorY + SURFACE - sunk, cz - anchorZ)
                    .setColor(mask, CORNER_X[k] * 255, CORNER_Z[k] * 255, n == 0 ? 255 : Math.round(gloss / n * 2.55f))
                    .setUv(Math.max(born - baseTick, -100000), Math.min(went - baseTick, 1000000))
                    .setLight(light)
                    .setNormal(n == 0 ? 0f : wet / (float) n, n == 0 ? 1f : full / n, 0f);
        }
    }

    // ================================================================ the plain way

    /** The flat animated picture (one of 48: which sides are water, and one of three shorelines), as it always was. */
    private static void plain(Minecraft mc, ClientLevel level, Vec3 cam, LongOpenHashSet cells) {
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = RenderTypeHelper.getEntityRenderType(RenderType.translucent(), false);
        VertexConsumer buf = buffers.getBuffer(type);
        TextureAtlas atlas = mc.getModelManager().getAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS);
        for (LongIterator it = cells.iterator(); it.hasNext();) {
            long pos = it.nextLong();
            if (PuddleField.film(pos)) continue; // (the film of wet can't be shown this way: only real puddles)
            int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
            double dx = x + 0.5 - cam.x, dy = y - cam.y, dz = z + 0.5 - cam.z;
            if (dx * dx + dy * dy + dz * dz > 48 * 48 || dy > 0.5) continue;
            int mask = 0;
            for (int i = 0; i < 4; i++) {
                long q = BlockPos.asLong(x + AROUND_X[i], y, z + AROUND_Z[i]);
                if (cells.contains(q) && !PuddleField.film(q)) mask |= 1 << i; // (the film isn't drawn this way, so it isn't water to join up with)
            }
            int which = mask * 3 + Math.floorMod(x * 7 + z * 13 + y, 3);
            TextureAtlasSprite sprite = SPRITES[which];
            if (sprite == null) sprite = SPRITES[which] = atlas.getSprite(Faceless.id("block/puddle_" + mask + "_" + which % 3));
            int light = LevelRenderer.getLightColor(level, AT.set(x, y, z));
            float x0 = (float) (x - cam.x), x1 = x0 + 1f, z0 = (float) (z - cam.z), z1 = z0 + 1f, yy = (float) (y - cam.y) + 0.15f / 16f;
            vertex(buf, x0, yy, z0, sprite.getU0(), sprite.getV0(), light);
            vertex(buf, x0, yy, z1, sprite.getU0(), sprite.getV1(), light);
            vertex(buf, x1, yy, z1, sprite.getU1(), sprite.getV1(), light);
            vertex(buf, x1, yy, z0, sprite.getU1(), sprite.getV0(), light);
        }
        buffers.endBatch(type);
    }

    private static void vertex(VertexConsumer buf, float x, float y, float z, float u, float v, int light) {
        buf.addVertex(x, y, z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0f, 1f, 0f);
    }
}
