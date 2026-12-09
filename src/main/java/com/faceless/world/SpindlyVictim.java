package com.faceless.world;

import com.faceless.death.BodyLooks;
import com.faceless.entity.CorpseEntity;
import com.faceless.registry.ModItems;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.LevelAccessor;

/**
 * Who's on his tree: someone in one of the game's skins, the mod's, or one from the server's skins folder; or a
 * villager; very rarely one of his own, still masked. Run through on the low branch, been there days. And at the foot
 * of the tree, lying where it fell, their camcorder: the last thing it saw is still on the tape.
 */
public final class SpindlyVictim {
    private SpindlyVictim() {}

    /** The camcorder's tape: what's on it (see the client's FootageReplay), cleared once it's been watched; and the tree it ends at. */
    public static final String FOOTAGE = "faceless_footage", FOOTAGE_AT = "faceless_footage_at";

    /**
     * A body for {@code tree}, on its branch (not yet in the world), looking like {@code looks} (see BodyLooks), or
     * anyone (null). {@code server}: the level it'll be in.
     */
    public static CorpseEntity body(ServerLevel server, SpindlyTree.Grown tree, RandomSource r, @Nullable CompoundTag looks) {
        if (looks == null) {
            float roll = r.nextFloat();
            looks = roll < 0.03f ? BodyLooks.person(BodyLooks.randomSkin(r), true, "")
                    : roll < 0.33f ? BodyLooks.villager(r, false) : BodyLooks.person(BodyLooks.randomSkin(r), false, "");
        }
        boolean his = looks.getBoolean("masked");
        CorpseEntity body = CorpseEntity.create(server);
        body.setLooks(looks);
        body.setLie(CorpseEntity.Lie.IMPALED);
        body.setPreserved(true);
        body.setAnchor(tree.impale());
        BlockPos at = tree.impale();
        body.moveTo(at.getX() + 0.5, at.getY() - 0.7, at.getZ() + 0.5, tree.out().toYRot(), 0f);
        body.setDied(server.getGameTime() - (2 + r.nextInt(20)) * 24000L);
        // a few things still on them (a person: a villager carries nothing on its body)
        if (!body.person()) return body;
        ItemStack[] things = his
                ? new ItemStack[] {new ItemStack(ModItems.KNIFE.get()), new ItemStack(ModItems.CHARCOAL.get())}
                : new ItemStack[] {new ItemStack(Items.TORCH, 2 + r.nextInt(6)), new ItemStack(Items.BREAD, r.nextInt(3)),
                new ItemStack(Items.PAPER, r.nextInt(4)), r.nextInt(4) == 0 ? new ItemStack(Items.COMPASS) : ItemStack.EMPTY};
        int slot = 0;
        for (ItemStack st : things) if (!st.isEmpty() && r.nextFloat() < 0.75f) body.items.setItem(slot++, st);
        return body;
    }

    /**
     * Not always through the chest on the low branch: up in the crown on three at once; sat down onto the branch's
     * upturned point, it up through them and out of the top of the head; laid face up over its end, it up through the
     * back; or against the trunk, it through the neck (see ImpaleWay). Only where there's the room for it.
     */
    private static void another(LevelAccessor level, SpindlyTree.Grown tree, CorpseEntity body, RandomSource r) {
        int n = r.nextInt(100);
        com.faceless.death.ImpaleWay way = n < 35 ? com.faceless.death.ImpaleWay.CHEST : n < 55 ? com.faceless.death.ImpaleWay.CROWN
                : n < 70 ? com.faceless.death.ImpaleWay.STAKE : n < 85 ? com.faceless.death.ImpaleWay.BACK : com.faceless.death.ImpaleWay.THROAT;
        BlockPos tip = tree.impale(), anchor = null;
        Direction out = tree.out();
        switch (way) {
            case CROWN -> {
                var perch = SpindlyTree.crownPerch(level, tree.base(), r, b -> true);
                if (perch != null) {
                    anchor = perch.branch();
                    out = perch.out();
                }
            }
            case STAKE -> anchor = air(level, tip.relative(out), tip.relative(out).above(), tip.relative(out).above(2)) ? tip : null;
            case BACK -> anchor = air(level, tip.relative(out), tip.relative(out, 2), tip.relative(out).above()) ? tip : null;
            case THROAT -> anchor = air(level, tip.relative(out.getOpposite()).below()) ? tip.relative(out.getOpposite()) : null;
            default -> {}
        }
        if (anchor == null) return; // (no room: through the chest, as it was)
        body.setWay(way);
        body.setAnchor(anchor);
        body.moveTo(anchor.getX() + 0.5, anchor.getY() - 0.7, anchor.getZ() + 0.5, out.toYRot(), 0f);
    }

