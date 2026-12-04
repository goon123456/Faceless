package com.faceless.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * A key of the admin's own that opens the admin panel ({@code /faceless admin keybind <key>}). Kept in a little file
 * in the config folder, and on purpose not in the controls list, so nobody looking at the controls sees it.
 */
public final class AdminKey {
    private AdminKey() {}

    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("ambientwoods-adminkey.txt");
    private static int code = -2; // (-2: not read yet; -1: none)
    private static boolean down;

    static void set(String name) {
        Minecraft mc = Minecraft.getInstance();
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (n.equals("none") || n.equals("off") || n.equals("clear")) {
            code = -1;
            save("");
            say(mc, "Admin key cleared.");
            return;
        }
        int c = parse(n);
        if (c < 0) {
            say(mc, "Don't know a key called \"" + name + "\". Try something like g, f8, rshift, keypad5, insert.");
            return;
        }
        code = c;
        save(n);
        down = true; // (not straight away, while it's held)
        say(mc, "The admin panel now opens with " + InputConstants.Type.KEYSYM.getOrCreate(c).getDisplayName().getString() + ".");
    }

    private static int parse(String n) {
        String[] tries = {n, n.replace("_", "."), aliases(n)};
        for (String s : tries) {
            if (s == null) continue;
            try {
                InputConstants.Key k = InputConstants.getKey("key.keyboard." + s);
                if (k != InputConstants.UNKNOWN && k.getValue() >= 0) return k.getValue();
            } catch (IllegalArgumentException ignored) {}
        }
        return -1;
    }

    private static String aliases(String n) {
        return switch (n) {
            case "rshift" -> "right.shift";
            case "lshift" -> "left.shift";
            case "rctrl", "rcontrol" -> "right.control";
            case "lctrl", "lcontrol" -> "left.control";
            case "ralt" -> "right.alt";
            case "lalt" -> "left.alt";
            case "esc" -> "escape";
            case "del" -> "delete";
            case "ins" -> "insert";
            case "pgup" -> "page.up";
            case "pgdn", "pgdown" -> "page.down";
            default -> n.startsWith("keypad") ? "keypad." + n.substring(6) : n.startsWith("numpad") ? "keypad." + n.substring(6) : null;
        };
    }

    private static void save(String n) {
        try {
            Files.writeString(FILE, n);
        } catch (Exception ignored) {}
    }

    private static void load() {
        code = -1;
        try {
            if (Files.exists(FILE)) {
                String n = Files.readString(FILE).trim();
                if (!n.isEmpty()) code = parse(n);
            }
        } catch (Exception ignored) {}
    }

    private static void say(Minecraft mc, String s) {
        if (mc.player != null) mc.player.displayClientMessage(Component.literal(s), false);
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        if (code == -2) load();
        if (code < 0) return;
        Minecraft mc = Minecraft.getInstance();
        boolean now = InputConstants.isKeyDown(mc.getWindow().getWindow(), code);
        boolean pressed = now && !down;
        down = now;
        if (pressed && mc.screen == null && mc.player != null && mc.player.hasPermissions(2) && mc.getConnection() != null) mc.getConnection().sendCommand("faceless admin");
    }
}
