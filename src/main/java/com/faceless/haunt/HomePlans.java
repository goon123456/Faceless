package com.faceless.haunt;

import com.faceless.Faceless;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.world.ProxyHouse;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Who lives in which house, where they sit and sleep and work in it, and what they say to each other there: read from faceless/homes.txt. */
public final class HomePlans {
    private HomePlans() {}

    /** Somewhere to be in a house (in its own blocks), what they look at from there, how, when (letters: d, s, e), and what they're doing. */
    public record Spot(@Nullable NamedProxy who, Vec3 at, Vec3 look, byte pose, String when, String doing) {
        public boolean suits(NamedProxy n, char part) {
            return (who == null || who == n) && when.indexOf(part) >= 0;
        }
    }

    public record Line(NamedProxy who, String says) {}

    /** Something two or more of them say to each other. {@code kind}: any, supper, you, sent, dead, caught. */
    public record Talk(String kind, List<NamedProxy> who, List<Line> lines) {}

    /** The way up to a loft: the cell at the foot of the ladder, the ladder itself, and the cell at the top. */
    public record Ladder(BlockPos foot, int x, int z, BlockPos top) {}

    public record Plan(ProxyHouse house, List<NamedProxy> live, Map<NamedProxy, BlockPos> beds, @Nullable Ladder ladder, List<Spot> spots, List<Talk> talks) {}

    /** What each of them says by themselves: when they've half heard something, caught someone, lost them, or a friend's come; sat alone; and to him. */
    private static final Map<String, Map<NamedProxy, String[]>> SAYS = new HashMap<>();
    private static final Map<ProxyHouse, Plan> ALL = load();

    public static Plan of(ProxyHouse house) {
        return ALL.get(house);
    }

    /** Where this one lives, or null (some of them don't live anywhere). */
    @Nullable
    public static ProxyHouse home(NamedProxy who) {
        for (Plan p : ALL.values()) if (p.live.contains(who)) return p.house;
        return null;
    }

    public static String[] says(String topic, NamedProxy who) {
        return SAYS.getOrDefault(topic, Map.of()).getOrDefault(who, new String[]{"*looks round."});
    }

    public static String say(String topic, NamedProxy who, RandomSource r) {
        String[] all = says(topic, who);
        return all[r.nextInt(all.length)];
    }

    private static Map<ProxyHouse, Plan> load() {
        Map<ProxyHouse, Plan> all = new EnumMap<>(ProxyHouse.class);
        try (InputStream in = HomePlans.class.getResourceAsStream("/faceless/homes.txt")) {
            if (in == null) throw new IllegalStateException("faceless/homes.txt isn't there");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            Plan plan = null;
            Talk talk = null;
            Map<NamedProxy, String[]> says = null;
            for (String line; (line = r.readLine()) != null; ) {
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (line.startsWith("== ")) {
                    String key = line.substring(3).strip();
                    ProxyHouse h = ProxyHouse.byKey(key);
                    talk = null;
                    plan = null;
                    says = null;
                    if (h != null) all.put(h, plan = new Plan(h, new ArrayList<>(), new EnumMap<>(NamedProxy.class), null, new ArrayList<>(), new ArrayList<>()));
                    else SAYS.put(key, says = new EnumMap<>(NamedProxy.class));
                    continue;
                }
                if (line.startsWith("~ ")) {
                    String[] f = line.substring(2).split("\\|");
                    List<NamedProxy> who = new ArrayList<>();
                    for (String k : f[1].strip().split(" +")) who.add(person(k));
                    plan.talks.add(talk = new Talk(f[0].strip(), who, new ArrayList<>()));
                    continue;
                }
                int c = line.indexOf(':');
                String key = line.substring(0, c).strip(), rest = line.substring(c + 1).strip();
                if (says != null) {
                    says.put(person(key), split(rest));
                } else if (talk != null) {
                    talk.lines.add(new Line(person(key), rest));
                } else {
                    String[] f = split(rest);
                    switch (key) {
                        case "live" -> {
                            for (String k : rest.split(" +")) plan.live.add(person(k));
                        }
                        case "bed" -> plan.beds.put(person(f[0]), block(f[1]));
                        case "ladder" -> {
                            String[] xz = f[1].split(" +");
                            Plan p = new Plan(plan.house, plan.live, plan.beds, new Ladder(block(f[0]), Integer.parseInt(xz[0]), Integer.parseInt(xz[1]), block(f[2])), plan.spots, plan.talks);
                            all.put(plan.house, plan = p);
                        }
                        case "at" -> plan.spots.add(new Spot(f[0].equals("*") ? null : person(f[0]), point(f[1]), point(f[2]), switch (f[3]) {
                            case "sit" -> ProxyEntity.SITTING;
                            case "warm" -> ProxyEntity.WARMING;
                            case "carve" -> ProxyEntity.CARVING;
                            default -> ProxyEntity.NOTHING;
                        }, f[4], f[5]));
                        default -> throw new IllegalStateException("what's this? " + line);
                    }
                }
            }
        } catch (Exception e) {
            Faceless.LOGGER.error("The named proxies' houses: faceless/homes.txt can't be read", e);
        }
        return all;
    }

    private static String[] split(String s) {
        String[] f = s.split("\\|");
        for (int i = 0; i < f.length; i++) f[i] = f[i].strip();
        return f;
    }

    private static NamedProxy person(String key) {
        for (NamedProxy n : NamedProxy.values()) if (n.key.equals(key.strip())) return n;
        throw new IllegalStateException("who's " + key + "?");
    }

    private static Vec3 point(String s) {
        String[] f = s.split(" +");
        return new Vec3(Double.parseDouble(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2]));
    }

    private static BlockPos block(String s) {
        String[] f = s.split(" +");
        return new BlockPos(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]));
    }
}
