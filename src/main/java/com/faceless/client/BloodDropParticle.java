package com.faceless.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** A drop of blood: flung (or let go), it falls, and is gone the moment it lands (the stains show where enough did). */
public class BloodDropParticle extends TextureSheetParticle {
    protected BloodDropParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
        super(level, x, y, z);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.gravity = 0.8f;
        this.friction = 0.985f;
        this.lifetime = 50 + random.nextInt(40);
        this.quadSize = 0.028f + random.nextFloat() * 0.032f;
        setSize(0.02f, 0.02f);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }

    @Override
    public void tick() {
        super.tick();
        if (onGround) remove();
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            BloodDropParticle drop = new BloodDropParticle(level, x, y, z, vx, vy, vz);
            drop.pickSprite(sprites);
            return drop;
        }
    }
}
