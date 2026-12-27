package com.faceless.client;

import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModSounds;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Clockwork ticks: a clock, going wherever she goes, that you hear before you see her. */
final class Ticking extends AbstractTickableSoundInstance {
    /** The ones that are ticking now. */
    private static final Map<Integer, Ticking> GOING = new HashMap<>();
    private final ProxyEntity who;

    private Ticking(ProxyEntity who) {
        super(ModSounds.TICKING.get(), SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
        this.who = who;
        this.looping = true;
        this.delay = 0;
        this.volume = 1f;
        follow();
    }

    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            GOING.clear();
            return;
        }
        if (mc.isPaused() || mc.level.getGameTime() % 10 != 0) return;
        for (ProxyEntity e : mc.level.getEntitiesOfClass(ProxyEntity.class, mc.player.getBoundingBox().inflate(20))) {
            if (e.who() != NamedProxy.CLOCKWORK || !e.isAlive()) continue;
            Ticking now = GOING.get(e.getId());
            if (now != null && now.who == e && mc.getSoundManager().isActive(now)) continue;
            GOING.put(e.getId(), now = new Ticking(e));
            mc.getSoundManager().play(now);
        }
    }

    private void follow() {
        x = who.getX();
        y = who.getEyeY();
        z = who.getZ();
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!who.isAlive() || who.isRemoved() || mc.player == null || mc.player.distanceToSqr(who) > 26 * 26) {
            GOING.remove(who.getId(), this);
            stop();
            return;
        }
        follow();
    }
}
