package com.faceless.registry;

import com.faceless.Faceless;
import com.faceless.item.CharcoalItem;
import com.faceless.item.FlashlightItem;
import com.faceless.item.JournalItem;
import com.faceless.item.MaskItem;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Faceless.MODID);
    public static final DeferredRegister<ArmorMaterial> ARMOR_MATERIALS = DeferredRegister.create(Registries.ARMOR_MATERIAL, Faceless.MODID);

    /** Durability (240) doubles as the battery bar: one point per second of light. */
    public static final DeferredItem<FlashlightItem> FLASHLIGHT = ITEMS.register("flashlight",
            () -> new FlashlightItem(new Item.Properties().stacksTo(1).durability(240)));

    // ---------------------------------------------------------------- a proxy's things

    /** Fast and quiet. Stabs from behind do double damage (see Proxy). */
    public static final DeferredItem<SwordItem> KNIFE = ITEMS.register("knife", () -> new com.faceless.item.KnifeItem(Tiers.IRON,
            new Item.Properties().attributes(SwordItem.createAttributes(Tiers.IRON, 1, -1.6f))));

    public static final DeferredItem<MaskItem> MASK = ITEMS.register("mask", () -> new MaskItem(new Item.Properties().stacksTo(1)));
    /** His mask as his villagers wear it at night (shaped for a villager's head). Never in anyone's hands. */
    /**
     * What his proxies come to need: a bottle of something black. It can't be made or found; he gives it, for work done
     * (see haunt/Thirst and Proxy).
     */
    public static final DeferredItem<com.faceless.item.BlackBottleItem> BLACK_BOTTLE = ITEMS.register("black_bottle",
            () -> new com.faceless.item.BlackBottleItem(new Item.Properties().stacksTo(16)));
    /** Plants in a bottle of water, not boiled yet; and boiled: a bitter tonic, which holds his sickness back a while (see haunt/Sickness). */
    public static final DeferredItem<Item> HERB_BOTTLE = ITEMS.register("herb_bottle", () -> new com.faceless.item.HerbBottleItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<Item> BITTER_TONIC = ITEMS.register("bitter_tonic", () -> new com.faceless.item.TonicItem(new Item.Properties().stacksTo(16)));
    /** Incense, for a burner (see block/IncenseBurnerBlock): it keeps him off for a while. */
    public static final DeferredItem<Item> INCENSE = ITEMS.register("incense", () -> new Item(new Item.Properties()));
    public static final DeferredItem<Item> VILLAGER_MASK = ITEMS.register("villager_mask", () -> new Item(new Item.Properties().stacksTo(1)));

    /** Cloth: as protective as leather, worn on the chest. With the mask, it hides your name. */
    public static final DeferredHolder<ArmorMaterial, ArmorMaterial> HOOD_MATERIAL = ARMOR_MATERIALS.register("hood",
            () -> new ArmorMaterial(Util.make(new EnumMap<>(ArmorItem.Type.class), m -> {
                m.put(ArmorItem.Type.HELMET, 1);
                m.put(ArmorItem.Type.CHESTPLATE, 3);
                m.put(ArmorItem.Type.LEGGINGS, 2);
                m.put(ArmorItem.Type.BOOTS, 1);
                m.put(ArmorItem.Type.BODY, 3);
            }), 10, SoundEvents.ARMOR_EQUIP_LEATHER, () -> Ingredient.of(Items.BLACK_WOOL),
                    List.of(new ArmorMaterial.Layer(Faceless.id("hood"))), 0f, 0f));
    public static final DeferredItem<com.faceless.item.HoodItem> HOOD = ITEMS.register("hood", () -> new com.faceless.item.HoodItem(HOOD_MATERIAL,
            ArmorItem.Type.CHESTPLATE, new Item.Properties().durability(ArmorItem.Type.CHESTPLATE.getDurability(6))));

    public static final DeferredItem<CharcoalItem> CHARCOAL = ITEMS.register("marking_charcoal",
            () -> new CharcoalItem(new Item.Properties().durability(48)));
    public static final DeferredItem<JournalItem> JOURNAL = ITEMS.register("journal",
            () -> new JournalItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<com.faceless.item.BatteryItem> BATTERY = ITEMS.register("battery",
            () -> new com.faceless.item.BatteryItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<com.faceless.item.FlareItem> FLARE = ITEMS.register("flare",
            () -> new com.faceless.item.FlareItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<com.faceless.item.WalkieTalkieItem> WALKIE_TALKIE = ITEMS.register("walkie_talkie",
            () -> new com.faceless.item.WalkieTalkieItem(new Item.Properties().stacksTo(16)));
    public static final DeferredItem<com.faceless.item.CamcorderItem> CAMCORDER = ITEMS.register("camcorder",
            () -> new com.faceless.item.CamcorderItem(new Item.Properties().stacksTo(1)));
    /** What Alex Kralie carries (entity/NamedProxy). Nobody else gets one: it does nothing in your hand. */
    public static final DeferredItem<Item> PISTOL = ITEMS.register("pistol", () -> new Item(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<com.faceless.item.TapeItem> TAPE = ITEMS.register("tape",
            () -> new com.faceless.item.TapeItem(new Item.Properties().stacksTo(1)));

    // ---------------------------------------------------------------- blood

    /** From a cauldron a body bled into. Drunk, poured back, or poured out under his mark. */
    public static final DeferredItem<com.faceless.item.BloodBottleItem> BLOOD_BOTTLE = ITEMS.register("blood_bottle",
            () -> new com.faceless.item.BloodBottleItem(new Item.Properties().stacksTo(16)));
    /** A full cauldron's worth. Doesn't pour out onto the ground. */
    public static final DeferredItem<com.faceless.item.BloodBucketItem> BLOOD_BUCKET = ITEMS.register("blood_bucket",
            () -> new com.faceless.item.BloodBucketItem(new Item.Properties().stacksTo(1)));

    public static Holder<ArmorMaterial> hoodMaterial() {
        return HOOD_MATERIAL;
    }

    private ModItems() {}
}
