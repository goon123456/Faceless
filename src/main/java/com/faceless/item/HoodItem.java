package com.faceless.item;

import com.faceless.Faceless;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

/**
 * The dark hood. It wears out with the work: plain at first, then torn, then torn and painted with
 * his mark on the back. (Mask and hood share the same "wear": custom model data 0, 1 or 2.)
 */
public class HoodItem extends ArmorItem {
    private static final String[] LOOKS = {"hood", "hood_worn", "hood_marked"};

    public HoodItem(Holder<ArmorMaterial> material, Type type, Properties properties) {
        super(material, type, properties);
    }

    /** 0 = new, 1 = worn, 2 = marked. */
    public static int wear(ItemStack stack) {
        CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return data == null ? 0 : Math.max(0, Math.min(2, data.value()));
    }

    public static void setWear(ItemStack stack, int wear) {
        if (wear <= 0) stack.remove(DataComponents.CUSTOM_MODEL_DATA);
        else stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(Math.min(2, wear)));
    }

    @Override
    public ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, ArmorMaterial.Layer layer, boolean inner) {
        return Faceless.id("textures/models/armor/" + LOOKS[wear(stack)] + "_layer_1.png");
    }
}
