package com.faceless.client;

import com.faceless.Faceless;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * The wind, for the dead to sway in. With a weather mod that has wind of its own (Weather, Storms &amp; Tornadoes;
 * ProtoManly's Weather; Immersive Winds), it's that mod's wind; without one, it's the game's own weather: barely a
 * breath on a clear day, a breeze in the rain, a gale in a thunderstorm, blowing from a direction that slowly drifts.
 * None of those mods is needed: each is only looked for, and asked through its own public methods if it's there.
 */
public final class Wind {
    private Wind() {}

    /** Which way it blows (a unit direction across the ground, the way it's blowing toward) and how hard (0 still, 1 a gale). */
    public record Now(double x, double z, double strength) {}

    private static final Now STILL = new Now(1, 0, 0);
    private static Now cached = STILL;
    private static long cachedAt = Long.MIN_VALUE;
    @Nullable private static Level cachedLevel;

    private static boolean looked;
    @Nullable private static MethodHandle weather2Angle, weather2Speed, pmWind, immersiveDirection, immersiveStrength;

    /** The wind right now (worked out once a tick), where you are. */
    public static Now now(Level level) {
        long t = level.getGameTime();
        if (t == cachedAt && level == cachedLevel) return cached;
        cachedAt = t;
        cachedLevel = level;
        Now n = null;
        try {
            n = fromMods(level);
        } catch (Throwable e) {
            // a weather mod changed under us: the game's own weather, from now on
            weather2Angle = weather2Speed = pmWind = immersiveDirection = immersiveStrength = null;
            Faceless.LOGGER.debug("Couldn't read the wind from a weather mod", e);
        }
        cached = n != null ? n : vanilla(level, t);
        return cached;
    }

    /** How hard it blows at {@code pos}: nothing indoors (or anywhere the sky can't be seen). */
    public static double strengthAt(Level level, Now wind, Vec3 pos) {
        return level.canSeeSky(BlockPos.containing(pos.x, pos.y + 0.5, pos.z)) ? wind.strength() : 0;
    }

    @Nullable
    private static Now fromMods(Level level) throws Throwable {
        if (!looked) find();
        if (weather2Speed != null) {
            float speed = (float) weather2Speed.invoke(level);
            float angle = (float) weather2Angle.invoke(level, (Vec3) null);
            double a = Math.toRadians(angle);
            return new Now(-Math.sin(a), Math.cos(a), Mth.clamp(speed / 1.1, 0, 1.6));
        }
        if (pmWind != null) {
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Vec3 v = (Vec3) pmWind.invoke(camera, level);
            double h = Math.sqrt(v.x * v.x + v.z * v.z);
            if (h < 1e-6) return new Now(1, 0, 0);
            return new Now(v.x / h, v.z / h, Mth.clamp(h / 45.0, 0, 1.6));
        }
        if (immersiveStrength != null) {
            int dir = (int) immersiveDirection.invoke(), strength = (int) immersiveStrength.invoke();
            double a = Math.toRadians(dir);
            return new Now(Math.cos(a), Math.sin(a), Mth.clamp(strength / 30.0, 0, 1.3));
        }
        return null;
    }

    /** Looks once for the weather mods we know how to ask. */
    private static void find() {
        looked = true;
        var lookup = MethodHandles.publicLookup();
        ModList mods = ModList.get();
        try {
            if (mods.isLoaded("weather2")) {
                Class<?> reader = Class.forName("weather2.util.WindReader");
                weather2Speed = lookup.findStatic(reader, "getWindSpeed", MethodType.methodType(float.class, Level.class));
                weather2Angle = lookup.findStatic(reader, "getWindAngle", MethodType.methodType(float.class, Level.class, Vec3.class));
                Faceless.LOGGER.info("Bodies sway in Weather2's wind");
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            weather2Speed = weather2Angle = null;
        }
        try {
            if (mods.isLoaded("pmweather")) {
                Class<?> engine = Class.forName("dev.protomanly.pmweather.weather.WindEngine");
                pmWind = lookup.findStatic(engine, "getWind", MethodType.methodType(Vec3.class, Vec3.class, Level.class));
                Faceless.LOGGER.info("Bodies sway in ProtoManly's Weather's wind");
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            pmWind = null;
        }
        try {
            if (mods.isLoaded("immersivewind")) {
                Class<?> manager = Class.forName("net.vibzz.immersivewind.wind.WindManager");
                immersiveDirection = lookup.findStatic(manager, "getWindDirection", MethodType.methodType(int.class));
                immersiveStrength = lookup.findStatic(manager, "getWindStrength", MethodType.methodType(int.class));
                Faceless.LOGGER.info("Bodies sway in Immersive Winds' wind");
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            immersiveDirection = immersiveStrength = null;
        }
    }

    /** The game's own weather: a breath on a clear day, a breeze in the rain, a gale in a thunderstorm. */
    private static Now vanilla(Level level, long t) {
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        double strength = 0.06 + 0.38 * level.getRainLevel(partial) + 0.62 * level.getThunderLevel(partial);
        // from a direction that drifts slowly round over the days
        double a = t / 36000.0 + 0.9 * Math.sin(t / 9100.0) + 0.3 * Math.sin(t / 2300.0);
        return new Now(-Math.sin(a), Math.cos(a), strength);
    }
}
