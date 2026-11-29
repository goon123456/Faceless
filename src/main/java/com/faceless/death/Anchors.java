package com.faceless.death;

import com.faceless.entity.CorpseEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;

/** What holds a body up: the hook it hangs on, the branch it's on, the tree it hangs from. */
public final class Anchors {
    private Anchors() {}

    public static boolean holds(ServerLevel level, BlockPos anchor, CorpseEntity.Lie lie) {
        if (!level.isLoaded(anchor)) return true; // can't tell: leave it be
        var state = level.getBlockState(anchor);
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return switch (lie) {
            case HOOKED -> id.equals("meat_hook");
            case IMPALED -> id.equals("spindly_branch") || id.equals("spindly_trunk");
            case HANGING -> state.is(BlockTags.LOGS) || id.equals("spindly_trunk") || id.equals("spindly_branch");
            default -> true;
        };
    }
}
