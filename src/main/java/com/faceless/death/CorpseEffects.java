package com.faceless.death;

import com.faceless.entity.CorpseEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

/** Small things around bodies, on the client: flies over the rotting ones, drips from ones run through or cut open. */
public final class CorpseEffects {
    private CorpseEffects() {}

    private static final DustParticleOptions FLY = new DustParticleOptions(new Vector3f(0.05f, 0.05f, 0.04f), 0.45f);

    public static void clientTick(CorpseEntity body) {
        RandomSource r = body.getRandom();
        var level = body.level();
        if (body.stage() == CorpseEntity.ROTTING && r.nextInt(6) == 0) {
            level.addParticle(FLY, body.getX() + (r.nextDouble() - 0.5) * 1.2, body.getY() + 0.3 + r.nextDouble() * 0.6,
                    body.getZ() + (r.nextDouble() - 0.5) * 1.2, (r.nextDouble() - 0.5) * 0.4, 0.05, (r.nextDouble() - 0.5) * 0.4);
        }
        // run through on a branch: while it's fresh, blood runs off the point
        if (body.lie() == CorpseEntity.Lie.IMPALED && level.getGameTime() - body.died() < 24000 && r.nextInt(5) == 0) {
            var tip = body.spikeTip();
            if (tip != null) {
                level.addParticle(com.faceless.registry.ModParticles.BLOOD_DROP.get(), tip.x + (r.nextDouble() - 0.5) * 0.04, tip.y,
                        tip.z + (r.nextDouble() - 0.5) * 0.04, 0, -0.03, 0);
            }
        }
        // cut open: blood runs from the wrists (or wherever's lowest) and drips
        if (body.cut() && !body.carried() && !body.drained() && body.stage() == CorpseEntity.FRESH
                && r.nextInt(body.lie() == CorpseEntity.Lie.HOOKED ? 3 : 6) == 0) {
            var at = body.bleedPoint();
            level.addParticle(com.faceless.registry.ModParticles.BLOOD_DROP.get(), at.x + (r.nextDouble() - 0.5) * 0.06, at.y,
                    at.z + (r.nextDouble() - 0.5) * 0.06, 0, -0.03, 0);
        }
    }
}
