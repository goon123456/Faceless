package com.faceless.death;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;

/**
 * How bodies nobody saw die look (the ones on his trees, the child with him): a villager, or a person
 * wearing one of the game's own skins, one of the mod's, or one from the server's skins folder.
 */
public final class BodyLooks {
    private BodyLooks() {}

    public static final List<String> BUILTIN = List.of("steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri");
    public static final List<String> MOD = List.of("hiker", "camper", "scout", "jogger", "photographer", "ranger", "student", "fisher",
            "artist", "woodsman", "kid", "runaway");
    private static final String[] TYPES = {"plains", "taiga", "snow", "savanna", "desert", "jungle", "swamp"};
    private static final String[] JOBS = {"none", "farmer", "fisherman", "shepherd", "fletcher", "librarian", "cartographer", "cleric",
            "armorer", "weaponsmith", "toolsmith", "butcher", "leatherworker", "mason", "nitwit"};

    /** A person wearing {@code skin} ("mod:hiker", "builtin:wide/steve", "folder:name"). */
    public static CompoundTag person(String skin, boolean masked, String name) {
        CompoundTag l = new CompoundTag();
        l.putString("kind", "faceless:person");
        l.putString("skin", skin);
        l.putBoolean("slim", skin.startsWith("builtin:slim/"));
        l.putBoolean("masked", masked);
        if (!name.isEmpty()) l.putString("name", name);
        return l;
    }

    /** Any person's skin: the game's own, the mod's, or (if the server has any) the skins folder's. */
    public static String randomSkin(RandomSource r) {
        List<String> folder = DeathSync.folderNames();
        float roll = r.nextFloat();
        if (!folder.isEmpty() && roll < 0.2f) return "folder:" + folder.get(r.nextInt(folder.size()));
        if (roll < 0.55f) return "mod:" + MOD.get(r.nextInt(MOD.size()));
        return "builtin:" + (r.nextBoolean() ? "wide/" : "slim/") + BUILTIN.get(r.nextInt(BUILTIN.size()));
    }

    /** A villager of any kind and job. */
    public static CompoundTag villager(RandomSource r, boolean baby) {
        CompoundTag l = new CompoundTag();
        l.putString("kind", "minecraft:villager");
        CompoundTag data = new CompoundTag();
        CompoundTag vd = new CompoundTag();
        vd.putString("type", "minecraft:" + TYPES[r.nextInt(TYPES.length)]);
        vd.putString("profession", "minecraft:" + (baby ? "none" : JOBS[r.nextInt(JOBS.length)]));
        vd.putInt("level", 1);
        data.put("VillagerData", vd);
        if (baby) data.putInt("Age", -24000);
        l.put("data", data);
        return l;
    }
}
