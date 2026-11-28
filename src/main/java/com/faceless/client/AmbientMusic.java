package com.faceless.client;

import com.faceless.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.Music;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.SelectMusicEvent;

/**
 * Odd ambient music: at night in the overworld, and in any forest, the game's own music is swapped
 * for slow, wrong-sounding tracks (drones, a warped piano, sunken bells and dark pads). Played on the Music volume.
 */
public final class AmbientMusic {
    private AmbientMusic() {}

    /** Long gaps between tracks (3-10 minutes): the silence is part of it. */
    private static Music music;

    public static void onSelectMusic(SelectMusicEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !mc.level.dimension().equals(Level.OVERWORLD)) return;
        boolean night = mc.level.getDayTime() % 24000 > 13000 && mc.level.getDayTime() % 24000 < 23000;
        boolean woods = mc.level.getBiome(player.blockPosition()).is(BiomeTags.IS_FOREST)
                || mc.level.getBiome(player.blockPosition()).is(BiomeTags.IS_TAIGA);
        if (!night && !woods) return;
        if (music == null) music = new Music(ModSounds.AMBIENT_MUSIC, 3600, 12000, false);
        event.setMusic(music);
    }
}
