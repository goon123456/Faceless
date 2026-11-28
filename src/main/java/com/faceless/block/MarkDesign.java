package com.faceless.block;

import java.util.Locale;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;

/** The marks a proxy can draw with charcoal (and that he sometimes leaves himself). */
public enum MarkDesign implements StringRepresentable {
    CIRCLE, TALLY, FIGURE, NO_EYES, HE_SEES, DONT_LOOK, FOLLOWS, LEAVE, EYE, SPIRAL, SCRAWL;

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Translation key for the design's name (shown when you switch to it). */
    public String translationKey() {
        return "mark.faceless." + getSerializedName();
    }

    public MarkDesign next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static MarkDesign byIndex(int i) {
        MarkDesign[] all = values();
        return all[Math.floorMod(i, all.length)];
    }

    public static MarkDesign random(RandomSource r) {
        return byIndex(r.nextInt(values().length));
    }
}
