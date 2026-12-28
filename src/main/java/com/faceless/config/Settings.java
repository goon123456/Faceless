package com.faceless.config;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The settings, as the in-game screen sees them (see client/SettingsScreen): every switch and number, by name, with its
 * value; and for each service key, only whether one is set. Changed from the screen by whoever runs the world (its
 * owner in single player; an operator on a server), and nobody else is told anything.
 */
public final class Settings {
    private Settings() {}

    private record Opt(String id, String label, ModConfigSpec.ConfigValue<?> value, int min, int max) {}

    private static List<Opt> opts() {
        List<Opt> o = new ArrayList<>();
        o.add(new Opt("fastForward", "Fast-forward (for playtesting)", FacelessConfig.FAST_FORWARD, 0, 0));
        o.add(new Opt("eventSpacing", "How rare his visits are (1-20)", FacelessConfig.RARITY, 1, 20));
        o.add(new Opt("newPlayerGraceDays", "Quiet days for a new player", FacelessConfig.QUIET_DAYS, 0, 30));
        o.add(new Opt("finale", "The endings", FacelessConfig.ENDINGS, 0, 0));
        o.add(new Opt("chatReplies", "He answers chat", FacelessConfig.LISTEN_TO_CHAT, 0, 0));
        o.add(new Opt("voiceInput", "He listens to voice chat", FacelessConfig.LISTEN_TO_VOICE, 0, 0));
        o.add(new Opt("voiceLures", "He reuses players' voices", FacelessConfig.VOICE_ECHO, 0, 0));
        o.add(new Opt("talkDecibels", "Voice: loud enough to be talking", FacelessConfig.TALK_DB, -60, 0));
        o.add(new Opt("shoutDecibels", "Voice: loud enough to be shouting", FacelessConfig.SHOUT_DB, -60, 0));
        o.add(new Opt("minimalHints", "Few on-screen hints", FacelessConfig.SUBTLE, 0, 0));
        o.add(new Opt("villagerChat", "Villagers talk before trading", FacelessConfig.VILLAGER_TALK, 0, 0));
        o.add(new Opt("atmosphere", "Weather, crows, seeing things", FacelessConfig.ATMOSPHERE, 0, 0));
        o.add(new Opt("darkness", "The dark is truly dark", FacelessConfig.DARKNESS, 0, 0));
        o.add(new Opt("punishFullbright", "He kills fullbright cheaters", FacelessConfig.PUNISH_FULLBRIGHT, 0, 0));
        o.add(new Opt("romance", "Romance (and his obsession)", FacelessConfig.ROMANCE, 0, 0));
        o.add(new Opt("partnerChance", "He sends a named proxy along on jobs (%)", FacelessConfig.PARTNER_CHANCE, 0, 100));
        o.add(new Opt("namedTalk", "Named proxies talk back", FacelessConfig.NAMED_TALK, 0, 0));
        o.add(new Opt("bonds", "They can come to care about you", FacelessConfig.BONDS, 0, 0));
        o.add(new Opt("captureChance", "His proxies take you alive (%)", FacelessConfig.CAPTURE_CHANCE, 0, 100));
        o.add(new Opt("puddles", "Puddles in heavy rain", FacelessConfig.PUDDLES, 0, 0));
        o.add(new Opt("rain", "Rain falls as real drops", FacelessConfig.REAL_RAIN, 0, 0));
        o.add(new Opt("thunder", "Thunder rolls in from far off", FacelessConfig.THUNDER, 0, 0));
        o.add(new Opt("carriedLight", "Carried torches give light", FacelessConfig.CARRIED_LIGHT, 0, 0));
        o.add(new Opt("bodies", "The dead leave bodies", FacelessConfig.CORPSES, 0, 0));
        o.add(new Opt("bodyMinutes", "Minutes a creature's body stays", FacelessConfig.BODY_MINUTES, 1, 180));
        o.add(new Opt("playerBodyMinutes", "Minutes a player's body stays", FacelessConfig.PLAYER_BODY_MINUTES, 1, 600));
        o.add(new Opt("blood", "Blood", FacelessConfig.BLOOD, 0, 0));
        o.add(new Opt("paleTrees", "His pale trees grow (new chunks)", FacelessConfig.PALE_TREES, 0, 0));
        o.add(new Opt("slenderWoods", "His woods grow (new chunks)", FacelessConfig.SLENDER_WOODS, 0, 0));
        o.add(new Opt("camps", "Abandoned camps (new chunks)", FacelessConfig.CAMPS, 0, 0));
        o.add(new Opt("landmarks", "Lookout towers and old wells (new chunks)", FacelessConfig.LANDMARKS, 0, 0));
        return o;
    }

