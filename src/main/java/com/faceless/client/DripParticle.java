package com.faceless.client;

import com.faceless.block.PuddleBlock;
import com.faceless.registry.ModParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.tags.FluidTags;

/**
 * A drop of rain water coming off a leaf or the edge of a roof: it gathers and hangs a second or two, lets go, falls,
 * and splashes where it lands (with a ring, if that's in water). Pale, like the rain (the game's own drip is bright blue).
 */
public class DripParticle extends TextureSheetParticle {
    private int hangs;

    protected DripParticle(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
        setSize(0.01f, 0.01f);
        this.hangs = 16 + random.nextInt(34);
        this.lifetime = hangs + 80;
        this.gravity = 0f;
        this.quadSize = 0.035f + random.nextFloat() * 0.02f;
        setColor(0.80f, 0.86f, 0.92f);
        this.alpha = 0.75f;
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
        if (age++ >= lifetime) {
            remove();
            return;
        }
        if (hangs > 0) {
            // gathering: it swells a little, and sags just before it lets go
            hangs--;
            quadSize += 0.0004f;
            if (hangs < 5) y -= 0.004;
            return;
        }
        yd -= 0.045;
        move(0, yd, 0);
        yd *= 0.98;
        BlockPos at = BlockPos.containing(x, y, z);
        boolean inWater = level.getFluidState(at).is(FluidTags.WATER);
        if (!onGround && !inWater) return;
        remove();
        level.addParticle(ParticleTypes.SPLASH, x, y + 0.05, z, 0, 0, 0);
        if (inWater || level.getBlockState(at).getBlock() instanceof PuddleBlock) {
            level.addParticle(ModParticles.RIPPLE.get(), x, (inWater ? at.getY() + level.getFluidState(at).getHeight(level, at) : at.getY()) + 0.014, z, 1.5, 0, 0);
        }
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            DripParticle drip = new DripParticle(level, x, y, z);
            drip.pickSprite(sprites);
            return drip;
        }
    }
}
