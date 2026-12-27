package com.faceless.haunt;

import com.faceless.haunt.Foretelling.Do;
import com.faceless.haunt.Foretelling.Goal;
import com.faceless.haunt.Foretelling.Learned;
import com.faceless.haunt.Foretelling.State;
import com.faceless.haunt.Foretelling.Then;
import com.faceless.registry.ModAttachments;
import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

/** For the game tests: how he thinks ahead, and what he does about it. Null if all's well, or what's wrong. */
public final class HisMindTests {
    private HisMindTests() {}

    private static final State HOUSE = new State(true, false, false, true, false), FIELD = new State(false, false, false, false, false);

    /** Only the thinking: nothing of the world in it. */
    @Nullable
    public static String thinking() {
        Learned nobody = new Learned();
        var all = EnumSet.allOf(Do.class);
        for (Goal g : Goal.values()) {
            for (int b = 0; b < 32; b++) {
                State s = State.of(b);
                if (s.bits() != b) return "a state isn't what it was";
                var c = Foretelling.choose(g, s, all, Foretelling.MOVES, nobody);
                double from = Foretelling.value(g, s);
                if (c.worth() < from || c.worth() > 1.0001) return g + " from " + s + " is worth " + c.worth();
                if (from >= 1 && c.first() != null) return "he has what he wanted, and goes on";
                if (c.first() == null) continue;
                if (!Foretelling.fits(c.first(), s, g)) return "he can't " + c.first() + " there";
                double sum = 0;
                for (double p : Foretelling.likely(c.first(), s, g, nobody).values()) sum += p;
                if (Math.abs(sum - 1) > 1e-6) return "the chances of what they'd do come to " + sum;
                if (Foretelling.ahead(g, s, c.first(), all, Foretelling.MOVES, nobody).isEmpty()) return "he doesn't look ahead";
            }
        }
        // more than one thing to try is better than one: he's counting on the second if the first doesn't work
        double one = Foretelling.choose(Goal.OUTSIDE, HOUSE, all, 1, nobody).worth(), three = Foretelling.choose(Goal.OUTSIDE, HOUSE, all, 3, nobody).worth();
        if (three <= one + 0.1) return "thinking three moves ahead is no better than one (" + one + ", " + three + ")";
        // someone indoors, wanted in the trees: that's two moves at least, and he starts by getting them out
        Do first = Foretelling.choose(Goal.WOODS, HOUSE, all, Foretelling.MOVES, nobody).first();
        if (first != Do.KNOCK && first != Do.DOOR && first != Do.CALL && first != Do.WAIT) return "to get them into the trees from indoors he'd first " + first;
        // out in a field: he stands on the other side
        first = Foretelling.choose(Goal.WOODS, FIELD, all, Foretelling.MOVES, nobody).first();
        if (first != Do.BLOCK) return "to get them into the trees from a field he'd " + first + ", not stand in their way";
        // someone who never comes to a knock, and always to a voice
        Learned them = new Learned();
        var two = EnumSet.of(Do.KNOCK, Do.CALL);
        for (int i = 0; i < 8; i++) {
            them.saw(Do.KNOCK, true, Then.STAYED);
            them.saw(Do.CALL, true, Then.OUT);
        }
        if (Foretelling.choose(Goal.OUTSIDE, HOUSE, two, 1, them).first() != Do.CALL) return "he hasn't learned that they don't come to a knock";
        if (Foretelling.expected(Do.KNOCK, HOUSE, Goal.OUTSIDE, them) != Then.STAYED) return "he still expects them to come to a knock";
        for (int i = 0; i < 40; i++) them.saw(Do.KNOCK, true, Then.OUT);
        if (Foretelling.expected(Do.KNOCK, HOUSE, Goal.OUTSIDE, them) != Then.OUT || them.times(Do.KNOCK, true) > 13) return "he can't change his mind about them";
        // the ones he looks after, he only ever walks home
        for (Do d : Do.values()) if (Foretelling.fits(d, FIELD, Goal.HOME) && d != Do.STEPS && d != Do.BLOCK) return "he'd " + d + " someone he's looking after";
        return null;
    }

