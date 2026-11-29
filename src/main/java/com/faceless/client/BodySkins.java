package com.faceless.client;

import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.component.ResolvableProfile;

/**
 * The skin a body (or the child with him) wears: a real player's ("player:<uuid>", with their
 * profile), one of the game's own ("builtin:wide/steve"), one of the mod's ("mod:hiker"), or one from
 * the server's skins folder ("folder:<name>", sent to us when we joined).
 */
public final class BodySkins {
    private BodySkins() {}

    /** A texture, and whether it's a slim-armed skin. */
    public record Skin(ResourceLocation texture, boolean slim) {}

    private static final Map<UUID, PlayerSkin> PLAYERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> ASKED = new ConcurrentHashMap<>();
    private static final Map<String, ResourceLocation> FOLDER = new ConcurrentHashMap<>();

    public static Skin of(CompoundTag looks) {
        String key = looks.getString("skin");
        boolean slim = looks.getBoolean("slim");
        int colon = key.indexOf(':');
        String kind = colon < 0 ? "" : key.substring(0, colon), what = colon < 0 ? key : key.substring(colon + 1);
        switch (kind) {
            case "player" -> {
                PlayerSkin s = player(what, looks);
                return new Skin(s.texture(), s.model() == PlayerSkin.Model.SLIM);
            }
            case "builtin" -> {
                ResourceLocation t = ResourceLocation.tryBuild("minecraft", "textures/entity/player/" + what + ".png");
                if (exists(t)) return new Skin(t, what.startsWith("slim/"));
            }
            case "mod" -> {
                ResourceLocation t = ResourceLocation.tryBuild("faceless", "textures/entity/skins/" + what + ".png");
                if (exists(t)) return new Skin(t, slim);
            }
            case "stranger" -> { // one of the players who was never there (see haunt/Strangers)
                ResourceLocation t = ResourceLocation.tryBuild("faceless", "textures/entity/players/p" + what + ".png");
                if (exists(t)) return new Skin(t, false);
            }
            case "folder" -> {
                ResourceLocation t = FOLDER.get(what);
                if (t != null) return new Skin(t, slim);
            }
            default -> { }
        }
        return new Skin(DefaultPlayerSkin.getDefaultTexture(), false);
    }

    private static final Map<ResourceLocation, Boolean> EXISTS = new ConcurrentHashMap<>();

    /** A skin that's really there (a mistyped name is worn as the default skin, not as the missing-texture checkerboard). */
    private static boolean exists(@javax.annotation.Nullable ResourceLocation texture) {
        return texture != null && EXISTS.computeIfAbsent(texture, t -> Minecraft.getInstance().getResourceManager().getResource(t).isPresent());
    }

    private static PlayerSkin player(String uuid, CompoundTag looks) {
        UUID id;
        try {
            id = UUID.fromString(uuid);
        } catch (IllegalArgumentException e) {
            return DefaultPlayerSkin.get(UUID.randomUUID());
        }
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            PlayerInfo info = connection.getPlayerInfo(id);
            if (info != null) return info.getSkin();
        }
        PlayerSkin known = PLAYERS.get(id);
        if (known != null) return known;
        if (ASKED.putIfAbsent(id, true) == null) {
            Optional<GameProfile> profile = looks.contains("profile")
                    ? ResolvableProfile.CODEC.parse(NbtOps.INSTANCE, looks.get("profile")).resultOrPartial(e -> {}).map(ResolvableProfile::gameProfile)
                    : Optional.empty();
            profile.ifPresent(p -> Minecraft.getInstance().getSkinManager().getOrLoad(p).thenAccept(s -> PLAYERS.put(id, s)));
        }
        return DefaultPlayerSkin.get(id);
    }

    /** A skin from the server's folder (PNG bytes), registered as a texture. */
    public static void addFolderSkin(String name, byte[] png) {
        Minecraft mc = Minecraft.getInstance();
        try {
            var image = com.mojang.blaze3d.platform.NativeImage.read(png);
            if (image.getWidth() != 64 || (image.getHeight() != 64 && image.getHeight() != 32)) {
                image.close();
                return;
            }
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("faceless", "skins_folder/" + name.replaceAll("[^a-z0-9_.-]", "_"));
            mc.getTextureManager().register(id, new DynamicTexture(image));
            FOLDER.put(name, id);
        } catch (Exception ignored) {
            // not a usable skin
        }
    }
}
