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

    /** The colours it comes in (by the wool it's made of): black first (the plain one), then the rest in dye order. */
    public static final String[] COLOURS = {"black", "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray",
            "cyan", "purple", "blue", "brown", "green", "red"};

    /** 0 = new, 1 = worn, 2 = marked. (The custom model data is colour * 10 + wear; a mask's is just its wear.) */
    public static int wear(ItemStack stack) {
        CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return data == null ? 0 : Math.max(0, Math.min(2, data.value() % 10));
    }

    /** Which of {@link #COLOURS} it is. */
    public static int colour(ItemStack stack) {
        CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        return data == null ? 0 : Math.max(0, Math.min(COLOURS.length - 1, data.value() / 10));
    }

    public static void setWear(ItemStack stack, int wear) {
        int value = colour(stack) * 10 + Math.max(0, Math.min(2, wear));
        if (value <= 0) stack.remove(DataComponents.CUSTOM_MODEL_DATA);
        else stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(value));
    }

    public static ItemStack coloured(ItemStack stack, int colour) {
        int value = Math.max(0, Math.min(COLOURS.length - 1, colour)) * 10 + wear(stack);
        if (value <= 0) stack.remove(DataComponents.CUSTOM_MODEL_DATA);
        else stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(value));
        return stack;
    }

    @Override
    public String getDescriptionId(ItemStack stack) {
        int c = colour(stack);
        return c == 0 ? super.getDescriptionId(stack) : super.getDescriptionId(stack) + "." + COLOURS[c];
    }

    @Override
    public ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, ArmorMaterial.Layer layer, boolean inner) {
        int c = colour(stack);
        return Faceless.id("textures/models/armor/" + LOOKS[wear(stack)] + (c == 0 ? "" : "_" + COLOURS[c]) + "_layer_1.png");
    }
}
