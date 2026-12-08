package com.faceless.village;

import com.faceless.haunt.HauntData;
import com.faceless.registry.ModAttachments;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;

/**
 * Who the villagers are: a name each, a way of talking that comes from their job, and, very rarely,
 * a secret. Also how frightened a village is, and whether you live in it.
 */
public final class Villagers {
    private Villagers() {}

    /** How rare his villagers are: about one villager in 150 (so roughly one village in fifteen). */
    public static final float HIS_CHANCE = 1f / 150f;

    /** How they talk, from their job. */
    public enum Voice { SCHOLAR, PIOUS, GOSSIP, CRAFTER, ODD, PLAIN }

    private static final String[] NAMES = {"Ada", "Alder", "Ansel", "Ari", "Bram", "Bree", "Briar", "Calla", "Cato", "Cedric",
            "Clem", "Corin", "Dagny", "Della", "Dorian", "Edda", "Edmund", "Elsie", "Emeric", "Esme", "Ewan", "Fenna", "Fern",
            "Finn", "Flint", "Greta", "Gideon", "Hazel", "Hollis", "Ida", "Ivo", "Jasper", "Juniper", "Kit", "Lark", "Leif",
            "Lettie", "Linus", "Mabel", "Marta", "Milo", "Mira", "Nell", "Niles", "Odile", "Olin", "Orla", "Otto", "Pell",
            "Pippa", "Quill", "Rhea", "Rowan", "Rufus", "Saffi", "Sage", "Silas", "Sorrel", "Tamsin", "Tess", "Theo", "Tobias",
            "Ulla", "Vera", "Wendel", "Willa", "Wren", "Yara", "Yorick", "Zelda", "Agnes", "Barnaby", "Cora", "Edgar", "Ingrid",
            "Ottilie", "Percy", "Ruth", "Walter", "Winnie"};

    /** Their name and secret, decided the first time anyone pays them attention. */
    public static VillagerSoul soul(Villager v) {
        VillagerSoul s = v.getData(ModAttachments.VILLAGER);
        if (!s.decided()) {
            RandomSource r = v.getRandom();
            s.seed = r.nextInt();
            s.name = NAMES[Math.floorMod(s.seed, NAMES.length)];
            boolean his = !v.isBaby() && r.nextFloat() < HIS_CHANCE && v.level() instanceof ServerLevel level && noneOfHisNear(level, v);
            s.kind = his ? VillagerSoul.HIS : VillagerSoul.ORDINARY;
        }
        return s;
    }

    /** One of the taken (never one of his), named without looking round (safe while the world is being made). */
    static void ordinary(Villager v, int seed) {
        VillagerSoul s = v.getData(ModAttachments.VILLAGER);
        s.seed = seed;
        s.name = NAMES[Math.floorMod(seed, NAMES.length)];
        s.kind = VillagerSoul.ORDINARY;
    }

    /** At most one of his to a village. */
    static boolean noneOfHisNear(ServerLevel level, Villager v) {
        for (Villager o : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(96), o -> o != v)) {
            VillagerSoul s = o.getData(ModAttachments.VILLAGER);
            if (s.his()) return false;
        }
        return true;
    }

    public static String job(Villager v) {
        String n = v.getVillagerData().getProfession().name();
        int colon = n.indexOf(':');
        return (colon >= 0 ? n.substring(colon + 1) : n).toLowerCase(Locale.ROOT);
    }

    public static Voice voice(Villager v) {
        return switch (job(v)) {
            case "librarian", "cartographer" -> Voice.SCHOLAR;
            case "cleric" -> Voice.PIOUS;
            case "farmer", "shepherd", "fisherman" -> Voice.GOSSIP;
            case "armorer", "weaponsmith", "toolsmith", "fletcher", "mason", "leatherworker", "butcher" -> Voice.CRAFTER;
            case "nitwit" -> Voice.ODD;
            default -> Voice.PLAIN;
        };
    }

    /** "Elsie the Farmer"; "Elsie" for someone with no job yet. */
    public static String title(Villager v, VillagerSoul s) {
        String job = job(v);
        if (job.equals("none") || job.isEmpty()) return s.name;
        if (job.equals("nitwit")) return s.name + " the Odd One";
        return s.name + " the " + Character.toUpperCase(job.charAt(0)) + job.substring(1).replace('_', ' ');
    }

    /** What their job is called, in a sentence ("farmer"; "villager" with none). */
    public static String jobWord(Villager v) {
        String job = job(v);
        return job.equals("none") || job.equals("nitwit") || job.isEmpty() ? "villager" : job.replace('_', ' ');
    }

    /**
     * What a villager called {@code name} (a {@code job}) says to {@code message} with no AI to ask, at this much fear
     * (0 calm, 1 uneasy, 2 terrified); {@code avoid} is what they said last.
     */
    public static String smallTalk(String message, int mood, String name, String job, String avoid, net.minecraft.util.RandomSource r) {
        return VillagerChat.fallback(message, Math.max(0, Math.min(2, mood)), name, job, avoid, r);
    }

    /** The heart of their village: the bell they meet at, or their bed, or just where they are. */
    public static BlockPos center(Villager v) {
        var brain = v.getBrain();
        for (MemoryModuleType<GlobalPos> m : java.util.List.of(MemoryModuleType.MEETING_POINT, MemoryModuleType.HOME)) {
            if (brain.checkMemory(m, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
                var pos = brain.getMemory(m);
                if (pos.isPresent() && pos.get().dimension() == v.level().dimension()) return pos.get().pos();
            }
        }
        return v.blockPosition();
    }

    /** Where {@code p} lives, if it's in a village (their bed is there): the bed. Otherwise null. */
    @Nullable
    public static BlockPos homeVillage(ServerPlayer p) {
        BlockPos bed = p.getRespawnPosition();
        if (bed == null || p.getRespawnDimension() != Level.OVERWORLD) return null;
        return p.getServer().overworld().isCloseToVillage(bed, 3) ? bed : null;
    }

    /** True if {@code p} lives in {@code v}'s village. */
    public static boolean neighbour(ServerPlayer p, Villager v) {
        BlockPos home = homeVillage(p);
        return home != null && v.level().dimension() == Level.OVERWORLD && home.distSqr(v.blockPosition()) < 96 * 96;
    }

    /** How frightened they are, talking to {@code p}: 0 calm, 1 uneasy (he has started showing himself), 2 afraid. */
    public static int mood(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        return Math.min(2, d.stage(now));
    }

    /** How sure they are that {@code p} is his: 0 not at all, 1 they suspect it, 2 they're sure. */
    public static int suspicion(HauntData d) {
        return d.suspicion >= 60 ? 2 : d.suspicion >= 25 ? 1 : 0;
    }

    /** Night, as the villagers count it: from dusk until dawn. */
    public static boolean night(ServerLevel level) {
        long t = level.getDayTime() % 24000;
        return t >= 13000 && t < 23000;
    }

    /** Is anyone looking at this spot (or standing right by it)? */
    public static boolean watched(ServerLevel level, BlockPos pos) {
        var c = net.minecraft.world.phys.Vec3.atCenterOf(pos);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            double d = p.position().distanceToSqr(c);
            // (the whole screen, even at a wide field of view, and then some: they never move where anyone could catch it)
            if (d < 6 * 6 || (d < 96 * 96 && com.faceless.haunt.Torment.isInView(p, c, 0.1))) return true;
        }
        return false;
    }
}
