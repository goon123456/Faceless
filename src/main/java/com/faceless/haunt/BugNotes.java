package com.faceless.haunt;

import com.faceless.config.FacelessConfig;
import com.faceless.registry.ModAttachments;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.minecraft.server.level.ServerPlayer;

/**
 * For playtesting: /faceless bug <what you saw>. Writes it down in faceless_bugs.txt (in the game's own folder on a
 * single-player game, the server's folder on a server), with everything about that moment that would help find it:
 * where you were, the time and weather, how far along the haunting is, what he thinks of you, any job you have for
 * him, his obsession, and the settings. Send the file over and it can be looked into.
 */
public final class BugNotes {
    private BugNotes() {}

    public static final Path FILE = Path.of("faceless_bugs.txt");

    /** Writes the note. Returns where it went (or why it couldn't be). */
    public static String write(ServerPlayer p, String what) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        var level = p.serverLevel();
        long now = p.getServer().overworld().getGameTime();
        StringBuilder s = new StringBuilder();
        s.append("==== ").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append("  ")
                .append(p.getGameProfile().getName()).append('\n');
        s.append("What they saw: ").append(what).append('\n');
        s.append(String.format("Where: %s  %.1f %.1f %.1f  facing %.0f/%.0f%n", level.dimension().location(), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot()));
        s.append("Biome: ").append(level.getBiome(p.blockPosition()).unwrapKey().map(k -> k.location().toString()).orElse("?"))
                .append("  light ").append(level.getMaxLocalRawBrightness(p.blockPosition())).append('\n');
        s.append("Time: day ").append(level.getDayTime() / 24000).append(", ").append(level.getDayTime() % 24000).append(" ticks in")
                .append(level.isRaining() ? (level.isThundering() ? ", thunderstorm" : ", raining") : ", clear")
                .append(", ground wetness ").append(String.format("%.2f", com.faceless.world.Puddles.wetness(p.getServer().overworld()))).append('\n');
        s.append("Haunting: stage ").append(d.stage(now)).append(", story days ").append(String.format("%.1f", d.storyDays(now)))
                .append(", pages ").append(d.pagesCollected).append(", escapes ").append(d.escapes).append(", fought him ").append(d.foughtHim)
                .append(", in his woods ").append(d.forest.active).append(", ending ").append(d.ending).append('\n');
        s.append("He thinks of them: ").append(d.affection).append(" (").append(Him.standing(d)).append(")\n");
        if (d.proxy) {
            s.append("His proxy: level ").append(Proxy.level(d)).append(", jobs done ").append(d.missionsDone).append(", failures ").append(d.proxyFails)
                    .append(", job ").append(d.missionType.isEmpty() ? "none" : d.missionType + " (" + d.missionTarget + ") " + d.missionProgress + "/" + d.missionGoal).append('\n');
        }
        s.append("Obsession: ").append(Obsession.describe(p.getServer())).append('\n');
        s.append("Settings: rarity ").append(FacelessConfig.rarity()).append(", fast-forward ").append(FacelessConfig.pace() > 1)
                .append(", romance ").append(FacelessConfig.romance()).append(", puddles ").append(FacelessConfig.puddles())
                .append(", rain ").append(FacelessConfig.realRain()).append(", thunder ").append(FacelessConfig.thunder())
                .append(", darkness ").append(FacelessConfig.darkness()).append('\n');
        s.append("Mods: ").append(net.neoforged.fml.ModList.get().size()).append(" loaded\n\n");
        try {
            Files.writeString(FILE, s.toString(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return FILE.toAbsolutePath().normalize().toString();
        } catch (IOException e) {
            return null;
        }
    }
}
