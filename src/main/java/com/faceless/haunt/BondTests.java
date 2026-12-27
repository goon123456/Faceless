package com.faceless.haunt;

import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModAttachments;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;

/** What the game tests check of who feels what for whom (Bonds, HisHeart) that nothing outside this package can see. */
public final class BondTests {
    private BondTests() {}

    public static boolean holding(ProxyEntity e) {
        return e.named().listening();
    }

    /** What's wrong, or null. Leaves nothing behind but {@code p}'s own feelings about it. */
    @Nullable
    public static String check(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        String[][] said = {{"i love you", "LOVE"}, {"I'm in love with you toby", "LOVE"}, {"will you go out with me?", "LOVE"}, {"i love your mask", "OTHER"}, {"i don't love you", "OVER"},
                {"i think we should break up", "OVER"}, {"yes", "YES"}, {"yeah, i do", "YES"}, {"i feel the same", "YES"}, {"no, sorry", "NO"}, {"can we just be friends", "OTHER"}, {"let's stay friends", "NO"},
                {"i built a house", "OTHER"}, {"i know", "OTHER"}, {"no i love you too", "LOVE"}};
        for (String[] s : said) if (Bonds.read(s[0]) != Bonds.Say.valueOf(s[1])) return "'" + s[0] + "' is " + Bonds.read(s[0]) + ", not " + s[1];
        for (String s : new String[]{"i'm 14", "im 12 lol", "i am only 16", "i'm a kid", "i'm in middle school"}) if (!Bonds.saysChild(s)) return "that's a child: " + s;
        for (String s : new String[]{"i'm 25", "i'm at 12 hearts", "i'm 15 blocks away", "i'm 10 minutes in", "i have 14 pages", "i'm a wizard"}) if (Bonds.saysChild(s)) return "that isn't: " + s;

        // the ones who can fall in love: grown up in their own stories, every one of them
        java.util.Set<String> grown = java.util.Set.of("masky", "hoodie", "eyeless_jack", "cat_hunter", "nathan", "swain", "firebrand", "alex", "observer", "scars", "persolus", "cursor", "ann", "runner");
        for (NamedProxy who : NamedProxy.values()) if (Bonds.romance(p, who) != grown.contains(who.key)) return who.name + ": romance " + Bonds.romance(p, who);

        // it takes days, and saying it is what does it; then two at once, and it all goes wrong
        Bonds.closer(p, NamedProxy.ANN, 50, true);
        if (Bonds.of(p, NamedProxy.ANN).trust > 10) return "nobody comes round in a day: " + Bonds.of(p, NamedProxy.ANN).trust;
        Bonds.set(p, NamedProxy.ANN, 75);
        if (!Bonds.holds(p, NamedProxy.ANN) || !Bonds.cares(p, NamedProxy.ANN)) return "she cares";
        Bonds.together(p, NamedProxy.TOBY);
        if (Bonds.of(p, NamedProxy.TOBY).love) return "toby's a friend and nothing else";
        Bonds.together(p, NamedProxy.ANN);
        Bonds.set(p, NamedProxy.SWAIN, 90);
        Bonds.together(p, NamedProxy.SWAIN);
        if (!Bonds.of(p, NamedProxy.SWAIN).love || !Bonds.of(p, NamedProxy.ANN).jealous) return "two at once: the first one minds";
        if (!Bonds.survivesSaving(p, NamedProxy.SWAIN)) return "it's kept with the world";
        Bonds.wrong(p, null, NamedProxy.ANN);
        if (Bonds.holds(p, NamedProxy.ANN) || Bonds.of(p, NamedProxy.ANN).love) return "she's done with them";

        // he makes them choose
        Bonds.ultimatum(p, NamedProxy.SWAIN);
        if (Bonds.of(p, NamedProxy.SWAIN).warned != 3) return "he makes them choose: " + Bonds.of(p, NamedProxy.SWAIN).warned;
        if (Bonds.choose(p, "what's your favourite tree") != null) return "that's not an answer";
        if (Bonds.choose(p, "i won't give them back") == null || !Bonds.defying(p)) return "they keep them";
        if (Bonds.choose(p, "fine. take him back") == null || Bonds.defying(p) || Bonds.of(p, NamedProxy.SWAIN).love) return "they give them up after all";

        // him
        d.beloved = false;
        for (int i = 0; i < 20; i++) HisHeart.said(p, "i mean it, thank you for listening " + i, 5);
        if (d.heart < 1 || d.heart > 10) return "he comes round slowly too: " + d.heart;
        d.heart = 90;
        d.heartAsked = true;
        HisHeart.said(p, "i do. i feel the same", 5);
        if (!d.heartLove || !HisHeart.spares(d)) return "he's told them, and they've said yes";
        if (HisHeart.brief(p).isEmpty()) return "and he knows it";

        // and talked out of a killing: he hears them first, and only what's meant gets through
        d.heart = 0;
        d.heartLove = false;
        long now = p.getServer().overworld().getGameTime();
        boolean heard = false;
        for (int i = 0; i < 40 && !heard; i++) heard = HisHeart.hearsFirst(p, d, now);
        if (!heard || d.hearing <= now || !HisHeart.brief(p).startsWith("Right now")) return "he lets them say something first";
        HisHeart.said(p, "let me go or else", 0);
        if (d.hearing <= now) return "that won't do it";
        HisHeart.said(p, "i'm sorry i ran. what do you want?", 3);
        HisHeart.said(p, "i mean it", 3);
        if (d.hearing != 0 || d.nextTear <= now || d.heart < 1) return "but that did: " + d.heart;
        d.hearing = now - 1;
        if (HisHeart.hearsFirst(p, d, now)) return "one chance, and it's over";

        // a child: none of that, from anyone
        Bonds.set(p, NamedProxy.MASKY, 90);
        Bonds.together(p, NamedProxy.MASKY);
        Bonds.age(p, "i'm 13 btw");
        if (!d.young || d.heartLove || Bonds.of(p, NamedProxy.MASKY).love || Bonds.romance(p, NamedProxy.MASKY)) return "no romance with a child";
        Bonds.together(p, NamedProxy.MASKY);
        if (Bonds.of(p, NamedProxy.MASKY).love || !Bonds.cares(p, NamedProxy.MASKY)) return "a friend, though";
        d.young = false;
        d.nextTear = 0;
        d.heart = 0;
        d.heartRefused = d.heartAsked = false;
        return null;
    }
}
