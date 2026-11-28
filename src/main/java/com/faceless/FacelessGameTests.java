package com.faceless;

import com.faceless.ai.FallbackReplies;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.Ending;
import com.faceless.haunt.Romance;
import net.minecraft.server.level.ServerPlayer;
import com.faceless.voice.VoiceAudio;
import com.faceless.voice.VoiceHandler;
import com.faceless.voice.VoiceListener;
import com.google.gson.JsonElement;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.io.Reader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Automated checks, run headless with:  gradlew runGameTestServer
 * (or in-game with /test runall).
 *
 * Note: the headless test server builds its world without data-pack dimensions, so the Dead Forest
 * is checked piece by piece here: its dimension file must decode, and its trees must grow.
 */
@GameTestHolder(Faceless.MODID)
@PrefixGameTestTemplate(false)
public class FacelessGameTests {

    /** data/faceless/dimension/dead_forest.json decodes exactly as the game will decode it. */
    @GameTest(template = "empty")
    public static void deadForestDimensionDecodes(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var resource = server.getResourceManager().getResource(Faceless.id("dimension/dead_forest.json"));
        helper.assertTrue(resource.isPresent(), "dimension/dead_forest.json not found");
        try (Reader reader = resource.get().openAsReader()) {
            JsonElement json = JsonParser.parseReader(reader);
            DataResult<LevelStem> result = LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, server.registryAccess()), json);
            helper.assertTrue(result.result().isPresent(),
                    "Dead Forest dimension failed to decode: " + result.error().map(Object::toString).orElse("?"));
        } catch (Exception e) {
            helper.fail("Could not read dimension file: " + e);
        }
        helper.succeed();
    }

    /** Affection tiers and gift tastes behave as designed. */
    @GameTest(template = "empty")
    public static void romanceRules(GameTestHelper helper) {
        helper.assertTrue(Romance.Tier.of(-100) == Romance.Tier.HOSTILE, "-100 should be hostile");
        helper.assertTrue(Romance.Tier.of(0) == Romance.Tier.WARY, "0 should be wary");
        helper.assertTrue(Romance.Tier.of(10) == Romance.Tier.CURIOUS, "10 should be curious");
        helper.assertTrue(Romance.Tier.of(40) == Romance.Tier.FOND, "40 should be fond");
        helper.assertTrue(Romance.Tier.of(70) == Romance.Tier.OBSESSED, "70 should be obsessed");
        helper.assertTrue(Romance.giftValue(new ItemStack(Items.WITHER_ROSE)) > 0, "he should love wither roses");
        helper.assertTrue(Romance.giftValue(new ItemStack(Items.POPPY)) > 0, "flowers should please him");
        helper.assertTrue(Romance.giftValue(new ItemStack(Items.TORCH)) < 0, "he should hate torches");
        helper.assertTrue(Romance.giftValue(new ItemStack(Items.IRON_SWORD)) < 0, "he should hate swords");
        helper.assertTrue(Romance.giftValue(new ItemStack(Items.COBBLESTONE)) == 0, "he should ignore cobblestone");
        helper.succeed();
    }

    /** His hand-written replies: right mood, right affection, and distress always gets the gentle answer. */
    @GameTest(template = "empty")
    public static void fallbackReplies(GameTestHelper helper) {
        net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(42);
        for (Romance.Tier tier : Romance.Tier.values()) {
            for (String msg : new String[] {"i love you", "i hate you, go away", "are you there?", "hello"}) {
                String reply = FallbackReplies.reply(msg, tier, "Alex", r);
                helper.assertTrue(reply != null && !reply.isBlank(), "no reply to '" + msg + "' at " + tier);
                helper.assertTrue(!reply.equals(FallbackReplies.GENTLE), "'" + msg + "' should not get the gentle reply");
            }
        }
        helper.assertTrue(FallbackReplies.sentiment("i love you") > 0, "love should read as kind");
        helper.assertTrue(FallbackReplies.sentiment("i hate you") < 0, "hate should read as cruel");
        helper.assertTrue(FallbackReplies.sentiment("hello") == 0, "hello should read as neutral");
        helper.assertTrue(FallbackReplies.affectionDelta("i love you") > 0, "kindness should raise affection");
        helper.assertTrue(FallbackReplies.affectionDelta("i hate you") < 0, "cruelty should lower affection");

        // Real distress: always the gentle, out-of-character reply, no affection change, at every tier.
        for (String msg : new String[] {"i want to die", "I think I'm going to KILL MYSELF", "thinking about suicide",
                "i want to hurt myself", "self-harm"}) {
            helper.assertTrue(FallbackReplies.isDistress(msg), "'" + msg + "' should count as distress");
            helper.assertTrue(FallbackReplies.affectionDelta(msg) == 0, "distress must not change affection");
            for (Romance.Tier tier : Romance.Tier.values()) {
                helper.assertTrue(FallbackReplies.reply(msg, tier, "Alex", r).equals(FallbackReplies.GENTLE),
                        "'" + msg + "' at " + tier + " should get the gentle reply");
            }
        }
        helper.assertTrue(!FallbackReplies.isDistress("the creeper wants to kill me"), "game talk is not distress");
        helper.succeed();
    }

    /** Sign replies fit on a sign, letters split into pages, chat mentions are noticed, answered signs stick. */
    @GameTest(template = "empty")
    public static void correspondenceRules(GameTestHelper helper) {
        var lines = Correspondence.wrap("i read your sign four hundred times and i will read it again tonight", 15, 4);
        helper.assertTrue(lines.size() <= 4, "sign reply has too many lines: " + lines);
        for (String line : lines) helper.assertTrue(line.length() <= 15, "sign line too long: '" + line + "'");
        helper.assertTrue(Correspondence.wrap("supercalifragilisticexpialidocious", 15, 4).get(0).length() == 15,
                "long words should be broken");

        String letter = "i ".repeat(300).trim();
        var pages = Romance.splitPages(letter, 220);
        helper.assertTrue(pages.size() >= 3, "a long letter should take several pages");
        for (String page : pages) helper.assertTrue(page.length() <= 220, "letter page too long");
        helper.assertTrue(Romance.splitPages("short", 220).size() == 1, "short letter is one page");

        helper.assertTrue(Correspondence.mentionsHim("hey Faceless are you out there"), "should notice his name");
        helper.assertTrue(Correspondence.mentionsHim("is someone there?"), "should notice 'is someone there'");
        helper.assertTrue(!Correspondence.mentionsHim("anyone have iron?"), "should ignore unrelated chat");

        helper.assertTrue(!Correspondence.isLetter(new ItemStack(Items.BOOK)), "a plain book is not a letter");
        helper.assertTrue(Correspondence.isLetter(new ItemStack(Items.WRITABLE_BOOK)), "book and quill is a letter");
        helper.assertTrue(Correspondence.bookText(new ItemStack(Items.WRITABLE_BOOK)).isEmpty(), "blank book has no text");
        helper.assertTrue(Romance.giftValue(new ItemStack(Items.WRITABLE_BOOK)) == 0, "books are letters, not gifts");

        // Answered signs survive a save and load.
        com.faceless.haunt.HauntData data = new com.faceless.haunt.HauntData();
        String key = Correspondence.signKey(new BlockPos(1, 64, -3), "hello");
        data.markSignAnswered(key);
        com.faceless.haunt.HauntData loaded = new com.faceless.haunt.HauntData();
        loaded.deserializeNBT(helper.getLevel().registryAccess(), data.serializeNBT(helper.getLevel().registryAccess()));
        helper.assertTrue(loaded.answeredSigns.contains(key), "answered signs should be saved");
        helper.assertTrue(!key.equals(Correspondence.signKey(new BlockPos(1, 64, -3), "hello?")),
                "editing a sign should make it new again");
        for (int i = 0; i < 300; i++) data.markSignAnswered("k" + i);
        helper.assertTrue(data.answeredSigns.size() == 256, "answered signs should be capped");
        helper.succeed();
    }

    /** A real sign near the shrine is found and read, front and back. */
    @GameTest(template = "empty")
    public static void signsAreRead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos ground = helper.absolutePos(new BlockPos(1, 0, 1));
        BlockPos signPos = ground.above();
        level.setBlock(ground, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(signPos, Blocks.OAK_SIGN.defaultBlockState(), 3);
        var be = level.getBlockEntity(signPos);
        helper.assertTrue(be instanceof net.minecraft.world.level.block.entity.SignBlockEntity, "no sign block entity");
        var sign = (net.minecraft.world.level.block.entity.SignBlockEntity) be;
        sign.setText(new net.minecraft.world.level.block.entity.SignText()
                .setMessage(0, net.minecraft.network.chat.Component.literal("hello"))
                .setMessage(1, net.minecraft.network.chat.Component.literal("are you there")), true);
        sign.setText(new net.minecraft.world.level.block.entity.SignText()
                .setMessage(0, net.minecraft.network.chat.Component.literal("?")), false);
        var found = Correspondence.signsNear(level, signPos.offset(5, 0, 0), Correspondence.SIGN_RADIUS);
        helper.assertTrue(found.contains(sign), "sign 5 blocks away should be found");
        helper.assertTrue(Correspondence.signText(sign).equals("hello are you there ?"),
                "sign read as '" + Correspondence.signText(sign) + "'");
        helper.assertTrue(!Correspondence.signsNear(level, signPos.offset(9, 0, 0), Correspondence.SIGN_RADIUS).contains(sign),
                "sign 9 blocks away is too far");
        helper.succeed();
    }

    /** Voice audio: loudness, the .wav file sent for transcription, and cutting speech into sentences. */
    @GameTest(template = "empty")
    public static void voiceAudio(GameTestHelper helper) {
        short[] silence = new short[960];
        short[] quiet = tone(960, 300), loud = tone(960, 20000);
        helper.assertTrue(VoiceAudio.decibels(silence) <= -80, "silence should be very quiet");
        helper.assertTrue(VoiceAudio.decibels(quiet) < VoiceAudio.decibels(loud), "louder tone should measure louder");
        helper.assertTrue(VoiceAudio.decibels(loud) > -10, "a loud tone should be loud (sine at 60% is about -7 dB), was " + VoiceAudio.decibels(loud));

        short[] second = tone(48000, 8000);
        short[] down = VoiceAudio.downsample3(second);
        helper.assertTrue(down.length == 16000, "48k to 16k should keep one second");
        byte[] wav = VoiceAudio.wav(down, 16000);
        helper.assertTrue(wav.length == 44 + 32000, "wav size wrong: " + wav.length);
        helper.assertTrue(new String(wav, 0, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")
                && new String(wav, 8, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("WAVE"), "not a wav header");
        int rate = (wav[24] & 0xFF) | (wav[25] & 0xFF) << 8 | (wav[26] & 0xFF) << 16 | (wav[27] & 0xFF) << 24;
        helper.assertTrue(rate == 16000, "wav sample rate should be 16000, was " + rate);

        // One second of talking, a pause, then a sentence.
        VoiceListener listener = new VoiceListener();
        java.util.UUID id = java.util.UUID.randomUUID();
        long t = 1000;
        for (int i = 0; i < 50; i++, t += 20) listener.onAudio(id, tone(960, 8000), false, t);
        helper.assertTrue(listener.poll(t).isEmpty(), "still talking: no sentence yet");
        helper.assertTrue(listener.loudness(id, t).peakDb() > -20, "should be loud right now");
        var done = listener.poll(t + VoiceListener.GAP_MS + 10);
        helper.assertTrue(done.size() == 1, "a pause should end the sentence");
        helper.assertTrue(done.get(0).pcm().length == 48000, "the sentence should hold one second of audio");
        helper.assertTrue(!done.get(0).whispered(), "that was not a whisper");
        helper.assertTrue(listener.poll(t + 5000).isEmpty(), "a sentence is only handed out once");
        helper.assertTrue(listener.loudness(id, t + 5000).peakDb() <= -80, "silent after a few seconds");

        // A click is ignored; whispering is remembered.
        for (int i = 0; i < 5; i++, t += 20) listener.onAudio(id, tone(960, 8000), true, t);
        helper.assertTrue(listener.poll(t + 2000).isEmpty(), "a short click is not a sentence");
        t += 3000;
        for (int i = 0; i < 50; i++, t += 20) listener.onAudio(id, tone(960, 2000), true, t);
        helper.assertTrue(listener.loudness(id, t).whispering(), "whisper mode should be noticed");
        helper.assertTrue(listener.poll(t + 1000).get(0).whispered(), "a whispered sentence");

        // Twenty seconds without a pause is cut off.
        t += 5000;
        for (int i = 0; i < 1100; i++, t += 20) listener.onAudio(id, tone(960, 8000), false, t);
        var cut = listener.poll(t);
        helper.assertTrue(cut.size() == 1 && cut.get(0).pcm().length == VoiceListener.MAX_SAMPLES, "long speech should be cut at 20 s");
        helper.succeed();
    }

    /** What he does with voice: when he speaks up, and how loud is too loud in the Dead Forest. */
    @GameTest(template = "empty")
    public static void voiceRules(GameTestHelper helper) {
        helper.assertTrue(VoiceHandler.aboutHim("dude the slenderman is following me"), "slenderman is him");
        helper.assertTrue(VoiceHandler.aboutHim("I think that thing is watching us"), "'that thing' is him");
        helper.assertTrue(VoiceHandler.aboutHim("faceless is so ugly"), "his name is him");
        helper.assertTrue(!VoiceHandler.aboutHim("pass me the iron pickaxe"), "normal talk is not about him");
        helper.assertTrue(VoiceHandler.replyChance(true, -1, false) > VoiceHandler.replyChance(true, 0, false),
                "insults should get an answer more often");
        helper.assertTrue(VoiceHandler.replyChance(false, 0, false) == 0, "talk not about him gets no answer");
        helper.assertTrue(VoiceHandler.replyChance(false, 0, true) > 0, "he may answer right after he whispered");

        int talk = -38, shout = -18;
        helper.assertTrue(VoiceHandler.noiseState(-50, false, talk, shout) == 0, "-50 dB is quiet");
        helper.assertTrue(VoiceHandler.noiseState(-30, false, talk, shout) == 1, "-30 dB is talking");
        helper.assertTrue(VoiceHandler.noiseState(-10, false, talk, shout) == 2, "-10 dB is shouting");
        helper.assertTrue(VoiceHandler.noiseState(-10, true, talk, shout) == 0, "whisper mode is always safe");
        helper.assertTrue(VoiceHandler.meter(-60) == 0 && VoiceHandler.meter(0) == 100 && VoiceHandler.meter(-90) == 0,
                "meter should run 0 to 100");
        helper.assertTrue(!com.faceless.ai.AssemblyAI.enabled(), "no AssemblyAI key in the test config");
        helper.succeed();
    }

    /** The agreed ending map, and which endings are real, gentle, or end the haunting. */
    @GameTest(template = "empty")
    public static void endingMap(GameTestHelper helper) {
        helper.assertTrue(Ending.choose(Romance.Tier.OBSESSED, true) == Ending.FACELESS, "obsessed + yes = become Faceless");
        helper.assertTrue(Ending.choose(Romance.Tier.FOND, true) == Ending.HOME, "fond + yes = home in the forest");
        helper.assertTrue(Ending.choose(Romance.Tier.OBSESSED, false) == Ending.TAKEN, "obsessed + no = taken");
        helper.assertTrue(Ending.choose(Romance.Tier.FOND, false) == Ending.HEARTBROKEN, "fond + no = heartbroken");
        for (boolean yes : new boolean[] {true, false}) {
            helper.assertTrue(Ending.choose(Romance.Tier.CURIOUS, yes) == Ending.ERASED, "curious = erased");
            helper.assertTrue(Ending.choose(Romance.Tier.WARY, yes) == Ending.ERASED, "wary = erased");
            helper.assertTrue(Ending.choose(Romance.Tier.HOSTILE, yes) == Ending.KILLED, "hostile = killed");
        }
        for (Ending e : new Ending[] {Ending.KILLED, Ending.ERASED, Ending.TAKEN, Ending.HEARTBROKEN}) {
            helper.assertTrue(e.real, e + " should be a real ending");
        }
        for (Ending e : new Ending[] {Ending.FACELESS, Ending.HOME, Ending.FAMILY, Ending.MATCHMAKER, Ending.NONE}) {
            helper.assertTrue(!e.real, e + " should be story only");
        }
        helper.assertTrue(Ending.HOME.gentle() && Ending.FAMILY.gentle() && Ending.MATCHMAKER.gentle(), "happy endings are gentle");
        helper.assertTrue(Ending.HEARTBROKEN.stopsHaunting() && Ending.KILLED.stopsHaunting() && Ending.FACELESS.stopsHaunting(),
                "these endings stop the haunting");
        helper.assertTrue(!Ending.ERASED.stopsHaunting(), "erased starts over instead");
        // Wary players: a coin flip between erased and let go. Both must actually happen.
        net.minecraft.util.RandomSource coin = net.minecraft.util.RandomSource.create(7);
        int letGo = 0;
        for (int i = 0; i < 200; i++) if (com.faceless.haunt.Endings.waryLetsGo(coin)) letGo++;
        helper.assertTrue(letGo > 60 && letGo < 140, "wary should be about half let go, half erased (got " + letGo + "/200)");
        helper.assertTrue(Ending.byName("taken") == Ending.TAKEN && Ending.byName("???") == Ending.NONE, "names should load safely");

        // Everything about an ending survives a save and load.
        var reg = helper.getLevel().registryAccess();
        com.faceless.haunt.HauntData data = new com.faceless.haunt.HauntData();
        java.util.UUID friend = java.util.UUID.randomUUID();
        data.ending = Ending.ERASED;
        data.endingPartner = "Alex";
        data.erasedBackup = new net.minecraft.nbt.CompoundTag();
        data.erasedBackup.putString("marker", "kept");
        data.killedFromMode = 2;
        data.hasRescueSpot = true;
        data.rescueX = 10; data.rescueY = 64; data.rescueZ = -5;
        data.friendCredit.put(friend, 12);
        data.closeness.put(friend, 1300);
        com.faceless.haunt.HauntData loaded = new com.faceless.haunt.HauntData();
        loaded.deserializeNBT(reg, data.serializeNBT(reg));
        helper.assertTrue(loaded.ending == Ending.ERASED && loaded.endingPartner.equals("Alex"), "ending should be saved");
        helper.assertTrue(loaded.erasedBackup != null && loaded.erasedBackup.getString("marker").equals("kept"), "backup should be saved");
        helper.assertTrue(loaded.hasRescueSpot && loaded.rescueX == 10 && loaded.rescueY == 64 && loaded.rescueZ == -5, "rescue spot saved");
        helper.assertTrue(loaded.friendCredit.getOrDefault(friend, 0) == 12, "friend credit saved");
        helper.assertTrue(loaded.closeness.getOrDefault(friend, 0) == 1300, "closeness saved");
        helper.assertTrue(loaded.killedFromMode == 2, "game mode to restore saved");
        helper.assertTrue(com.faceless.haunt.Endings.FAMILY_SECONDS == 1200, "family needs 20 minutes together");
        helper.succeed();
    }

    /** Real endings really can be undone: erased gives back every item; killed gives back your game mode. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void endingsUndo(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        player.getEnderChestInventory().setItem(3, new ItemStack(Items.EMERALD, 7));

        com.faceless.haunt.Endings.play(player, Ending.ERASED, "");
        com.faceless.haunt.HauntData data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        helper.assertTrue(data.ending == Ending.ERASED, "should be erased");
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 0, "inventory should be wiped");
        helper.assertTrue(player.getEnderChestInventory().isEmpty(), "ender chest should be wiped");
        helper.assertTrue(data.erasedBackup != null, "a backup should be kept");

        helper.assertTrue(com.faceless.haunt.Endings.undo(player), "undo should work");
        int emeralds = player.getInventory().countItem(Items.EMERALD) + player.getEnderChestInventory().countItem(Items.EMERALD);
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 5, "diamonds should come back");
        helper.assertTrue(emeralds == 7, "emeralds should come back, got " + emeralds);
        helper.assertTrue(data.ending == Ending.NONE && data.erasedBackup == null, "ending should be cleared");

        // Killed (applied directly here; in the game a jumpscare plays first).
        data.ending = Ending.KILLED;
        data.killedFromMode = net.minecraft.world.level.GameType.SURVIVAL.getId();
        player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        helper.assertTrue(com.faceless.haunt.Endings.undo(player), "undo killed should work");
        helper.assertTrue(player.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.SURVIVAL,
                "should be back in survival");
        helper.assertTrue(!com.faceless.haunt.Endings.undo(player), "nothing left to undo");
        helper.succeed();
    }

    /** His new sounds are registered, listed in sounds.json, and their files are really in the mod. */
    @GameTest(template = "empty")
    public static void newSounds(GameTestHelper helper) {
        var sounds = new java.util.LinkedHashMap<String, net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.sounds.SoundEvent, net.minecraft.sounds.SoundEvent>>();
        sounds.put("heartbeat", com.faceless.registry.ModSounds.HEARTBEAT);
        sounds.put("teleport", com.faceless.registry.ModSounds.TELEPORT);
        sounds.put("music_box", com.faceless.registry.ModSounds.MUSIC_BOX);
        sounds.put("hum", com.faceless.registry.ModSounds.HUM);
        sounds.put("tendrils", com.faceless.registry.ModSounds.TENDRILS);
        sounds.put("tendril_lash", com.faceless.registry.ModSounds.TENDRIL_LASH);
        String json;
        try (var in = Faceless.class.getResourceAsStream("/assets/faceless/sounds.json")) {
            helper.assertTrue(in != null, "sounds.json missing");
            json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        var obj = JsonParser.parseString(json).getAsJsonObject();
        for (var e : sounds.entrySet()) {
            helper.assertTrue(e.getValue().isBound(), "sound " + e.getKey() + " is not registered");
            helper.assertTrue(obj.has(e.getKey()), "sounds.json has no entry for " + e.getKey());
            for (var file : obj.getAsJsonObject(e.getKey()).getAsJsonArray("sounds")) {
                String name = file.isJsonObject() ? file.getAsJsonObject().get("name").getAsString() : file.getAsString();
                String path = "/assets/faceless/sounds/" + name.substring(name.indexOf(':') + 1) + ".ogg";
                helper.assertTrue(Faceless.class.getResource(path) != null, "missing sound file " + path);
            }
        }
        // Sending the teleport sound to a player works (it plays wherever he moved to).
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        com.faceless.haunt.HauntManager.teleportSound(player, player.position().add(20, 0, 0));
        com.faceless.haunt.Romance.musicBox(player, player.position().add(30, 0, 0));
        com.faceless.haunt.Romance.whisper(player, "test");
        helper.succeed();
    }

    private static short[] tone(int samples, int amplitude) {
        short[] pcm = new short[samples];
        for (int i = 0; i < samples; i++) pcm[i] = (short) (Math.sin(i * 2 * Math.PI * 220 / 48000.0) * amplitude);
        return pcm;
    }

    /** Both dead tree features exist and actually grow a bare trunk on coarse dirt. */
    @GameTest(template = "empty")
    public static void deadTreesGrow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (String name : new String[] {"dead_tree", "dead_pole"}) {
            var key = ResourceKey.create(Registries.CONFIGURED_FEATURE, Faceless.id(name));
            var holder = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolder(key);
            helper.assertTrue(holder.isPresent(), "Missing configured feature faceless:" + name);
            ConfiguredFeature<?, ?> feature = holder.get().value();

            BlockPos ground = helper.absolutePos(new BlockPos(0, 0, 0)).above(name.equals("dead_tree") ? 40 : 70);
            for (BlockPos p : BlockPos.betweenClosed(ground.offset(-3, 1, -3), ground.offset(3, 25, 3))) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            }
            level.setBlock(ground, Blocks.COARSE_DIRT.defaultBlockState(), 2);
            boolean placed = feature.place(level, level.getChunkSource().getGenerator(), level.getRandom(), ground.above());
            helper.assertTrue(placed, "faceless:" + name + " refused to grow");

            int logs = 0, leaves = 0;
            for (BlockPos p : BlockPos.betweenClosed(ground.offset(-6, 1, -6), ground.offset(6, 25, 6))) {
                if (level.getBlockState(p).is(BlockTags.LOGS)) logs++;
                if (level.getBlockState(p).is(BlockTags.LEAVES)) leaves++;
            }
            Faceless.LOGGER.info("Dead tree test: faceless:{} grew {} logs, {} leaves", name, logs, leaves);
            helper.assertTrue(logs >= 6, "faceless:" + name + " only grew " + logs + " logs");
            helper.assertTrue(leaves == 0, "faceless:" + name + " should be bare but grew " + leaves + " leaves");
        }
        helper.succeed();
    }
}
