package com.faceless.death;

import com.faceless.entity.CorpseEntity;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

/** Small things around bodies, on the client: flies over the rotting ones, drips under fresh hanging ones. */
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
        boolean hanging = body.lie() == CorpseEntity.Lie.HOOKED || body.lie() == CorpseEntity.Lie.HANGING || body.lie() == CorpseEntity.Lie.IMPALED;
        if (hanging && !body.drained() && body.stage() == CorpseEntity.FRESH && r.nextInt(body.lie() == CorpseEntity.Lie.HOOKED ? 6 : 14) == 0) {
            level.addParticle(com.faceless.registry.ModParticles.BLOOD_DROP.get(),
                    body.getX() + (r.nextDouble() - 0.5) * 0.3, body.getY() + (body.lie() == CorpseEntity.Lie.IMPALED ? 0.2 : 0.1),
                    body.getZ() + (r.nextDouble() - 0.5) * 0.3, 0, -0.02, 0);
        }
    }
}
