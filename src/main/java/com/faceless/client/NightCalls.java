package com.faceless.client;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModSounds;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * The night, alive: crickets all night long (a chorus all round you, muffled indoors, thinner in the rain, none where
 * it snows), a cricket close by in the grass now and then, frogs calling from the water, a poorwill in the trees, an
 * owl, and once in a long while wolves (in the cold) or coyotes howling far off.
 *
 * <p>And when he's close (whether you can see him or not) all of it stops. At once: the crickets cut off mid-chirp,
 * nothing calls, and there is only the wind. It doesn't come back while he's there; when he's gone it creeps back,
 * a little at a time, the crickets first.
 */
public final class NightCalls {
    private NightCalls() {}

    private static final RandomSource RAND = RandomSource.create();
    /** How far off he silences the night (blocks). */
    private static final double HUSH = 64;
    private static int nextOwl = 400, nextHowl = 2400, nextCricket = 200, nextFrog = 300, nextBird = 900;
    /** Ticks since he was last near (counts up from 0 when he goes); the night comes back over the first minute or so. */
    private static int sinceHim = Integer.MAX_VALUE / 2;
    private static boolean hushed;
    /** The background: two loops, a little out of tune and out of step with each other, so the repeat never lines up. */
    private static final Chorus[] BED = new Chorus[2];
    private static final float[] BED_LEVEL = {0.32f, 0.24f}, BED_PITCH = {1f, 0.955f};
    /** Patches of crickets in the grass round you, each in its own place (you hear them from that side, louder as you near). */
    private static final Chorus[] PATCH = new Chorus[4];
    private static float chorusWant;
    /** Calls waiting to be heard a moment from now (so they overlap, answer each other): when, and what. */
    private static final java.util.List<Object[]> LATER = new java.util.ArrayList<>();

    /** Is the night holding its breath (he's near)? */
    public static boolean hushed() {
        return hushed;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null) {
            java.util.Arrays.fill(BED, null);
            java.util.Arrays.fill(PATCH, null);
            LATER.clear();
            return;
        }
        if (mc.isPaused()) return;
        hushed = !level.getEntitiesOfClass(FacelessEntity.class, new AABB(p.blockPosition()).inflate(HUSH)).isEmpty();
        if (hushed) sinceHim = 0;
        else if (sinceHim < Integer.MAX_VALUE / 2) sinceHim++;
        if (nextOwl > 0) nextOwl--;
        if (nextHowl > 0) nextHowl--;
        if (nextCricket > 0) nextCricket--;
        if (nextFrog > 0) nextFrog--;
        if (nextBird > 0) nextBird--;

        long time = level.getDayTime() % 24000L;
        // night, eased in at dusk and out at dawn
        float night = time < 12300L || time > 23700L ? 0f : Math.min(Mth.clamp((time - 12300L) / 900f, 0f, 1f), Mth.clamp((23700L - time) / 900f, 0f, 1f));
        BlockPos at = p.blockPosition();
        Biome biome = level.getBiome(at).value();
        boolean warm = !biome.coldEnoughToSnow(at) && level.dimensionType().hasSkyLight();
        // the chorus: night, warm, out under the sky (muffled indoors and underground), thinner in the rain
        float sky = level.getBrightness(LightLayer.SKY, BlockPos.containing(p.getEyePosition())) / 15f;
        float want = warm ? night * (0.15f + 0.85f * sky) * (level.isRaining() ? 0.35f : 1f) * 0.55f : 0f;
        // back after him: nothing for ten seconds, then up over the next forty
        float back = Mth.clamp((sinceHim - 200) / 800f, 0f, 1f);
        chorusWant = hushed ? 0f : want * back;
        for (int i = 0; i < BED.length; i++) {
            if (chorusWant > 0.01f && (BED[i] == null || BED[i].isStopped())) {
                BED[i] = new Chorus(ModSounds.NIGHT_CRICKETS.get(), BED_LEVEL[i], BED_PITCH[i], null);
                mc.getSoundManager().play(BED[i]);
            }
        }
        patches(mc, level, p);
        // the calls already on their way (an answer, the rest of a chorus of frogs)
        for (java.util.Iterator<Object[]> it = LATER.iterator(); it.hasNext();) {
            Object[] c = it.next();
            if (hushed) {
                it.remove();
                continue;
            }
            if ((int) c[0] > 0) {
                c[0] = (int) c[0] - 1;
                continue;
            }
            it.remove();
            BlockPos q = (BlockPos) c[2];
            level.playLocalSound(q.getX() + 0.5, q.getY(), q.getZ() + 0.5, (SoundEvent) c[1], SoundSource.AMBIENT, (float) c[3], (float) c[4], false);
        }
        if (night < 0.5f || hushed || back < 1f || !level.dimensionType().hasSkyLight()) return;

