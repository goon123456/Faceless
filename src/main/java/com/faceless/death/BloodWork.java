package com.faceless.death;

import com.faceless.entity.CorpseEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** A body on a meat hook bleeds into a cauldron below it. (Filled in with the hook and the blood cauldron.) */
public final class BloodWork {
    private BloodWork() {}

    public static void drip(CorpseEntity body, ServerLevel level, BlockPos hook) {
    }
}
