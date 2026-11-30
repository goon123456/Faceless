package com.faceless.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/**
 * A wisp of mist lying on the ground: big, soft, barely there, sliding slowly sideways, coming and going over a few
 * seconds. {@code vx, vz}: the way the air's moving; {@code vy}: how bright it is where it lies (0..1).
 */
public class MistParticle extends TextureSheetParticle {
    private final float peak;

    protected MistParticle(ClientLevel level, double x, double y, double z, double vx, double light, double vz) {
        super(level, x, y, z);
        this.xd = vx + (random.nextDouble() - 0.5) * 0.01;
        this.zd = vz + (random.nextDouble() - 0.5) * 0.01;
        this.yd = 0.001 + random.nextDouble() * 0.002;
        this.gravity = 0f;
        this.friction = 1f;
        this.hasPhysics = false;
        this.lifetime = 140 + random.nextInt(120);
        this.quadSize = 2.2f + random.nextFloat() * 2.6f;
        this.roll = this.oRoll = random.nextFloat() * 6.28f;
        this.peak = 0.07f + random.nextFloat() * 0.07f;
        float grey = (float) (0.2 + 0.7 * light);
        setColor(grey * 0.93f, grey * 0.96f, grey);
        this.alpha = 0f;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void tick() {
        super.tick();
        float t = age / (float) lifetime;
        alpha = peak * (t < 0.25f ? t / 0.25f : t > 0.7f ? (1f - t) / 0.3f : 1f);
        oRoll = roll;
        roll += 0.0015f;
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            MistParticle mist = new MistParticle(level, x, y, z, vx, vy, vz);
            mist.pickSprite(sprites);
            return mist;
        }
    }
}
