package com.faceless.client;

import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * Entry points the shared code calls when a packet arrives. Everything client-only stays behind
 * these simple static methods, so a dedicated server never has to load a screen class.
 */
public final class ClientHooks {
    private ClientHooks() {}

    /** His sickness, felt: a cough, a burst of static, or shaking hands (see network/SickPayload). */
    /** A dead man's tape: plays the run to the tree at {@code tree}. */
    public static void footage(long tree, long seed) {
        FootageReplay.start(net.minecraft.core.BlockPos.of(tree), seed);
    }

    /** A tape of you asleep (see haunt/SleepTapes). */
    public static void sleepTape(long bed, long seed, int which) {
        FootageReplay.startSleep(net.minecraft.core.BlockPos.of(bed), seed, which);
    }

    public static void bubble(int entity, String text, int ticks) {
        Bubbles.say(entity, text, ticks);
    }

    public static void seesInDark(boolean really) {
        Darkness.seesInDark(really);
    }

    public static void wet(java.util.List<net.minecraft.core.BlockPos> spots, byte[] depths) {
        WetGround.set(spots); // (for the splashes on them)
        PuddleField.wet(spots, depths);
    }

    public static void groundWet(float wetness) {
        PuddleField.wetness(wetness);
    }

    /** Are the rain's rings drawn into the water itself (so no ring particles are wanted)? */
    public static boolean puddleRings() {
        return PuddleSurface.fine();
    }

    public static void mind(int kind, int ticks) {
        MindClient.play(kind, ticks);
    }

    private static net.minecraft.core.BlockPos bolted;

    /** The door that's bolted against you, or none (see haunt/Captured). */
    public static void bolt(net.minecraft.core.BlockPos door, boolean on) {
        bolted = on ? door : null;
    }

    public static boolean bolted(net.minecraft.core.BlockPos door) {
        return door.equals(bolted);
    }

    public static void sick(int what, int ticks) {
        StaticEffect.sick(what, ticks);
    }

    /** Someone near is (or isn't) on one of his branches (see ImpalePose). */
    public static void impaled(int entity, boolean on, int way, int left) {
        ImpalePose.set(entity, on, way, left);
    }

    /** The impaling (see ImpaleScreen). */
    public static void impale(int phase, int tries, float zone, int way, int left) {
        ImpaleScreen.handle(phase, tries, zone, way, left);
    }

    public static void nightmare(int ticks) {
        NightmareClient.set(ticks);
    }

    public static void openPage(int index) {
        Minecraft.getInstance().setScreen(new PageScreen(index));
    }

    /** A page with his own handwriting on it (a reply to something you wrote). */
    public static void openNote(String text) {
        Minecraft.getInstance().setScreen(new PageScreen(text));
    }

    public static void voiceNoise(int level, int state, int talkMark, int shoutMark) {
        NoiseMeter.update(level, state, talkMark, shoutMark);
    }

    public static void openEnding(int ending, String partner) {
        Minecraft.getInstance().setScreen(new EndingScreen(ending, partner));
    }

    public static void setFacelessPlayers(List<java.util.UUID> players) {
        FacelessPlayers.set(players);
    }

    public static void himState(net.minecraft.nbt.CompoundTag state) {
        HimHud.update(state);
    }

    public static void adminPanel(net.minecraft.nbt.CompoundTag state) {
        if (state.getBoolean("settings")) {
            SettingsScreen.update(state);
            return;
        }
        AdminScreen.show(state);
    }

    /** How frightened a villager near you is, and of what (see VillagerPose). */
    public static void villagerMood(int villager, int mood, int target) {
        VillagerPose.set(villager, mood, target);
    }

    /** Something a player's doing that the others see them do (see haunt/PlayerGestures). */
    public static void gesture(int player, int kind, int ticks) {
        PlayerPose.gesture(player, kind, ticks);
    }

    public static void backstab(int attacker, int victim, boolean start) {
        BackstabClient.onPayload(attacker, victim, start);
    }

    public static void openDialogue(String line, List<String> options) {
        Minecraft.getInstance().setScreen(new DialogueScreen(line, options));
    }

    public static void deathSettings(boolean corpses, boolean blood, boolean darkness, boolean rain, boolean thunder) {
        DeathClient.settings(corpses, blood);
        Darkness.fromServer(darkness);
        Rain.fromServer(rain);
        Thunder.fromServer(thunder);
    }

    public static void thunder(double x, double z, int seed) {
        Thunder.strike(x, z, seed);
    }

    public static void folderSkin(String name, byte[] png) {
        BodySkins.addFolderSkin(name, png);
    }

    /** A villager talking: a new conversation, or their answer in the one already open. */
    public static void openVillagerTalk(int villager, String who, String line, List<String> options) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof VillagerTalkScreen open && open.villager() == villager) open.update(who, line, options);
        else mc.setScreen(new VillagerTalkScreen(villager, who, line, options));
    }
}
