package com.faceless.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Fireflies over the grass on warm, dry nights: little yellow-green lights drifting a block or two up, glowing and
 * fading in their own slow time. When he's near they go out, all of them, and none come while he's there.
 */
public class FireflyParticle extends TextureSheetParticle {
    private static final RandomSource RAND = RandomSource.create();
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos();
    private static int alive;
    private final SpriteSet sprites;
    private final float phase, rate;
    private boolean dying;

    protected FireflyParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.lifetime = 200 + random.nextInt(300);
        this.quadSize = 0.09f + random.nextFloat() * 0.04f;
        this.hasPhysics = false;
        this.gravity = 0f;
        this.friction = 0.96f;
        this.phase = random.nextFloat() * 6.28f;
        this.rate = 0.05f + random.nextFloat() * 0.06f;
        this.alpha = 0f;
        setSprite(sprites.get(0, 2));
        alive++;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partial) {
        return 0xF000F0;
    }

    @Override
    public void remove() {
        if (!removed) alive--;
        super.remove();
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) dying = true;
        if (!dying && (NightCalls.hushed() || MothParticle.him != null && MothParticle.him.distanceToSqr(x, y, z) < 40 * 40)) dying = true; // (he's near: out)
        // glowing and fading in its own slow time: a pulse, sometimes dark a while
        float pulse = Mth.sin(age * rate + phase);
        float glow = pulse > 0 ? pulse : 0f;
        float target = dying ? 0f : glow * Mth.clamp(age / 20f, 0f, 1f);
        alpha += (target - alpha) * 0.3f;
        setSprite(sprites.get(glow > 0.6f ? 0 : glow > 0.25f ? 1 : 2, 2));
        if (dying && alpha < 0.02f) {
            remove();
            return;
        }
        xd += (random.nextDouble() - 0.5) * 0.004;
        yd += (random.nextDouble() - 0.5) * 0.003;
        zd += (random.nextDouble() - 0.5) * 0.004;
        move(xd, yd, zd);
        xd *= friction;
        yd *= friction;
        zd *= friction;
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new FireflyParticle(level, x, y, z, sprites);
        }
    }

    /** Called from client/Drift each tick: on a warm dry night, now and then a firefly over the grass near you. */
    static void tick(ClientLevel level, LocalPlayer p) {
        if (alive < 0) alive = 0;
        if (MothParticle.him != null || NightCalls.hushed() || alive >= 40 || RAND.nextInt(3) != 0) return;
        long time = level.getDayTime() % 24000L;
        if (time < 13000L || time > 23000L || level.isRaining()) return;
        AT.set(p.getBlockX() + RAND.nextInt(33) - 16, 0, p.getBlockZ() + RAND.nextInt(33) - 16);
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, AT.getX(), AT.getZ()); // (your side only keeps this one)
        if (Math.abs(top - p.getBlockY()) > 12) return;
        AT.setY(top - 1);
        BlockState ground = level.getBlockState(AT);
        BlockState over = level.getBlockState(AT.above());
        if (!ground.is(Blocks.GRASS_BLOCK) && !over.is(BlockTags.REPLACEABLE)) return;
        // warm places only (not where it snows), and outdoors
        if (level.getBiome(AT).value().coldEnoughToSnow(AT) || !level.canSeeSky(AT.above())) return;
        Minecraft.getInstance().particleEngine.createParticle(com.faceless.registry.ModParticles.FIREFLY.get(),
                AT.getX() + RAND.nextDouble(), top + 0.4 + RAND.nextDouble() * 1.6, AT.getZ() + RAND.nextDouble(), 0, 0, 0);
    }
}