    private static boolean air(LevelAccessor level, BlockPos... at) {
        for (BlockPos p : at) if (!level.getBlockState(p).isAir()) return false;
        return true;
    }

    /** Their camcorder, the tape still in it: their last run, to the tree at {@code tree}. */
    public static ItemStack camcorder(BlockPos tree) {
        ItemStack st = new ItemStack(ModItems.CAMCORDER.get());
        CompoundTag tag = new CompoundTag();
        tag.putString(FOOTAGE, "woods");
        tag.putLong(FOOTAGE_AT, tree.asLong());
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return st;
    }

    /** Is there anything on this camcorder's tape? Which clip. */
    @Nullable
    public static String footage(ItemStack st) {
        CustomData data = st.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        String clip = data.copyTag().getString(FOOTAGE);
        return clip.isEmpty() ? null : clip;
    }

    /** Where the tree is that the tape's run ends at, or null (nothing on it, or it doesn't say). */
    @Nullable
    public static BlockPos footageAt(ItemStack st) {
        CustomData data = st.get(DataComponents.CUSTOM_DATA);
        if (data == null || footage(st) == null) return null;
        CompoundTag tag = data.copyTag();
        return tag.contains(FOOTAGE_AT) ? BlockPos.of(tag.getLong(FOOTAGE_AT)) : null;
    }

    /** Wipes the tape (it's been watched): it's just a camcorder now. */
    public static void wipe(ItemStack st) {
        CustomData data = st.get(DataComponents.CUSTOM_DATA);
        if (data == null) return;
        CompoundTag tag = data.copyTag();
        tag.remove(FOOTAGE);
        tag.remove(FOOTAGE_AT);
        if (tag.isEmpty()) st.remove(DataComponents.CUSTOM_DATA);
        else st.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    /**
     * Their camcorder on the ground by the tree, in a frame nobody can see (so it lies there and stays): somewhere
     * open near the foot of it, on solid ground, in empty air. Null if there's nowhere.
     */
    @Nullable
    public static ItemFrame dropped(ServerLevel server, LevelAccessor level, SpindlyTree.Grown tree, RandomSource r) {
        BlockPos base = tree.base();
        for (int attempt = 0; attempt < 16; attempt++) {
            int dx = r.nextInt(5) - 2, dz = r.nextInt(5) - 2;
            if (dx == 0 && dz == 0) continue;
            BlockPos.MutableBlockPos p = base.offset(dx, 2, dz).mutable();
            for (int i = 0; i < 5 && level.getBlockState(p).isAir() && level.getBlockState(p.below()).isAir(); i++) p.move(Direction.DOWN);
            BlockPos at = p.immutable();
            if (!level.getBlockState(at).isAir() || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) continue;
            if (at.getX() == tree.impale().getX() && at.getZ() == tree.impale().getZ()) continue; // (not right under the body)
            ItemFrame frame = new ItemFrame(server, at, Direction.UP);
            frame.setInvisible(true);
            frame.setSilent(true); // (no clunk of it going in, out here)
            frame.setItem(camcorder(tree.base()), false);
            frame.setSilent(false);
            // Turned some way round. (Not setRotation: that pokes the world's neighbours, and while the world is still
            // being generated that waits on a chunk that's waiting on this: the game hangs.)
            CompoundTag saved = new CompoundTag();
            frame.addAdditionalSaveData(saved);
            saved.putByte("ItemRotation", (byte) r.nextInt(8));
            frame.readAdditionalSaveData(saved);
            return frame;
        }
        return null;
    }

    /** The body on {@code tree} (anyone, or looking like {@code looks}) and its camcorder by it, into the world {@code level}. */
    public static CorpseEntity dress(ServerLevel server, LevelAccessor level, SpindlyTree.Grown tree, RandomSource r, @Nullable CompoundTag looks) {
        boolean anyone = looks == null;
        CorpseEntity body = body(server, tree, r, looks);
        if (anyone && body.person()) another(level, tree, body, r);
        level.addFreshEntity(body);
        ItemFrame frame = dropped(server, level, tree, r);
        if (frame != null) level.addFreshEntity(frame);
        return body;
    }
}
