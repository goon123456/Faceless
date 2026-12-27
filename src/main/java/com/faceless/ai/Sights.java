package com.faceless.ai;

import com.faceless.entity.FacelessEntity;
import com.faceless.entity.ProxyEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * What one of the named ones can see from where it stands, each thing by a name it can use for it: people and animals,
 * things lying about, what's been built, and the places it knows the way to. What it says about the place comes from
 * this, and what it does is done to one of these; it can't talk about, or go to, what isn't there.
 */
public final class Sights {
    private Sights() {}

    public enum Kind { BEING, ITEM, BLOCK, PLACE }

    /** {@code what}: "zombie", "3 apples", "chest", "home". {@code note}: "coming at Sam", or nothing. */
    public record Sight(String what, Kind kind, @Nullable Entity entity, BlockPos pos, String note) {
        public Vec3 at() {
            return entity != null ? entity.position() : Vec3.atBottomCenterOf(pos);
        }
    }

    public static List<Sight> of(ProxyEntity e, ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        List<Sight> all = new ArrayList<>(beings(level, e, p));
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, e.getBoundingBox().inflate(14, 6, 14), i -> i.isAlive() && !i.getItem().isEmpty());
        items.sort(Comparator.comparingDouble(e::distanceToSqr));
        for (ItemEntity i : items.subList(0, Math.min(5, items.size()))) all.add(new Sight(count(i.getItem()), Kind.ITEM, i, i.blockPosition(), "on the ground"));
        all.addAll(blocks(level, e));
        all.addAll(places(level, p));
        return all;
    }

    private static List<Sight> beings(ServerLevel level, ProxyEntity e, ServerPlayer p) {
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(26, 10, 26),
                x -> x != e && x != p && x.isAlive() && !x.isInvisible() && !(x instanceof ArmorStand) && !(x instanceof FacelessEntity) && !x.isSpectator() && e.hasLineOfSight(x));
        near.sort(Comparator.comparingDouble(e::distanceToSqr));
        List<Sight> out = new ArrayList<>();
        for (LivingEntity x : near) {
            if (out.size() == 8) break;
            String name = x instanceof ServerPlayer o ? o.getGameProfile().getName() : x instanceof ProxyEntity o ? o.who() != null ? o.who().name : "another proxy"
                    : x.getName().getString().toLowerCase(Locale.ROOT), note = "";
            LivingEntity after = x instanceof Mob m ? m.getTarget() : null;
            if (after == p) note = "coming for " + p.getGameProfile().getName();
            else if (after == e) note = "coming for you";
            else if (x instanceof OwnableEntity o && p.getUUID().equals(o.getOwnerUUID())) note = p.getGameProfile().getName() + "'s own";
            else if (x.getHealth() < x.getMaxHealth() * 0.4f) note = "hurt";
            // (a herd's one thing to look at, not nine)
            boolean had = false;
            for (int i = 0; i < out.size() && note.isEmpty(); i++) had |= out.get(i).what().equals(name) && out.get(i).note().isEmpty();
            if (!had) out.add(new Sight(name, Kind.BEING, x, x.blockPosition(), note));
        }
        return out;
    }

    /** What a block's called, if it's anything anyone would mention. */
    @Nullable
    private static String named(BlockState s) {
        if (s.isAir()) return null;
        if (s.is(BlockTags.BEDS)) return "bed";
        if (s.is(Blocks.CHEST) || s.is(Blocks.BARREL) || s.is(Blocks.TRAPPED_CHEST)) return "chest";
        if (s.is(Blocks.CRAFTING_TABLE)) return "crafting table";
        if (s.getBlock() instanceof AbstractFurnaceBlock) return "furnace";
        if (s.getBlock() instanceof CampfireBlock) return s.getValue(CampfireBlock.LIT) ? "campfire" : "dead campfire";
        if (s.is(BlockTags.DOORS)) return "door";
        if (s.getBlock() instanceof SignBlock) return "sign";
        if (s.is(Blocks.LANTERN) || s.getBlock() instanceof TorchBlock) return "light";
        if (s.is(Blocks.LADDER)) return "ladder";
        if (s.is(Blocks.JUKEBOX) || s.is(Blocks.BELL) || s.is(Blocks.ANVIL) || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.SPAWNER) || s.is(Blocks.BOOKSHELF) || s.is(Blocks.CAKE)
                || s.is(BlockTags.BEEHIVES)) return s.getBlock().getName().getString().toLowerCase(Locale.ROOT);
        if (s.getBlock() instanceof CropBlock c && c.isMaxAge(s)) return "ripe " + s.getBlock().getName().getString().toLowerCase(Locale.ROOT).replace(" crops", "");
        if (s.getFluidState().is(FluidTags.LAVA)) return "lava";
        if (s.getFluidState().is(FluidTags.WATER) && s.is(Blocks.WATER)) return "water";
        if (s.is(BlockTags.FLOWERS)) return "flowers";
        return null;
    }

    private static List<Sight> blocks(ServerLevel level, ProxyEntity e) {
        Map<String, BlockPos> nearest = new LinkedHashMap<>();
        BlockPos from = e.blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(from.offset(-11, -3, -11), from.offset(11, 4, 11))) {
            String n = named(level.getBlockState(q));
            if (n == null) continue;
            BlockPos had = nearest.get(n);
            if (had == null || q.distSqr(from) < had.distSqr(from)) nearest.put(n, q.immutable());
        }
        List<Sight> out = new ArrayList<>();
        nearest.forEach((n, q) -> out.add(new Sight(n, Kind.BLOCK, null, q, "")));
        out.sort(Comparator.comparingDouble(s -> s.pos().distSqr(from)));
        return out.size() > 10 ? new ArrayList<>(out.subList(0, 10)) : out;
    }

    /** Where they could show somebody the way to. */
    private static List<Sight> places(ServerLevel level, ServerPlayer p) {
        List<Sight> out = new ArrayList<>();
        BlockPos bed = p.getRespawnPosition();
        if (bed != null && p.getRespawnDimension() == level.dimension()) out.add(new Sight("home", Kind.PLACE, null, bed, "where " + p.getGameProfile().getName() + " lives"));
        if (level.dimension() == Level.OVERWORLD) {
            level.getPoiManager().findClosest(t -> t.is(PoiTypes.MEETING), p.blockPosition(), 128, PoiManager.Occupancy.ANY)
                    .ifPresent(v -> out.add(new Sight("village", Kind.PLACE, null, v, "")));
        }
        return out;
    }

    // ================================================================ in words

    /** "zombie (6 steps north, coming for Sam); chest (3 steps east)". */
    public static String describe(List<Sight> all, Vec3 from) {
        StringBuilder b = new StringBuilder();
        for (Sight s : all) {
            b.append(b.isEmpty() ? "" : "; ").append(s.what()).append(" (").append(where(from, s.at())).append(s.note().isEmpty() ? "" : ", " + s.note()).append(')');
        }
        return b.toString();
    }

    public static String where(Vec3 from, Vec3 to) {
        double dx = to.x - from.x, dz = to.z - from.z, d = Math.sqrt(dx * dx + dz * dz);
        String up = to.y - from.y > 4 ? " and up" : to.y - from.y < -4 ? " and down" : "";
        if (d < 2.5) return "right here" + up;
        return (d < 40 ? (int) Math.round(d) + " steps " : "about " + Math.round(d / 10) * 10 + " steps ") + heading(dx, dz) + up;
    }

    private static final String[] WAYS = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};

    static String heading(double dx, double dz) {
        return WAYS[Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 45.0), 8)];
    }

    /** "north" -> that way; or null. */
    @Nullable
    public static Vec3 way(String word) {
        double x = (word.contains("east") ? 1 : 0) - (word.contains("west") ? 1 : 0), z = (word.contains("south") ? 1 : 0) - (word.contains("north") ? 1 : 0);
        return x == 0 && z == 0 ? null : new Vec3(x, 0, z).normalize();
    }

    static String count(ItemStack s) {
        String n = s.getHoverName().getString().toLowerCase(Locale.ROOT);
        return s.getCount() == 1 ? n : s.getCount() + " " + n;
    }

    // ================================================================ which one is meant

    /** The one of these that {@code what} means, or null. */
    @Nullable
    public static Sight find(List<Sight> all, String what, @Nullable Kind only) {
        Sight best = null;
        int most = 0;
        for (Sight s : all) {
            if (only != null && s.kind() != only) continue;
            int n = s.kind() == Kind.ITEM && s.entity() instanceof ItemEntity i && matches(i.getItem(), what) ? 3 : alike(what, s.what());
            if (n > most) {
                most = n;
                best = s;
            }
        }
        return best;
    }

    /** How many words they have in common (one thing or several of it, all the same). */
    private static int alike(String a, String b) {
        int n = 0;
        for (String x : a.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (x.length() < 3 || x.equals("the") || x.equals("their") || x.equals("your")) continue;
            for (String y : b.toLowerCase(Locale.ROOT).split("[^a-z]+")) if (y.length() > 2 && one(x).equals(one(y))) n++;
        }
        return n;
    }

    private static String one(String w) {
        if (w.equals("house") || w.equals("bed")) return w.equals("house") ? "home" : w;
        if (w.endsWith("ves")) return w.substring(0, w.length() - 3) + "f";
        if (w.endsWith("ies")) return w.substring(0, w.length() - 3) + "y";
        return w.endsWith("s") && !w.endsWith("ss") && w.length() > 3 ? w.substring(0, w.length() - 1) : w;
    }

    /** Would anybody call this {@code what}? "food", "wood", "a weapon" and "anything" count too. */
    public static boolean matches(ItemStack s, String what) {
        if (s.isEmpty()) return false;
        String w = " " + what.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ").trim() + " ";
        if (w.isBlank() || w.matches(".* (?:anything|something|stuff|things?|everything|it|them|that|those|items?) .*")) return true;
        if (alike(what, s.getHoverName().getString()) > 0 || alike(what, BuiltInRegistries.ITEM.getKey(s.getItem()).getPath()) > 0) return true;
        if (w.matches(".* (?:food|eat|snack|dinner) .*")) return s.has(net.minecraft.core.component.DataComponents.FOOD);
        if (w.matches(".* (?:wood|logs?) .*")) return s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS);
        if (w.matches(".* (?:weapons?|knife) .*")) return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES);
        if (w.matches(".* (?:tools?) .*")) return s.is(ItemTags.PICKAXES) || s.is(ItemTags.SHOVELS) || s.is(ItemTags.AXES);
        if (w.matches(".* (?:lights?) .*")) return Senses.isLight(s);
        return w.contains(" meat ") && s.is(ItemTags.MEAT);
    }
}
