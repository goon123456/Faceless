package com.faceless.entity;

import com.faceless.registry.ModItems;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * The ones with names. Most of his people are nobody in particular (entity/ProxyEntity); these are the ones the
 * stories are about. There is one of each in a world, ever: whoever kills one has ended it for everyone
 * (haunt/NamedProxies keeps count). Each takes ten times the killing an ordinary one does and hits about three times
 * as hard, and each has a thing or two of its own it does in a fight (entity/Named).
 *
 * <p>The names are a tribute to the people who made them up (see CREDITS.md); the skins are drawn here
 * (tools/gen_named_skins.py). The Runner is this mod's own.
 *
 * <p>The numbers on the left never change once a world has met them: they're what's saved.
 */
public enum NamedProxy {
    // ---- sent after you
    TOBY(1, "toby", "Ticci-Toby", 280, 14, 1.04, ProxyEntity.TWITCH, 1.0, Way.SENT, () -> Items.IRON_AXE, "Toby's Hatchet", () -> Items.IRON_AXE,
            Named.NO_PAIN | Named.DOUBLE, "y-you sh-shouldn't have c-come out here."),
    HABIT(2, "habit", "HABIT", 300, 16, 1.0, ProxyEntity.PROWL, 1.03, Way.SENT, () -> ModItems.KNIFE.get(), "HABIT's Knife", null,
            Named.RAGE | Named.LUNGE | Named.LEECH, "hey there, rabbit."),
    JEFF(3, "jeff", "Jeff the Killer", 240, 15, 1.06, ProxyEntity.PROWL, 1.0, Way.SENT, () -> ModItems.KNIFE.get(), "Jeff's Kitchen Knife", null,
            Named.DOUBLE | Named.RAGE, "go to sleep."),
    CLOCKWORK(4, "clockwork", "Clockwork", 230, 13, 1.05, ProxyEntity.TWITCH, 0.97, Way.SENT, () -> ModItems.KNIFE.get(), "Clockwork's Knife", () -> ModItems.KNIFE.get(),
            Named.DOUBLE | Named.SLOW, "your time is up."),
    ALEX(5, "alex", "Alex Kralie", 220, 12, 1.0, ProxyEntity.RIGID, 1.0, Way.SENT, () -> ModItems.PISTOL.get(), null, () -> ModItems.CAMCORDER.get(),
            Named.SHOOT, "stop following me."),
    JUDGE(6, "judge", "Judge Angels", 260, 15, 1.0, ProxyEntity.RIGID, 1.0, Way.SENT, () -> Items.IRON_SWORD, "The Judge's Sword", null,
            Named.DISARM | Named.HEAVY, "guilty."),
    RUNNER(7, "runner", "The Runner", 200, 12, 1.18, ProxyEntity.BOLT, 0.96, Way.SENT, null, null, null,
            Named.LUNGE | Named.HIT_RUN, null),
    NATHAN(8, "nathan", "Nathan the Nobody", 250, 14, 1.0, ProxyEntity.DRIFT, 1.02, Way.SENT, () -> Items.IRON_AXE, "Nathan's Axe", null,
            Named.STALK | Named.BLEED, null),
    XVIRUS(9, "xvirus", "X-Virus", 220, 12, 1.02, ProxyEntity.TWITCH, 1.0, Way.SENT, null, null, null,
            Named.POISON | Named.BLIND, "breathe in."),

    // ---- out in the woods at night
    HOODIE(10, "hoodie", "Hoodie", 240, 13, 1.06, ProxyEntity.PROWL, 0.98, Way.NIGHT, () -> ModItems.KNIFE.get(), "Hoodie's Knife", null,
            Named.STALK | Named.DISARM | Named.HIT_RUN, null),
    CAT_HUNTER(11, "cat_hunter", "Cat Hunter", 250, 14, 1.08, ProxyEntity.PROWL, 1.0, Way.NIGHT, null, null, null,
            Named.LUNGE | Named.BLEED | Named.PET | Named.DOUBLE, "loki found you first."),
    EYELESS_JACK(12, "eyeless_jack", "Eyeless Jack", 260, 14, 1.0, ProxyEntity.DRIFT, 1.03, Way.NIGHT, () -> ModItems.KNIFE.get(), "Jack's Scalpel", null,
            Named.STALK | Named.BLEED | Named.LEECH, null),
    JANE(13, "jane", "Jane the Killer", 230, 14, 1.05, ProxyEntity.RIGID, 0.98, Way.NIGHT, () -> ModItems.KNIFE.get(), "Jane's Knife", null,
            Named.DOUBLE | Named.HIT_RUN, "don't go to sleep. you won't wake up."),
    LIU(14, "liu", "Homicidal Liu", 240, 14, 1.03, ProxyEntity.TWITCH, 1.0, Way.NIGHT, () -> ModItems.KNIFE.get(), "Liu's Knife", null,
            Named.RAGE | Named.BLEED, "have you seen my brother?"),
    NINA(15, "nina", "Nina the Killer", 210, 13, 1.08, ProxyEntity.BOLT, 0.95, Way.NIGHT, () -> ModItems.KNIFE.get(), "Nina's Knife", null,
            Named.DOUBLE | Named.LUNGE, "go to sleep, my prince."),
    KAGEKAO(16, "kagekao", "Kagekao", 230, 13, 1.1, ProxyEntity.BOLT, 0.98, Way.NIGHT, null, null, null,
            Named.BLINK | Named.LUNGE | Named.HIT_RUN, "heh. heh heh."),
    LAUGHING_JACK(17, "laughing_jack", "Laughing Jack", 280, 15, 1.0, ProxyEntity.DRIFT, 1.25, Way.NIGHT, null, null, null,
            Named.BLINK | Named.BLEED | Named.RAGE, "want some candy?"),
    PAINTER(18, "painter", "Bloody Painter", 230, 13, 1.0, ProxyEntity.RIGID, 1.0, Way.NIGHT, () -> ModItems.KNIFE.get(), "Palette Knife", () -> Items.BRUSH,
            Named.BLIND | Named.BLEED, "hold still. the red is still wet."),
    SCARS(19, "scars", "Mr. Scars", 270, 15, 0.98, ProxyEntity.LIMP, 1.05, Way.NIGHT, () -> ModItems.KNIFE.get(), "Mr. Scars' Knife", null,
            Named.BLEED | Named.RAGE | Named.NO_PAIN, null),

