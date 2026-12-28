package com.faceless.client;

import com.faceless.entity.FlareEntity;
import com.faceless.entity.NamedProxy;
import com.faceless.entity.ProxyEntity;
import com.faceless.registry.ModSounds;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Sounds on a loop that go wherever something goes. Clockwork ticks: a clock you hear before you see her. And a flare
 * hisses for as long as it burns.
 */
final class Following extends AbstractTickableSoundInstance {
    /** A flare's own hiss comes in under the end of it being lit (ticks). */
    private static final int LIT = 18, RISE = 12;
    /** The ones that are going now, by whose they are. */
    private static final Map<Integer, Following> GOING = new HashMap<>();
    private final Entity who;
    private final float loud;
    private int up;

    private Following(Entity who, SoundEvent sound, SoundSource source, float loud, boolean rising) {
        super(sound, source, SoundInstance.createUnseededRandom());
        this.who = who;
        this.loud = loud;
        this.up = rising ? 0 : RISE;
        this.looping = true;
        this.delay = 0;
        follow();
    }

    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            GOING.clear();
            return;
        }
        if (mc.isPaused() || mc.level.getGameTime() % 10 != 0) return;
        for (Entity e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(20),
                e -> e.isAlive() && (e instanceof FlareEntity ? e.tickCount >= LIT : e instanceof ProxyEntity p && p.who() == NamedProxy.CLOCKWORK))) {
            Following now = GOING.get(e.getId());
            if (now != null && now.who == e && mc.getSoundManager().isActive(now)) continue;
            now = e instanceof FlareEntity ? new Following(e, ModSounds.FLARE_BURN.get(), SoundSource.BLOCKS, 0.8f, true)
                    : new Following(e, ModSounds.TICKING.get(), SoundSource.HOSTILE, 1f, false);
            GOING.put(e.getId(), now);
            mc.getSoundManager().play(now);
        }
    }

    private void follow() {
        x = who.getX();
        y = who.getEyeY();
        z = who.getZ();
        volume = loud * Math.max(up, 1) / RISE;
    }

    @Override
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!who.isAlive() || who.isRemoved() || mc.player == null || mc.player.distanceToSqr(who) > 26 * 26) {
            GOING.remove(who.getId(), this);
            stop();
            return;
        }
        if (up < RISE) up++;
        follow();
    }
}
