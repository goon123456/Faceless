package com.faceless.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * A leaf come loose (see client/Drift), or a mote of dust in the light. A leaf: the colour of the tree it came from
 * ({@code vx,vy,vz} carry it), turning as it falls, carried by the wind, lying a moment where it lands. Dust: hardly
 * moving, drifting up and down in the warm air by a lamp, there and gone.
 */
public class LeafParticle extends TextureSheetParticle {
    private final boolean dust, breath;
    private final float spin, swayAt;
    private float windX, windZ;

    protected LeafParticle(ClientLevel level, double x, double y, double z, double r, double g, double b, boolean dust) {
        this(level, x, y, z, r, g, b, dust, false);
    }

    /** {@code breath}: a little cloud of breath in the cold ({@code r,g,b} is the way it's breathed out). */
    protected LeafParticle(ClientLevel level, double x, double y, double z, double r, double g, double b, boolean dust, boolean breath) {
        super(level, x, y, z);
        this.dust = dust || breath;
        this.breath = breath;
        this.hasPhysics = !dust;
        this.friction = 1f;
        this.gravity = 0f;
        this.spin = (random.nextFloat() - 0.5f) * 0.25f;
        this.swayAt = random.nextFloat() * 6.28f;
        if (breath) {
            this.lifetime = 18 + random.nextInt(10);
            this.quadSize = 0.07f + random.nextFloat() * 0.05f;
            setColor(0.92f, 0.94f, 0.97f);
            this.alpha = 0f;
            this.xd = r;
            this.yd = g;
            this.zd = b;
        } else if (dust) {
            this.lifetime = 60 + random.nextInt(80);
            this.quadSize = 0.012f + random.nextFloat() * 0.012f;
            this.alpha = 0f;
            setColor(1f, 0.95f, 0.85f);
            this.xd = (random.nextDouble() - 0.5) * 0.003;
            this.yd = (random.nextDouble() - 0.5) * 0.002;
            this.zd = (random.nextDouble() - 0.5) * 0.003;
        } else {
            this.lifetime = 200 + random.nextInt(120);
            this.quadSize = 0.07f + random.nextFloat() * 0.04f;
            setColor((float) r, (float) g, (float) b);
            var wind = Wind.now(level);
            this.windX = (float) (wind.x() * (0.01 + 0.05 * wind.strength()));
            this.windZ = (float) (wind.z() * (0.01 + 0.05 * wind.strength()));
            this.roll = this.oRoll = random.nextFloat() * 6.28f;
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        float t = age / (float) lifetime;
        if (breath) {
            // out, spreading, and gone
            alpha = 0.6f * (t < 0.15f ? t / 0.15f : 1f - (t - 0.15f) / 0.85f);
            quadSize *= 1.045f;
            xd *= 0.9;
            yd = yd * 0.9 + 0.0015;
            zd *= 0.9;
            move(xd, yd, zd);
            return;
        }
        if (dust) {
            alpha = 0.55f * Mth.sin(t * Mth.PI);
            xd += (random.nextDouble() - 0.5) * 0.0006;
            yd += (random.nextDouble() - 0.5) * 0.0005;
            zd += (random.nextDouble() - 0.5) * 0.0006;
            move(xd, yd, zd);
            return;
        }
        if (onGround) {
            // lying where it fell: still, and fading
            alpha = Mth.clamp((lifetime - age) / 40f, 0f, 1f);
            if (age < lifetime - 40) age = lifetime - 40;
            return;
        }
        float sway = Mth.sin(age * 0.11f + swayAt);
        xd = windX + sway * 0.018;
        zd = windZ + Mth.cos(age * 0.09f + swayAt) * 0.012;
        yd = -0.028 - 0.012 * Math.abs(sway);
        roll += spin;
        move(xd, yd, zd);
    }

    public record LeafProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double r, double g, double b) {
            LeafParticle p = new LeafParticle(level, x, y, z, r, g, b, false);
            p.pickSprite(sprites);
            return p;
        }
    }

    public record BreathProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            LeafParticle p = new LeafParticle(level, x, y, z, vx, vy, vz, false, true);
            p.pickSprite(sprites);
            return p;
        }
    }

    public record DustProvider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double r, double g, double b) {
            LeafParticle p = new LeafParticle(level, x, y, z, 1, 1, 1, true);
            p.pickSprite(sprites);
            return p;
        }
    }
}