    // ---- at one of their camps
    MASKY(20, "masky", "Masky", 260, 14, 1.05, ProxyEntity.RIGID, 1.02, Way.CAMP, () -> Items.LIGHTNING_ROD, "Masky's Pipe", null,
            Named.LUNGE | Named.RAGE | Named.HEAVY, null),
    DEADHEAD(21, "deadhead", "DeadHead", 280, 15, 0.96, ProxyEntity.PROWL, 1.06, Way.CAMP, () -> Items.CHAIN, "DeadHead's Chain", null,
            Named.PULL | Named.HEAVY, null),
    FIREBRAND(22, "firebrand", "Firebrand", 250, 14, 1.0, ProxyEntity.RIGID, 1.0, Way.CAMP, () -> Items.FLINT_AND_STEEL, "Firebrand's Lighter", null,
            Named.FIRE | Named.NO_PAIN | Named.RAGE, null),
    SWAIN(23, "swain", "Swain", 230, 13, 1.04, ProxyEntity.DRIFT, 1.0, Way.CAMP, () -> Items.IRON_SWORD, "Swain's Stage Sword", null,
            Named.DISARM | Named.HIT_RUN | Named.DOUBLE, "places, everyone."),

    // ---- when you turn the dial on an old radio
    OBSERVER(24, "observer", "The Observer", 250, 13, 1.0, ProxyEntity.RIGID, 1.0, Way.RADIO, null, null, null,
            Named.BLINK | Named.STATIC | Named.BLIND, "we have been watching. as always."),
    CURSOR(25, "cursor", "Cursor", 210, 12, 1.06, ProxyEntity.TWITCH, 0.95, Way.RADIO, null, null, null,
            Named.BLINK | Named.STATIC | Named.SLOW, null),

    // ---- up an old lookout tower
    PERSOLUS(26, "persolus", "Persolus", 300, 16, 0.9, ProxyEntity.LIMP, 1.0, Way.TOWER, () -> Items.STICK, "Persolus's Walking Stick", null,
            Named.SLOW | Named.HEAVY | Named.NO_PAIN, "i came up here to be left alone."),
    PUPPETEER(27, "puppeteer", "The Puppeteer", 240, 13, 0.98, ProxyEntity.DRIFT, 1.08, Way.TOWER, null, null, () -> Items.STRING,
            Named.PULL | Named.SLOW | Named.BLINK, "i can see the strings on you."),

    // ---- at an old well, when you look down it
    ANN(28, "ann", "Nurse Ann", 260, 14, 1.0, ProxyEntity.RIGID, 1.02, Way.WELL, () -> Items.SHEARS, "Ann's Bone Shears", null,
            Named.BLEED | Named.LEECH | Named.SLOW, "you're next on my list. hold still.");

    /** How you come to meet one. */
    public enum Way { SENT, NIGHT, CAMP, RADIO, TOWER, WELL }

    /** What's saved, and what's told to whoever's watching: never changes. (0 is nobody in particular.) */
    public final int id;
    /** Their skin: textures/entity/named/&lt;key&gt;.png; and what the commands call them. */
    public final String key;
    public final String name;
    /** Health, and what one blow does (before armor): both exactly these. */
    public final float health, damage;
    /** How fast they get about, against an ordinary one of his people. */
    public final double speed;
    public final int manner;
    public final double scale;
    public final Way way;
    /** What's in their hands (either may be null), and what the thing in the right hand is called once it's yours. */
    @Nullable
    public final Supplier<Item> weapon, offhand;
    @Nullable
    public final String weaponName;
    /** What they do in a fight: see {@link Named}. */
    public final int tricks;
    /** What they say when they first see you (some never say anything). */
    @Nullable
    public final String line;

    NamedProxy(int id, String key, String name, float health, float damage, double speed, int manner, double scale, Way way,
               @Nullable Supplier<Item> weapon, @Nullable String weaponName, @Nullable Supplier<Item> offhand, int tricks, @Nullable String line) {
        this.id = id;
        this.key = key;
        this.name = name;
        this.health = health;
        this.damage = damage;
        this.speed = speed;
        this.manner = manner;
        this.scale = scale;
        this.way = way;
        this.weapon = weapon;
        this.weaponName = weaponName;
        this.offhand = offhand;
        this.tricks = tricks;
        this.line = line;
    }

    public boolean has(int trick) {
        return (tricks & trick) != 0;
    }

    @Nullable
    public static NamedProxy byId(int id) {
        if (id <= 0) return null;
        for (NamedProxy p : values()) if (p.id == id) return p;
        return null;
    }

    @Nullable
    public static NamedProxy byKey(String key) {
        for (NamedProxy p : values()) if (p.key.equals(key)) return p;
        return null;
    }
}
