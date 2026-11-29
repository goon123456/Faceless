package com.faceless.client;

import com.faceless.registry.ModItems;
import javax.annotation.Nullable;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/**
 * His mask on a villager sits flat on their face: their big nose is pushed in under it (not drawn while it's on), so the
 * mask doesn't stand off in front of it (see the villager mask model).
 */
public final class VillagerMaskFit {
    private VillagerMaskFit() {}

    /** The nose hidden for the one villager being drawn (the model is shared: it's put back after). */
    @Nullable private static ModelPart hidden;

    public static void onRenderPre(RenderLivingEvent.Pre<?, ?> event) {
        if (!(event.getEntity() instanceof Villager v) || !(event.getRenderer().getModel() instanceof VillagerModel<?> model)) return;
        if (!v.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.VILLAGER_MASK.get())) return;
        ModelPart head = model.getHead();
        if (!head.hasChild("nose")) return;
        hidden = head.getChild("nose");
        hidden.visible = false;
    }

    public static void onRenderPost(RenderLivingEvent.Post<?, ?> event) {
        if (hidden == null) return;
        hidden.visible = true;
        hidden = null;
    }
}
