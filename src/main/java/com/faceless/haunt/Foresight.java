package com.faceless.haunt;

import com.faceless.ai.Deed;
import com.faceless.ai.Sights;
import com.faceless.entity.ProxyEntity;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.level.Level;

/**
 * What would come of it: how a fight with that one would go, whether they'd be there before dark, what'll happen if
 * nobody does anything. Worked out from how things really stand, so that what one of the named ones makes up its mind to
 * do has a reason; and used to stop them doing something plainly stupid when there's no AI to think better of it.
 */
final class Foresight {
    private Foresight() {}

    /** The things worth knowing before making up your mind about anything, just now. */
    static List<String> of(ServerPlayer p, ProxyEntity e, List<Sights.Sight> sees) {
        List<String> out = new ArrayList<>();
        String name = p.getGameProfile().getName();
        int after = 0;
        for (Sights.Sight s : sees) {
            if (out.size() >= 5) break;
            if (s.entity() instanceof Mob m && m instanceof Enemy && !(m instanceof ProxyEntity)) {
                boolean on = m.getTarget() == p || m.getTarget() == e;
                if (on) after++;
                out.add("the " + s.what() + ": " + fight(p, e, m) + (on ? ". it's after " + (m.getTarget() == p ? name : "you") + " already, so if nobody does anything it gets here in a few seconds" : ". it hasn't noticed either of you yet"));
            } else if (s.kind() == Sights.Kind.PLACE) {
                double d = Math.sqrt(p.distanceToSqr(s.at()));
                if (d < 24) continue;
                int walk = (int) (d / 4.2 * 1.35 * 20); // (nobody walks straight)
                String dark = "";
                if (p.level().dimension() == Level.OVERWORLD) {
                    long t = p.level().getDayTime() % 24000;
                    dark = t >= 13000 && t < 23000 ? ", in the dark, with things about" : t < 13000 && t + walk > 13000 ? ", and it'll be dark before you're there" : ", and it'll still be light";
                }
                out.add("walking to " + (s.what().equals("home") ? name + "'s home" : "the " + s.what()) + ": " + (walk < 1200 ? "less than a minute" : "about " + Math.round(walk / 1200f) + " minutes") + dark);
            }
        }
        if (after > 2) out.add(after + " of them at once is too many to stand in the middle of: they'd have to be got one at a time");
        if (p.getHealth() <= 7f) out.add(name + " is badly hurt: another " + (p.getHealth() <= 4 ? "hit or two" : "few hits") + " would kill them. eating and sitting still for a while would mend it");
        else if (p.getFoodData().getFoodLevel() <= 6) out.add(name + " is hungry enough that they can't run, and nothing that's hurt on them will heal till they eat");
        if (e.getHealth() < e.getMaxHealth() * 0.35f) out.add("you're badly hurt yourself: in another long fight you'd lose, and have to leave them to it");
        if (e.level().dimension() == Level.OVERWORLD && out.size() < 5) {
            long t = e.level().getDayTime() % 24000;
            if (t > 10800 && t < 13000) out.add("it'll be dark in about " + Math.max(1, (13000 - t) / 1200) + (13000 - t < 2400 ? " minute" : " minutes") + ", and then things come out");
        }
        return out;
    }

    private static String fight(ServerPlayer p, ProxyEntity e, Mob m) {
        if (m instanceof Creeper c) {
            double d = c.distanceTo(p);
            return "if you go for it by hand it'll blow up in your face" + (d < 7 ? ", and take " + p.getGameProfile().getName() + " with it. better to get them away from it first" : ", but far enough from "
                    + p.getGameProfile().getName() + " not to hurt them");
        }
        if (m instanceof EnderMan) return "leave it alone and don't look it in the eye, and it'll leave you alone. start on it and it won't stop";
        double hits = Math.ceil(m.getHealth() / Math.max(1, e.who() == null ? 5 : e.who().damage)), back = m.getAttribute(Attributes.ATTACK_DAMAGE) == null ? 3 : m.getAttributeValue(Attributes.ATTACK_DAMAGE);
        double cost = hits * back * 0.6 / Math.max(1, e.getHealth());
        String how = cost < 0.12 ? "you'd put it down in " + (hits <= 1 ? "one blow" : (int) hits + " blows") + ", easily" : cost < 0.5 ? "you'd win, and it'd hurt" : cost < 1 ? "it could go either way" : "it'd very likely kill you";
        return how + (m instanceof RangedAttackMob ? ". it shoots, so standing off from it is worse than closing in" : "");
    }

    /** Is this plainly a bad idea? What they'd say instead of doing it ("words|what they do if they never speak"), or null. */
    @Nullable
    static String against(ServerPlayer p, ProxyEntity e, Deed d, List<Sights.Sight> sees) {
        if (d.act().equals(Deed.FIGHT)) {
            Sights.Sight s = d.what().isEmpty() ? null : Sights.find(sees, d.what(), Sights.Kind.BEING);
            LivingEntity x = s != null && s.entity() instanceof LivingEntity l ? l : null;
            if (x instanceof Creeper && x.distanceTo(p) < 7) return "not with you stood there. get back first.|holds an arm out in front of you and pushes you back from it.";
            if (x instanceof EnderMan m && m.getTarget() == null) return "leave it. it'll leave us.|shakes their head, and looks at the ground.";
            if (e.getHealth() < e.getMaxHealth() * 0.3f) return "not like this. look at me.|shakes their head, holding their side.";
        }
        if ((d.act().equals(Deed.SIT) || d.act().equals(Deed.FOOD) || d.act().equals(Deed.SCOUT)) && threatened(sees, p, e)) return "in a minute. look behind you.|points past you, at what's coming.";
        if (d.act().equals(Deed.SCOUT) && e.getHealth() < e.getMaxHealth() * 0.3f) return "i wouldn't come back. let me sit a minute.|shakes their head, holding their side.";
        return null;
    }

    static boolean threatened(List<Sights.Sight> sees, ServerPlayer p, ProxyEntity e) {
        for (Sights.Sight s : sees) if (s.entity() instanceof Mob m && m instanceof Enemy && (m.getTarget() == p || m.getTarget() == e) && m.distanceToSqr(p) < 14 * 14) return true;
        return false;
    }
}
