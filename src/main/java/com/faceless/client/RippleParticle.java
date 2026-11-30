package com.faceless.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A raindrop's ring on standing water: lies flat, spreads, and is gone in under a second. */
public class RippleParticle extends TextureSheetParticle {
    private final float reach;

    /** {@code size}: how far it spreads, against a ring on a puddle (0: the same). */
    protected RippleParticle(ClientLevel level, double x, double y, double z, double size) {
        super(level, x, y, z);
        this.gravity = 0f;
        this.hasPhysics = false;
        this.lifetime = 11 + random.nextInt(8);
        this.reach = (0.16f + random.nextFloat() * 0.16f) * (size > 0 ? (float) size : 1f);
        if (size > 1) this.lifetime = Math.round(this.lifetime * 1.5f);
        setColor(0.82f, 0.87f, 0.93f);
        this.alpha = 0.5f;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void tick() {
        if (age++ >= lifetime) remove();
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        float t = Mth.clamp((age + partialTicks) / lifetime, 0f, 1f);
        float size = reach * (0.2f + 0.8f * t);
        float a = 0.5f * (1f - t) * (1f - t);
        Vec3 cam = camera.getPosition();
        float cx = (float) (x - cam.x), cy = (float) (y - cam.y), cz = (float) (z - cam.z);
        int light = getLightColor(partialTicks);
        float u0 = getU0(), u1 = getU1(), v0 = getV0(), v1 = getV1();
        buffer.addVertex(cx - size, cy, cz - size).setUv(u0, v0).setColor(rCol, gCol, bCol, a).setLight(light);
        buffer.addVertex(cx - size, cy, cz + size).setUv(u0, v1).setColor(rCol, gCol, bCol, a).setLight(light);
        buffer.addVertex(cx + size, cy, cz + size).setUv(u1, v1).setColor(rCol, gCol, bCol, a).setLight(light);
        buffer.addVertex(cx + size, cy, cz - size).setUv(u1, v0).setColor(rCol, gCol, bCol, a).setLight(light);
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            RippleParticle ripple = new RippleParticle(level, x, y, z, vx);
            ripple.pickSprite(sprites);
            return ripple;
        }
    }
}
