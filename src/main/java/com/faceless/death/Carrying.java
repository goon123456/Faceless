package com.faceless.death;

import com.faceless.entity.CorpseEntity;
import net.minecraft.server.level.ServerPlayer;

/** His proxies carry bodies. (Filled in with the proxy body work.) */
public final class Carrying {
    private Carrying() {}

    public static boolean tryPickUp(ServerPlayer player, CorpseEntity body) {
        return false;
    }
}
