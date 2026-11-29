package com.faceless.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Development only: numbers read from faceless_tune.txt in the game folder ("key=value" lines), re-read
 * while the game runs, so poses can be tuned without rebuilding. In a real game it always gives the default.
 */
final class DevTune {
    private DevTune() {}

    private static final boolean DEV = !net.neoforged.fml.loading.FMLEnvironment.production;
    private static final Path FILE = Path.of("faceless_tune.txt");
    private static Map<String, Float> values = Map.of();
    private static long readAt;

    static float get(String key, float def) {
        if (!DEV) return def;
        long now = System.currentTimeMillis();
        if (now - readAt > 250) {
            readAt = now;
            Map<String, Float> v = new HashMap<>();
            try {
                if (Files.exists(FILE)) {
                    for (String line : Files.readAllLines(FILE)) {
                        int eq = line.indexOf('=');
                        if (eq > 0) v.put(line.substring(0, eq).trim(), Float.parseFloat(line.substring(eq + 1).trim()));
                    }
                }
            } catch (Exception ignored) {
                // keep the defaults
            }
            values = v;
        }
        return values.getOrDefault(key, def);
    }
}
