package com.faceless.client;

import com.faceless.haunt.Backstab;
import com.faceless.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * One of his villagers with a knife: during a backstab, a blade comes out of their crossed sleeves and
 * their arms drive it forward, again and again, in time with the stabs.
 */
public final class VillagerKnife {
    private VillagerKnife() {}

    // the crossed arms, as the villager model has them
    private static final float ARMS_Y = 3f, ARMS_Z = -1f, ARMS_X = -0.75f;
    private static ModelPart posed;

    /**
     * Where in a stab they are, {@code t} ticks into the scene: 0 at rest, toward -1 drawing back, +1
     * driven in (then easing out).
     */
    static float thrust(float t) {
        float best = 0f;
        for (int stab : Backstab.STABS) {
            float d = t - stab;
            float k;
            if (d < -5f || d > 6f) continue;
            if (d < -1f) {
                float w = (d + 5f) / 4f;
                k = -w * w * (3f - 2f * w);
            } else if (d < 0f) {
                k = -1f + 2f * (d + 1f);
            } else {
                float u = d / 6f;
                k = 1f - u * u * (3f - 2f * u);
            }
            if (Math.abs(k) > Math.abs(best)) best = k;
        }
        return best;
    }

    /** The arms go with the knife. */
    public static void onRenderPre(RenderLivingEvent.Pre<?, ?> event) {
        if (!(event.getEntity() instanceof Villager v) || !(event.getRenderer().getModel() instanceof VillagerModel<?> model)) return;
        float t = BackstabClient.sceneTime(v, event.getPartialTick());
        if (t < 0) return;
        float k = thrust(t);
        ModelPart arms = model.root().getChild("arms");
        arms.xRot = ARMS_X - DevTune.get("armRaise", 0.35f) * Math.max(k, 0f) + 0.2f * Math.max(-k, 0f);
        arms.z = ARMS_Z - DevTune.get("armReach", 3f) * Math.max(k, 0f) + 1f * Math.max(-k, 0f);
        posed = arms;
    }

    public static void onRenderPost(RenderLivingEvent.Post<?, ?> event) {
        if (posed == null) return;
        posed.xRot = ARMS_X;
        posed.y = ARMS_Y;
        posed.z = ARMS_Z;
        posed = null;
    }

    /** Mod bus: villagers get the knife layer. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        var renderer = event.getRenderer(EntityType.VILLAGER);
        if (renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer living) {
            living.addLayer(new Layer(living, event.getContext().getItemInHandRenderer()));
        }
    }

    private static final class Layer extends RenderLayer<Villager, VillagerModel<Villager>> {
        private final ItemInHandRenderer items;
        private ItemStack knife = ItemStack.EMPTY;

        Layer(RenderLayerParent<Villager, VillagerModel<Villager>> parent, ItemInHandRenderer items) {
            super(parent);
            this.items = items;
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int light, Villager v, float limbSwing, float limbSwingAmount,
                           float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            float t = BackstabClient.sceneTime(v, partialTick);
            if (t < 0) return;
            if (knife.isEmpty()) knife = new ItemStack(ModItems.KNIFE.get());
            float k = thrust(t);
            float drive = DevTune.get("reach", 4f) * Math.max(k, 0f) - DevTune.get("back", 1.5f) * Math.max(-k, 0f);
            ps.pushPose();
            // a hand just out of the crossed sleeves (as if from a hanging arm), the blade toward their back
            ps.translate(DevTune.get("hx", 0f) / 16f, DevTune.get("hy", -0.3f) / 16f, (DevTune.get("hz", -1.8f) - drive) / 16f);
            ps.mulPose(Axis.XP.rotationDegrees(DevTune.get("tilt", 8f)));
            ps.mulPose(Axis.XP.rotationDegrees(-90f));
            ps.mulPose(Axis.YP.rotationDegrees(180f));
            ps.translate(1f / 16f, 0.125f, -0.3f);
            items.renderItem(v, knife, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, false, ps, buffers, light);
            ps.popPose();
        }
    }
}
