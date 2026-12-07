package com.faceless.client;

import com.faceless.Faceless;
import com.faceless.network.StepPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Players who became Faceless: drawn as him, and they get a key to step forward while nobody is looking. */
public final class FacelessPlayers {
    private FacelessPlayers() {}

    private static final ResourceLocation TEXTURE = Faceless.id("textures/entity/faceless.png");
    private static final Set<UUID> PLAYERS = ConcurrentHashMap.newKeySet();
    public static final KeyMapping STEP = new KeyMapping("key.faceless.step", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V, "key.categories.misc");
    private static FacelessModel model;
    /** Each one's walk: how far their own walk had got when last drawn, his stride (see FacelessModel.gait), how much they're off the ground, and when that was. */
    private static final java.util.WeakHashMap<Player, float[]> GAIT = new java.util.WeakHashMap<>();

    public static void set(Collection<UUID> players) {
        PLAYERS.clear();
        PLAYERS.addAll(players);
    }

    public static boolean contains(UUID id) {
        return PLAYERS.contains(id);
    }

    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(STEP);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            PLAYERS.clear(); // left the world
            return;
        }
        while (STEP.consumeClick()) {
            if (contains(mc.player.getUUID())) PacketDistributor.sendToServer(new StepPayload());
        }
    }

    private static final boolean FIRST_PERSON_MOD = net.neoforged.fml.ModList.get().isLoaded("firstperson");
    /** True while the world's entities are drawn (not the inventory figure, not other screens). */
    private static boolean worldPass;

    static boolean inWorldPass() {
        return worldPass;
    }

    public static void onRenderStage(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
        if (event.getStage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_SKY) worldPass = true;
        else if (event.getStage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_ENTITIES) worldPass = false;
    }

    /** Instead of a normal player, draw him (a little smaller than the real one). */
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        if (!contains(p.getUUID())) return;
        // Vanilla never draws you in first person. When something does (the First-person Model mod and the
        // like show your own body and what's in your hands), let it: his body is taller than your eyes,
        // so from inside you'd see nothing of it, not even what you're holding. Everyone else sees him.
        Minecraft mc = Minecraft.getInstance();
        if (worldPass && FIRST_PERSON_MOD && p == mc.player && !p.isSleeping()
                && mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() == p) return;
        event.setCanceled(true);
        // gone (an admin playing him, vanished): nothing to see, except for themselves
        if (p.isInvisible() && p != mc.player) return;
        if (model == null) model = new FacelessModel(Minecraft.getInstance().getEntityModels().bakeLayer(FacelessModel.LAYER));

        float pt = event.getPartialTick();
        float body = Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot);
        float head = Mth.rotLerp(pt, p.yHeadRotO, p.yHeadRot);
        Entity camera = Minecraft.getInstance().getCameraEntity();
        float dist = camera == null || camera == p ? 64f : p.distanceTo(camera);
        float agitation = Mth.clamp((20f - dist) / 14f, 0f, 1f);

        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(180f - body));
        // full size if they're as tall as him (an admin playing him); a little smaller otherwise
        float k = p.getScale() > 1.5f ? 1f : 0.8f;
        ps.scale(k, k, k);
        ps.scale(-1f, -1f, 1f);
        ps.translate(0f, -1.501f, 0f);
        // their stride, from how far they've walked (his legs are longer than theirs: fewer, longer steps)
        float age = p.tickCount + pt, walked = p.walkAnimation.position(pt), speed = Math.min(1f, p.walkAnimation.speed(pt));
        float[] g = GAIT.computeIfAbsent(p, x -> new float[] {walked, 0f, 0f, age});
        float pace = speed / 4f / k, step = com.faceless.entity.FacelessEntity.stepLength(pace);
        float further = walked - g[0], dt = Mth.clamp(age - g[3], 0f, 5f);
        if (further > 0f && further < 2f) g[1] += further / 4f / k / (2f * step);
        boolean air = !p.onGround() && !p.isPassenger() && !p.onClimbable() && !p.isInWater();
        g[2] += ((air ? 1f : 0f) - g[2]) * Math.min(1f, dt * 0.25f);
        g[0] = walked;
        g[3] = age;
        model.gait = g[1];
        model.stepLength = step * 16f;
        model.walking = Math.min(1f, speed * 1.4f) * (1f - g[2]);
        model.shuffling = 0f;
        model.dangling = g[2];
        model.pace = pace;
        model.turning = 0f;
        model.pose(Mth.wrapDegrees(head - body), Mth.lerp(pt, p.xRotO, p.getXRot()), age, agitation, 0f, p.getId());
        VertexConsumer vc = event.getMultiBufferSource().getBuffer(model.renderType(TEXTURE));
        model.renderToBuffer(ps, vc, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }
}
