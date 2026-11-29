package com.faceless.haunt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

/** The admins' saved quests, kept with the world and shared by every admin (admin panel, and his hotbar). */
public final class QuestBook extends SavedData {
    public static final int MAX = 24;

    /** In his words; how long they get (ticks); the reward: 0 his usual, 1 {@code reward}, 2 nothing. */
    public record Entry(String text, long deadline, int rewardMode, ItemStack reward) {}

    private final List<Entry> entries = new ArrayList<>();

    public static QuestBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(QuestBook::new, QuestBook::load, null), "faceless_quests");
    }

    private static QuestBook load(CompoundTag tag, HolderLookup.Provider provider) {
        QuestBook book = new QuestBook();
        for (Tag t : tag.getList("quests", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            ItemStack reward = c.contains("reward") ? ItemStack.parseOptional(provider, c.getCompound("reward")) : ItemStack.EMPTY;
            book.entries.add(new Entry(c.getString("text"), c.getLong("deadline"), c.getInt("rewardMode"), reward));
        }
        return book;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (Entry e : entries) {
            CompoundTag c = new CompoundTag();
            c.putString("text", e.text());
            c.putLong("deadline", e.deadline());
            c.putInt("rewardMode", e.rewardMode());
            if (!e.reward().isEmpty()) c.put("reward", e.reward().save(provider));
            list.add(c);
        }
        tag.put("quests", list);
        return tag;
    }

    public List<Entry> entries() {
        return Collections.unmodifiableList(entries);
    }

    public boolean add(Entry e) {
        if (entries.size() >= MAX) return false;
        entries.add(e);
        setDirty();
        return true;
    }

    public boolean remove(int index) {
        if (index < 0 || index >= entries.size()) return false;
        entries.remove(index);
        setDirty();
        return true;
    }

    /** "his usual reward", "3 Diamond", "nothing". */
    public static String describe(int mode, ItemStack reward) {
        if (mode == 2) return "nothing";
        if (mode == 1 && !reward.isEmpty()) return (reward.getCount() > 1 ? reward.getCount() + " " : "") + reward.getHoverName().getString();
        return "his usual reward";
    }
}
