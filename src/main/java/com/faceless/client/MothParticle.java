package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * A moth at a light, at night. It goes round and round the lamp in loops that never quite repeat, bumping close and
 * veering off, its wings a blur. When he comes near, every moth round every light goes at once, out into the dark, and
 * none come back while he's there. If the light goes out, they drift off.
 *
 * <p>Moths come to the lights near you (see {@link #onClientTick}); the one at a light is told where the light is
 * ({@code vx,vy,vz}).
 */
public class MothParticle extends TextureSheetParticle {
    private static final RandomSource RAND = RandomSource.create();
    /** How many moths each light has now (by its block position). */
    private static final Map<Long, Integer> AT_LIGHT = new HashMap<>();
    private static int alive;
    /** Where he is, if he's near you (else null): the moths go. */
    static Vec3 him;
    private static final int MAX_PER_LIGHT = 5, MAX = 40;

    private final SpriteSet sprites;
    private final double cx, cy, cz;
    private final long light;
    private final float seed, radius, tilt;
    private boolean fleeing;

    protected MothParticle(ClientLevel level, double x, double y, double z, double cx, double cy, double cz, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        this.light = BlockPos.containing(cx, cy, cz).asLong();
        AT_LIGHT.merge(light, 1, Integer::sum);
        alive++;
        this.seed = random.nextFloat() * 100f;
        this.radius = 0.35f + random.nextFloat() * 0.45f;
        this.tilt = (random.nextFloat() - 0.5f) * 1.2f;
        this.lifetime = 400 + random.nextInt(800);
        this.quadSize = 0.045f + random.nextFloat() * 0.02f;
        this.hasPhysics = false;
        this.gravity = 0f;
        this.friction = 1f;
        this.alpha = 0f;
        setColor(0.95f, 0.92f, 0.86f);
        setSprite(sprites.get(0, 2));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void remove() {
        if (!removed) {
            AT_LIGHT.computeIfPresent(light, (k, n) -> n <= 1 ? null : n - 1);
            alive--;
        }
        super.remove();
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) fleeing = true;
        // the wings: a blur of three frames
        setSprite(sprites.get((age + (int) seed) % 3, 2));
        if (!fleeing) {
            if (him != null && him.distanceToSqr(x, y, z) < 26 * 26) {
                fleeing = true;
                // straight away from him, fast
                Vec3 away = new Vec3(x - him.x, 0.3, z - him.z).normalize().scale(0.22 + random.nextDouble() * 0.1);
                xd = away.x;
                yd = away.y + 0.05;
                zd = away.z;
                age = Math.max(age, lifetime - 40);
            } else if (level.getBlockState(BlockPos.of(light)).getLightEmission() < 9) {
                fleeing = true; // (the light's gone out)
                xd = (random.nextDouble() - 0.5) * 0.08;
                yd = 0.03;
                zd = (random.nextDouble() - 0.5) * 0.08;
            }
        }
        if (fleeing) {
            alpha = Math.max(0f, alpha - 0.025f);
            if (alpha <= 0f) {
                remove();
                return;
            }
            xd += (random.nextDouble() - 0.5) * 0.03;
            yd += (random.nextDouble() - 0.5) * 0.02;
            zd += (random.nextDouble() - 0.5) * 0.03;
            move(xd, yd, zd);
            return;
        }
        alpha = Math.min(0.95f, alpha + 0.05f);
        // round the light: a loop that wanders (radius breathing, tipped this way and that), with a jitter on top
        float t = age * 0.13f + seed;
        float r = radius * (0.75f + 0.35f * Mth.sin(t * 0.37f + seed)) + (Mth.sin(t * 2.3f) > 0.93f ? -0.25f : 0f); // (a bump)
        double tx = cx + Mth.cos(t) * r, tz = cz + Mth.sin(t) * r;
        double ty = cy + 0.15 + Mth.sin(t * 0.7f + seed) * 0.25 + Mth.cos(t) * tilt * r * 0.5;
        xd = xd * 0.6 + (tx - x) * 0.25 + (random.nextDouble() - 0.5) * 0.04;
        yd = yd * 0.6 + (ty - y) * 0.25 + (random.nextDouble() - 0.5) * 0.04;
        zd = zd * 0.6 + (tz - z) * 0.25 + (random.nextDouble() - 0.5) * 0.04;
        move(xd, yd, zd);
    }

    @Override
    protected int getLightColor(float partial) {
        return 0xF000F0; // (lit by the lamp it's at)
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double cx, double cy, double cz) {
            return new MothParticle(level, x, y, z, cx, cy, cz, sprites);
        }
    }

    // ---------------------------------------------------------------- bringing them to the lights

    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();

    /** Called from client/Drift each tick: notes where he is, and now and then brings a moth to a light near you. */
    static void tick(ClientLevel level, net.minecraft.client.player.LocalPlayer p) {
        him = null;
        for (FacelessEntity f : level.getEntitiesOfClass(FacelessEntity.class, new AABB(p.blockPosition()).inflate(48))) {
            if (!f.isInvisible() && f.scare == null) {
                him = f.position();
                break;
            }
        }
        if (alive < 0) alive = 0;
        // look over the lights round you a slice at a time (the whole 25 x 11 x 25 every two seconds)
        sweep(level, p);
        if (him != null || alive >= MAX || LIGHTS.isEmpty() || RAND.nextInt(8) != 0) return;
        long time = level.getDayTime() % 24000L;
        if (time < 13000L || time > 23000L || level.isRaining()) return; // (night, and dry)
        long light = LIGHTS.get(RAND.nextInt(LIGHTS.size()));
        AT.set(BlockPos.getX(light), BlockPos.getY(light), BlockPos.getZ(light));
        if (level.getBlockState(AT).getLightEmission() < 12) return;
        int n = AT_LIGHT.getOrDefault(light, 0);
        if (n >= MAX_PER_LIGHT || RAND.nextInt(n + 1) != 0) return;
        double cx = AT.getX() + 0.5, cy = AT.getY() + 0.5, cz = AT.getZ() + 0.5;
        // in from the dark, a few blocks off
        double a = RAND.nextDouble() * Math.PI * 2;
        Minecraft.getInstance().particleEngine.createParticle(com.faceless.registry.ModParticles.MOTH.get(),
                cx + Math.cos(a) * 4, cy + 1 + RAND.nextDouble(), cz + Math.sin(a) * 4, cx, cy, cz);
    }

    /** Outdoor lights near you (bright ones: torches, lanterns, lamps, fires), found by {@link #sweep}. */
    private static final java.util.List<Long> LIGHTS = new java.util.ArrayList<>(), FOUND = new java.util.ArrayList<>();
    private static int sweepAt;
    private static BlockPos sweepFrom = BlockPos.ZERO;
    private static final int R = 12, H = 5, SLICES = 40;

    private static void sweep(ClientLevel level, net.minecraft.client.player.LocalPlayer p) {
        if (sweepAt == 0) sweepFrom = p.blockPosition();
        int size = 2 * R + 1, total = size * size * (2 * H + 1), per = (total + SLICES - 1) / SLICES;
        for (int i = sweepAt * per; i < Math.min(total, (sweepAt + 1) * per); i++) {
            int x = i % size - R, z = (i / size) % size - R, y = i / (size * size) - H;
            AT.set(sweepFrom.getX() + x, sweepFrom.getY() + y, sweepFrom.getZ() + z);
            if (level.getBlockState(AT).getLightEmission() >= 12 && (level.canSeeSky(AT.above()) || level.canSeeSky(AT))) FOUND.add(AT.asLong());
        }
        if (++sweepAt >= SLICES) {
            sweepAt = 0;
            LIGHTS.clear();
            LIGHTS.addAll(FOUND);
            FOUND.clear();
        }
    }
}
