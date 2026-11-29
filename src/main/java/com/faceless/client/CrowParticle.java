package com.faceless.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** A crow going up out of a tree and away: a black shape, wings beating, climbing and getting smaller in the distance. */
public class CrowParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final int beat;

    protected CrowParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        double way = random.nextDouble() * Math.PI * 2, speed = 0.22 + random.nextDouble() * 0.14;
        this.xd = Math.cos(way) * speed;
        this.zd = Math.sin(way) * speed;
        this.yd = 0.13 + random.nextDouble() * 0.08;
        this.gravity = 0f;
        this.friction = 1f;
        this.hasPhysics = false;
        this.lifetime = 70 + random.nextInt(50);
        this.quadSize = 0.32f + random.nextFloat() * 0.1f;
        this.beat = random.nextInt(6);
        setSprite(sprites.get(0, 1));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void tick() {
        super.tick();
        setSprite(sprites.get(((age + beat) / 3) % 2, 1));
        yd = Math.max(0.03, yd - 0.001); // up out of the tree, then levelling off
        if (age > lifetime - 15) alpha = Math.max(0f, (lifetime - age) / 15f);
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new CrowParticle(level, x, y, z, sprites);
        }
    }
}
