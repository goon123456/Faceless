package com.faceless.death;

import com.faceless.config.FacelessConfig;
import com.faceless.network.DeathSettingsPayload;
import com.faceless.network.FolderSkinPayload;
import com.faceless.network.Net;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Telling each player's game, as they join, whether this world has bodies and blood, and handing
 * it the skins from the server's skins folder (config/ambientwoods/skins/*.png, 64x64), so the
 * bodies (and the child with him) can wear them.
 */
public final class DeathSync {
    private DeathSync() {}

    /** At most this many folder skins (each a few kilobytes). */
    private static final int MAX_SKINS = 48;
    private static List<String> names;

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        tell(p);
        for (Path file : files()) {
            try {
                byte[] png = Files.readAllBytes(file);
                if (png.length <= 64 * 1024) Net.send(p, new FolderSkinPayload(name(file), png));
            } catch (Exception ignored) {
                // unreadable: skip it
            }
        }
    }

    /** What this world's settings mean for {@code p}'s side of the game (the world decides; their own config file doesn't). */
    public static void tell(ServerPlayer p) {
        Net.send(p, new DeathSettingsPayload(FacelessConfig.corpses(), FacelessConfig.blood(), FacelessConfig.darkness(), FacelessConfig.realRain(), FacelessConfig.thunder()));
    }

    /** A setting changed: everyone's told. */
    public static void tellAll(net.minecraft.server.MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) tell(p);
    }

    public static Path folder() {
        return FMLPaths.CONFIGDIR.get().resolve("ambientwoods").resolve("skins");
    }

    private static List<Path> files() {
        List<Path> out = new ArrayList<>();
        try {
            Path dir = folder();
            if (!Files.isDirectory(dir)) return out;
            try (var s = Files.list(dir)) {
                s.filter(f -> f.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png")).sorted().limit(MAX_SKINS).forEach(out::add);
            }
        } catch (Exception ignored) {
            // no folder, no skins
        }
        return out;
    }

    private static String name(Path file) {
        String n = file.getFileName().toString();
        return n.substring(0, n.length() - 4).toLowerCase(java.util.Locale.ROOT);
    }

    /** The folder skins' names ("folder:<name>"), for dressing bodies. */
    public static synchronized List<String> folderNames() {
        if (names == null) {
            names = new ArrayList<>();
            for (Path f : files()) names.add(name(f));
        }
        return names;
    }
}