    /** May {@code player} see and change them? Whoever's world it is; or an operator. */
    public static boolean allowed(ServerPlayer player) {
        return player.hasPermissions(2) || player.getServer().isSingleplayerOwner(player.getGameProfile());
    }

    /** Everything the screen shows. (No key is ever in here: only whether there is one.) */
    public static CompoundTag state(String status) {
        CompoundTag state = new CompoundTag();
        state.putBoolean("settings", true);
        state.putString("status", status);
        ListTag list = new ListTag();
        for (Opt o : opts()) {
            CompoundTag t = new CompoundTag();
            t.putString("id", o.id());
            t.putString("label", o.label());
            Object v = o.value().get();
            if (v instanceof Boolean b) {
                t.putBoolean("on", b);
            } else if (v instanceof Integer i) {
                t.putInt("value", i);
                t.putInt("min", o.min());
                t.putInt("max", o.max());
            }
            list.add(t);
        }
        state.put("opts", list);
        CompoundTag keys = new CompoundTag();
        keys.putBoolean(Secrets.GROQ, Secrets.has(Secrets.GROQ));
        keys.putBoolean(Secrets.OPENAI, Secrets.has(Secrets.OPENAI));
        keys.putBoolean(Secrets.FREE, Secrets.has(Secrets.FREE));
        keys.putBoolean(Secrets.ASSEMBLY, Secrets.has(Secrets.ASSEMBLY));
        state.put("keys", keys);
        return state;
    }

    /** "This mod has no settings": what anyone else is told. */
    public static CompoundTag nothing() {
        CompoundTag state = new CompoundTag();
        state.putBoolean("settings", true);
        state.putBoolean("denied", true);
        return state;
    }

    /** One thing done from the screen: its state after, to show. */
    public static CompoundTag handle(ServerPlayer player, String what, String arg) {
        if (!allowed(player)) return nothing();
        String status = "";
        if (what.startsWith("key:")) {
            String which = what.substring(4);
            if (which.equals(Secrets.GROQ) || which.equals(Secrets.OPENAI) || which.equals(Secrets.FREE) || which.equals(Secrets.ASSEMBLY)) {
                Secrets.set(which, arg);
                status = arg.isBlank() ? "Key removed." : "Key saved. It won't be shown again.";
                if (!arg.isBlank() && !which.equals(Secrets.ASSEMBLY)) {
                    status = "Key saved. Trying it out: the answer comes up in chat.";
                    test(player);
                }
            }
        } else if (what.startsWith("set:")) {
            status = set(what.substring(4), arg) ? "Saved." : "That can't be set to that.";
        }
        return state(status);
    }

    /** Tries the services out, and tells whoever asked how it went. */
    public static void test(ServerPlayer player) {
        var server = player.getServer();
        com.faceless.ai.Online.test(line -> server.execute(() -> player.sendSystemMessage(net.minecraft.network.chat.Component.literal(line).withStyle(net.minecraft.ChatFormatting.GRAY))));
    }

    /** Sets the option called {@code id} from {@code value} ("true"/"false", or a number in range). */
    @SuppressWarnings("unchecked")
    public static boolean set(String id, String value) {
        Opt o = find(id);
        if (o == null) return false;
        Object now = o.value().get();
        try {
            if (now instanceof Boolean) {
                ((ModConfigSpec.ConfigValue<Boolean>) o.value()).set(Boolean.parseBoolean(value));
            } else if (now instanceof Integer) {
                int v = Integer.parseInt(value.trim());
                if (v < o.min() || v > o.max()) return false;
                ((ModConfigSpec.ConfigValue<Integer>) o.value()).set(v);
            } else {
                return false;
            }
        } catch (NumberFormatException e) {
            return false;
        }
        FacelessConfig.SPEC.save();
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) com.faceless.death.DeathSync.tellAll(server); // (what players' games need to know of it)
        return true;
    }

    @Nullable
    private static Opt find(String id) {
        for (Opt o : opts()) if (o.id().equals(id)) return o;
        return null;
    }
}