    /** With someone, in a house of planks built at {@code at} (nothing else around): he knocks, they come out; or they don't. */
    @Nullable
    public static String plans(ServerPlayer p, BlockPos at) {
        ServerLevel level = p.serverLevel();
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        d.firstTick = now - HauntData.DAY * 10;
        d.stageOverride = 1;
        List<BlockPos> roof = new java.util.ArrayList<>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) roof.add(at.offset(x, 4, z));
        for (BlockPos b : roof) level.setBlock(b, Blocks.OAK_PLANKS.defaultBlockState(), 2);
        try {
            HisMind.Mind m = d.mind;
            if (!HisMind.look(p).in()) return "under a roof, and he thinks they're outside";
            if (!HisMind.start(p, d, Goal.OUTSIDE, 1, now)) return "he can't think of a way to get them outside";
            Do first = m.doing;
            if (first == null || m.expected == null) return "he's done nothing, or expects nothing of it";
            if (!HisMind.brief(p).contains("Right now you want to get them to come outside")) return "the AI isn't told what he's up to: " + HisMind.brief(p);
            // they sit tight: he sees it, and tries something else
            long t = now;
            for (int i = 0; i < first.seconds + 2; i++) HisMind.tick(p, d, 1, t += 20);
            if (m.learned.times(first, true, Then.STAYED) != 1) return "they stayed in, and he didn't notice (" + first + ")";
            if (m.goal != Goal.OUTSIDE) return "he gave up at once";
            for (int i = 0; i < 40 && m.doing == null; i++) HisMind.tick(p, d, 1, t += 20);
            if (m.doing == null || m.doing == first) return "it didn't work, and he " + (m.doing == null ? "does nothing" : "does the same again");
            // out they come
            Do second = m.doing;
            p.teleportTo(level, at.getX() + 14.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
            HisMind.tick(p, d, 1, t += 20);
            if (m.goal != null || m.got[Goal.OUTSIDE.ordinal()] != 1) return "they came out, and he didn't notice (" + m.goal + ")";
            if (m.learned.times(second, true, Then.OUT) != 1) return "he hasn't learned what got them out";
            if (m.diary.isEmpty() || !m.diary.get(m.diary.size() - 1).contains("it worked")) return "he hasn't written it down: " + m.diary;
            if (d.nextScare < now) return "he goes straight on to the next thing";
            if (HisMind.aside(p, p.getRandom()) == null || HisMind.aside(p, p.getRandom()) != null) return "he should mention it, once";
            // sit tight for all of it: he lets it go
            p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
            for (var him : level.getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, p.getBoundingBox().inflate(80), f -> f.isVictim(p))) him.discard();
            d.breatherUntil = 0;
            if (!HisMind.start(p, d, Goal.OUTSIDE, 1, t)) return "he won't try again";
            for (int i = 0; i < 1000 && m.goal != null; i++) HisMind.tick(p, d, 1, t += 20);
            if (m.goal != null || !m.diary.get(m.diary.size() - 1).contains("didn't work")) return "he never lets it go: " + m.diary;
            // a breather: he drops it
            if (HisMind.start(p, d, Goal.OUTSIDE, 1, t)) {
                d.breatherUntil = t + 5000;
                HisMind.tick(p, d, 1, t += 20);
                if (m.goal != null) return "he should leave them alone when they're being let rest";
                d.breatherUntil = 0;
            }
            // someone he'd never hurt: nothing but walking them home
            d.beloved = true;
            for (int i = 0; i < 40; i++) if (HisMind.begin(p, d, 3, t)) return "he plays games with the one he loves, in their own house";
            HisMind.wants(p, "woods");
            if (m.next != null) return "he shouldn't want that of them";
            d.beloved = false;
            HisMind.wants(p, " Woods ");
            if (m.next != Goal.WOODS) return "he forgot what he'd decided to want";
            HisMind.wants(p, "their soul");
            if (m.next != Goal.WOODS) return "nonsense changed his mind";
            // it's all kept
            com.faceless.ai.Events.note(p, "gaze", "they held your gaze");
            com.faceless.ai.Events.note(p, "gaze", "they held your gaze");
            if (m.diary.stream().filter(s -> s.contains("|gaze|")).count() != 1) return "the same thing twice in a day: " + m.diary;
            HisMind.said(p, new String[] {"hello", "hello.", "0", "none"});
            HisMind.expects(p, "they'll ask who you are");
            CompoundTag kept = m.save();
            HisMind.Mind again = new HisMind.Mind();
            again.load(kept);
            if (!again.save().equals(kept) || again.diary.size() != m.diary.size() || again.said.size() != 1) return "he doesn't remember it as it was";
            again.load(new CompoundTag());
            if (again.next != null || !again.diary.isEmpty()) return "an old save should be nothing at all";
            for (int i = 0; i < 4; i++) m.learned.saw(Do.DOOR, true, Then.STAYED);
            String b = HisMind.brief(p);
            if (!b.contains("HOW THEY ARE") || !b.contains("WHAT HAS HAPPENED BETWEEN YOU")) return "the AI isn't told what he's learned: " + b;
            return null;
        } finally {
            for (BlockPos b : roof) level.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
            for (var him : level.getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, p.getBoundingBox().inflate(80), f -> f.isVictim(p))) him.discard();
        }
    }


    /** In a field with trees on one side of them: he stands on the other, they go into the trees, and that's what he wanted. */
    @Nullable
    public static String blocks(ServerPlayer p, BlockPos at) {
        ServerLevel level = p.serverLevel();
        HauntData d = p.getData(ModAttachments.HAUNT);
        long now = p.getServer().overworld().getGameTime();
        d.stageOverride = 3;
        d.breatherUntil = 0;
        d.mind.drop();
        d.mind.learned.load(new int[0]);
        for (int cx = -4; cx <= 4; cx++) for (int cz = -4; cz <= 4; cz++) level.setChunkForced((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz, true);
        List<BlockPos> trees = new java.util.ArrayList<>();
        for (int x = 14; x <= 32; x++) for (int z = -12; z <= 12; z++) trees.add(at.offset(x, 6, z));
        for (BlockPos b : trees) level.setBlock(b, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 2);
        try {
            p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
            var way = HisMind.toTrees(p);
            if (way == null || way.x < 0.7) return "he can't tell where the trees are: " + way;
            State s = HisMind.look(p);
            if (s.in() || s.trees()) return "in a field, and he thinks " + s;
            if (!HisMind.start(p, d, Goal.WOODS, 3, now)) return "he can't think of a way to get them into the trees";
            if (d.mind.doing != Do.BLOCK) return "he " + d.mind.doing + "s instead of standing in their way";
            var him = level.getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, p.getBoundingBox().inflate(80), f -> f.isVictim(p));
            if (him.size() != 1) return "there should be one of him: " + him.size();
            var from = him.get(0).position().subtract(p.position());
            if (from.x > -3) return "he's standing on the side the trees are: " + from;
            him.get(0).discard();
            p.teleportTo(level, at.getX() + 22.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
            d.mind.saw = true;
            HisMind.tick(p, d, 3, now + 20);
            if (d.mind.goal != null || d.mind.learned.times(Do.BLOCK, false, Then.TREES) != 1) return "they went where he wanted, and he didn't notice (" + HisMind.look(p) + ", with " + level.players().stream().filter(o -> o != p).map(o -> o.getGameProfile().getName() + " " + (int) o.distanceTo(p) + " away").toList() + ")";
            return null;
        } finally {
            for (BlockPos b : trees) level.setBlock(b, Blocks.AIR.defaultBlockState(), 2);
            for (var him : level.getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, p.getBoundingBox().inflate(120), f -> f.isVictim(p))) him.discard();
            for (int cx = -4; cx <= 4; cx++) for (int cz = -4; cz <= 4; cz++) level.setChunkForced((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz, false);
        }
    }
}