        boolean wooded = level.getBiome(at).is(BiomeTags.IS_FOREST) || level.getBiome(at).is(BiomeTags.IS_TAIGA) || ForestClient.inForest()
                || level.getBiome(at).is(com.faceless.world.Woods.BIOME) || level.getBiome(at).is(com.faceless.world.Woods.FROZEN);
        boolean raining = level.isRaining();
        if (nextOwl == 0) {
            nextOwl = 20 * (25 + RAND.nextInt(70));
            if (wooded && !raining) {
                inTrees(level, p, ModSounds.OWL.get(), 1.6f, 0);
                // and sometimes another answers it, from somewhere else
                if (RAND.nextInt(3) != 0) inTrees(level, p, ModSounds.OWL.get(), 1.3f, 40 + RAND.nextInt(80));
            }
        }
        if (nextBird == 0) {
            nextBird = 20 * (60 + RAND.nextInt(120));
            if (warm && !raining) inTrees(level, p, ModSounds.POORWILL.get(), 1.4f, RAND.nextInt(40));
        }
        if (nextCricket == 0) {
            nextCricket = 20 * (15 + RAND.nextInt(40));
            if (warm && !raining) cricketClose(level, p);
        }
        if (nextFrog == 0) {
            nextFrog = 20 * (12 + RAND.nextInt(30));
            if (warm) frogs(level, p);
        }
        if (nextHowl == 0) {
            nextHowl = 20 * (180 + RAND.nextInt(240));
            boolean cold = biome.coldEnoughToSnow(at);
            SoundEvent howl = cold || RAND.nextBoolean() ? ModSounds.HOWL.get() : ModSounds.COYOTES.get();
            if (wooded || cold || RAND.nextInt(3) == 0) {
                // far off, some way round: from forty-odd blocks out, at the edge of hearing
                double a = RAND.nextDouble() * Math.PI * 2;
                level.playLocalSound(p.getX() + Math.cos(a) * 44, p.getY() + 6, p.getZ() + Math.sin(a) * 44, howl,
                        SoundSource.AMBIENT, 2.2f, 0.92f + RAND.nextFloat() * 0.12f, false);
            }
        }
    }

    /** Up in a tree somewhere near: the crown of one fifteen to thirty-five blocks off, if there is one. */
    private static void inTrees(ClientLevel level, LocalPlayer p, SoundEvent sound, float volume, int delay) {
        for (int i = 0; i < 12; i++) {
            double a = RAND.nextDouble() * Math.PI * 2, far = 15 + RAND.nextInt(20);
            int x = Mth.floor(p.getX() + Math.cos(a) * far), z = Mth.floor(p.getZ() + Math.sin(a) * far);
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
            BlockPos crown = new BlockPos(x, top, z);
            if (!level.getBlockState(crown).is(BlockTags.LEAVES) && !level.getBlockState(crown).is(BlockTags.LOGS)) continue;
            LATER.add(new Object[] {delay, sound, crown, volume, 0.93f + RAND.nextFloat() * 0.14f});
            return;
        }
    }

    /** A cricket in the grass a few steps off. */
    private static void cricketClose(ClientLevel level, LocalPlayer p) {
        for (int i = 0; i < 8; i++) {
            int x = p.getBlockX() + RAND.nextInt(13) - 6, z = p.getBlockZ() + RAND.nextInt(13) - 6;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockPos ground = new BlockPos(x, top - 1, z);
            if (Math.abs(top - p.getBlockY()) > 4 || !(level.getBlockState(ground).is(BlockTags.DIRT) || level.getBlockState(ground.above()).is(BlockTags.REPLACEABLE))) continue;
            LATER.add(new Object[] {0, ModSounds.CRICKET.get(), new BlockPos(x, top, z), 0.6f + RAND.nextFloat() * 0.3f, 0.88f + RAND.nextFloat() * 0.3f});
            if (RAND.nextBoolean()) LATER.add(new Object[] {20 + RAND.nextInt(80), ModSounds.CRICKET.get(), new BlockPos(x + RAND.nextInt(7) - 3, top, z + RAND.nextInt(7) - 3),
                    0.5f + RAND.nextFloat() * 0.3f, 0.88f + RAND.nextFloat() * 0.3f});
            return;
        }
    }

    /** Frogs calling from the edge of water somewhere near (a pond, a river, a swamp), if there is any. */
    private static void frogs(ClientLevel level, LocalPlayer p) {
        for (int i = 0; i < 16; i++) {
            int x = p.getBlockX() + RAND.nextInt(49) - 24, z = p.getBlockZ() + RAND.nextInt(49) - 24;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            BlockPos surface = new BlockPos(x, top - 1, z);
            if (Math.abs(top - p.getBlockY()) > 12 || !level.getFluidState(surface).is(FluidTags.WATER)) continue;
            // a chorus of them along the water: two to five, each its own frog, starting over one another
            int n = 2 + RAND.nextInt(4);
            for (int k = 0; k < n; k++) {
                BlockPos spot = surface.offset(RAND.nextInt(9) - 4, 1, RAND.nextInt(9) - 4);
                LATER.add(new Object[] {k == 0 ? 0 : RAND.nextInt(70), ModSounds.FROG.get(), spot, 0.8f + RAND.nextFloat() * 0.6f, 0.85f + RAND.nextFloat() * 0.3f});
            }
            return;
        }
    }

    /** Keeps a few patches of crickets going in the grass round you, each somewhere of its own; moves one on when you've left it behind. */
    private static void patches(Minecraft mc, ClientLevel level, LocalPlayer p) {
        for (int i = 0; i < PATCH.length; i++) {
            Chorus c = PATCH[i];
            if (c != null && !c.isStopped() && p.distanceToSqr(c.getX(), c.getY(), c.getZ()) > 28 * 28) c.leaving = true;
            if (chorusWant <= 0.01f || (c != null && !c.isStopped())) continue;
            if (RAND.nextInt(40) != 0) continue; // (not all at once: one here, one there)
            for (int t = 0; t < 8; t++) {
                double a = RAND.nextDouble() * Math.PI * 2, far = 5 + RAND.nextDouble() * 15;
                int x = Mth.floor(p.getX() + Math.cos(a) * far), z = Mth.floor(p.getZ() + Math.sin(a) * far);
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                BlockPos ground = new BlockPos(x, top - 1, z);
                if (Math.abs(top - p.getBlockY()) > 8 || !(level.getBlockState(ground).is(BlockTags.DIRT) || level.getBlockState(ground.above()).is(BlockTags.REPLACEABLE))) continue;
                PATCH[i] = new Chorus(ModSounds.CRICKET_PATCH.get(), 0.6f + RAND.nextFloat() * 0.5f, 0.88f + RAND.nextFloat() * 0.26f, new BlockPos(x, top, z));
                mc.getSoundManager().play(PATCH[i]);
                break;
            }
        }
    }

    /**
     * A loop of crickets whose loudness follows the night (and him): all round you (no place), or sat in one patch of
     * grass. Up slowly, down slowly; but when he comes, cut off at once.
     */
    private static final class Chorus extends AbstractTickableSoundInstance {
        private final float level;
        private int silent;
        boolean leaving;

        Chorus(SoundEvent sound, float level, float pitch, @Nullable BlockPos at) {
            super(sound, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            this.level = level;
            this.looping = true;
            this.delay = 0;
            this.volume = 0.001f;
            this.pitch = pitch;
            if (at == null) {
                this.relative = true;
                this.attenuation = SoundInstance.Attenuation.NONE;
            } else {
                this.x = at.getX() + 0.5;
                this.y = at.getY() + 0.2;
                this.z = at.getZ() + 0.5;
                this.attenuation = SoundInstance.Attenuation.LINEAR;
            }
        }

        @Override
        public void tick() {
            float to = leaving ? 0f : chorusWant * level / 0.55f;
            if (hushed) volume = Math.max(0f, volume - 0.3f);
            else volume += Mth.clamp(to - volume, -0.004f, 0.003f + RAND.nextFloat() * 0.002f);
            if (volume <= 0.002f && to <= 0.01f) {
                if (++silent > (hushed ? 0 : 40)) {
                    volume = 0f;
                    stop();
                }
            } else {
                silent = 0;
            }
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
