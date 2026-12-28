package com.faceless;

import java.util.List;
import com.faceless.ai.FallbackReplies;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.Ending;
import com.faceless.haunt.Him;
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


    /** He's never warmer than wary; his favorite is the one who did a hundred and fifty jobs; old endings load safely. */
    @GameTest(template = "empty")
    public static void regardRules(GameTestHelper helper) {
        helper.assertTrue(Him.Tier.of(-100) == Him.Tier.HOSTILE, "-100 should be hostile");
        helper.assertTrue(Him.Tier.of(0) == Him.Tier.WARY, "0 should be wary");
        helper.assertTrue(Him.Tier.of(100) == Him.Tier.WARY, "he's never warmer than wary");
        ServerPlayer player = mock(helper);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        for (int i = 0; i < 50; i++) Him.add(player, 10, null);
        helper.assertTrue(data.affection <= Him.CEILING, "kindness never takes him past wary: " + data.affection);
        Him.set(player, 80);
        helper.assertTrue(data.affection == Him.CEILING, "not even by command: " + data.affection);
        data.missionsDone = com.faceless.haunt.Favorite.JOBS - 1;
        helper.assertTrue(!com.faceless.haunt.Favorite.is(data), "149 jobs: not yet");
        data.missionsDone = com.faceless.haunt.Favorite.JOBS;
        helper.assertTrue(com.faceless.haunt.Favorite.is(data) && Him.tier(player) == Him.Tier.FAVORITE, "150: his favorite");
        helper.assertTrue(com.faceless.haunt.Favorite.lighter(data, 1000) == 500, "his favorite is punished half as long");
        for (int i = 0; i < 20; i++) {
            var gift = com.faceless.haunt.Favorite.gift(player);
            helper.assertTrue(!gift.isEmpty() && gift.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME), "his gifts are named");
        }
        // old saves: the romance endings are gone, the killed one is "on his tree"
        helper.assertTrue(Ending.byName("KILLED") == Ending.PUT_ON_TREE, "killed: on his tree now");
        for (String old : new String[] {"HOME", "FAMILY", "MATCHMAKER", "TAKEN", "HEARTBROKEN", "ERASED", "FACELESS"}) {
            helper.assertTrue(Ending.byName(old) == Ending.NONE, old + " is gone");
        }
        helper.succeed();
    }

    /** His mind without an AI key: reads negations, remembers his questions, doesn't repeat himself, fits signs, writes letters. */
    @GameTest(template = "empty")
    public static void offlineMind(GameTestHelper helper) {
        net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(7);
        helper.assertTrue(FallbackReplies.sentiment("i don't love you") < 0, "'i don't love you' is unkind");
        helper.assertTrue(FallbackReplies.sentiment("i dont hate you") > 0, "'i dont hate you' is kind");
        helper.assertTrue(FallbackReplies.sentiment("i don't like creepers") == 0, "not liking creepers is not about him");
        helper.assertTrue(FallbackReplies.sentiment("i'm on a diet") == 0, "'diet' is not 'die'");
        helper.assertTrue(FallbackReplies.sentiment("ily") > 0, "slang counts");
        helper.assertTrue(FallbackReplies.sentiment("i'm sorry") > 0, "apologies count");
        helper.assertTrue(FallbackReplies.affectionDelta("i'll kill you") < FallbackReplies.affectionDelta("go away"), "threats are worse");
        helper.assertTrue(FallbackReplies.isFarewell("ok bye") && FallbackReplies.isFarewell("good night"), "goodbyes");
        helper.assertTrue(!FallbackReplies.isFarewell("hello"), "hello is not goodbye");
        helper.assertTrue(FallbackReplies.dying("honestly kms") && !FallbackReplies.dying("10 kms away"), "dying words, whole words only");
        helper.assertTrue(!FallbackReplies.isDistress("honestly kms") && FallbackReplies.isDistress("kms irl"), "game talk unless they say it's real");

        // Swearing at him: he never likes it, however it's spelled.
        for (String m : new String[] {"fuck you", "f*ck off", "fuuuck you", "stfu", "you're a piece of shit", "screw you slenderman", "go to hell"}) {
            helper.assertTrue(FallbackReplies.cussesAtHim(m), "'" + m + "' swears at him");
            helper.assertTrue(FallbackReplies.affectionDelta(m) <= -5, "'" + m + "' should hurt: " + FallbackReplies.affectionDelta(m));
        }
        for (String m : new String[] {"hello there", "i passed my exam", "the assassin class", "class is over", "my glass broke"}) {
            helper.assertTrue(!FallbackReplies.cusses(m), "'" + m + "' is not swearing");
        }
        helper.assertTrue(FallbackReplies.affectionDelta("i fucking love you") <= 0, "love with swearing doesn't count as kind");
        helper.assertTrue(FallbackReplies.affectionDelta("this fucking creeper blew up my house") == 0, "swearing about creepers isn't at him");

        java.util.UUID id = java.util.UUID.randomUUID();
        var ctx = new FallbackReplies.Context(id, "Alex", Him.Tier.WARY, com.faceless.ai.FacelessAI.Channel.CHAT,
                true, false, false, false, false, java.util.List.of("Steve"));
        // Saying the same thing twice: he notices, and it doesn't count twice.
        helper.assertTrue(FallbackReplies.respond("i love you", ctx, r).affectionDelta() > 0, "love counts once");
        helper.assertTrue(FallbackReplies.respond("i love you", ctx, r).affectionDelta() == 0, "repeating doesn't farm affection");
        helper.assertTrue(FallbackReplies.respond("fuck you", ctx, r).affectionDelta() < 0
                && FallbackReplies.respond("fuck you", ctx, r).affectionDelta() < 0, "swearing keeps counting when repeated");
        // Different neutral lines: four different answers.
        java.util.Set<String> answers = new java.util.HashSet<>();
        for (String m : new String[] {"the river is nice", "i built a wall", "it smells like pine", "the moon is out"}) {
            answers.add(FallbackReplies.respond(m, ctx, r).text());
        }
        helper.assertTrue(answers.size() == 4, "he shouldn't repeat himself: " + answers);
        // His name: only a remark about the name gets an answer about the name, and it doesn't repeat.
        String greeted = FallbackReplies.respond("hey slenderman how are you doing", ctx, r).text();
        helper.assertTrue(!greeted.contains("stor"), "using his name isn't a remark about it: " + greeted);
        java.util.List<String> named0 = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) named0.add(FallbackReplies.respond(i % 2 == 0 ? "slenderman?" : "slender man", ctx, r).text());
        helper.assertTrue(new java.util.HashSet<>(named0).size() == 5, "five different answers to his name: " + named0);
        // Friends by name.
        boolean named = false;
        for (int i = 0; i < 12 && !named; i++) named = FallbackReplies.respond("steve is nearby " + i, ctx, r).text().contains("steve");
        helper.assertTrue(named, "he should know your friend's name");

        // He asks a question, and understands your yes.
        var curious = new FallbackReplies.Context(id, "Alex", Him.Tier.FAVORITE, com.faceless.ai.FacelessAI.Channel.CHAT,
                false, false, false, false, false, java.util.List.of());
        boolean asked = false;
        for (int i = 0; i < 40 && !asked; i++) {
            FallbackReplies.respond("where are you " + i + "?", curious, r);
            asked = FallbackReplies.pendingQuestion(id).equals("COME");
        }
        helper.assertTrue(asked, "he should sometimes ask you to come to the trees");
        var yes = FallbackReplies.respond("yeah", curious, r);
        helper.assertTrue(yes.affectionDelta() == 1, "saying yes to coming should please him: " + yes);
        helper.assertTrue(FallbackReplies.pendingQuestion(id).equals("NONE"), "answered");

        // Signs stay short; letters are letters.
        var sign = new FallbackReplies.Context(null, "Alex", Him.Tier.WARY, com.faceless.ai.FacelessAI.Channel.SIGN,
                true, true, true, true, false, java.util.List.of());
        for (String m : new String[] {"hello", "i love you", "who are you?", "i'm scared", "nice suit", "why me", "i'm so tired"}) {
            String t = FallbackReplies.respond(m, sign, r).text();
            helper.assertTrue(t.length() <= 56, "sign reply too long: " + t);
        }
        var book = new FallbackReplies.Context(null, "Alex", Him.Tier.FAVORITE, com.faceless.ai.FacelessAI.Channel.BOOK,
                false, false, false, false, false, java.util.List.of());
        String letter = FallbackReplies.respond("dear you, i left you flowers", book, r).text();
        helper.assertTrue(letter.startsWith("alex,") && letter.contains("- the one in the trees"), "a proper letter: " + letter);
        FallbackReplies.forget(id);
        helper.succeed();
    }

    /** His hand-written replies: right mood, right affection, and distress always gets the gentle answer. */
    /**
     * His people get to you: up a step where a path meets grass in a corner, through a shut door, and up a ledge twice
     * their reach (they haul themselves up). A wall taller than that stops them.
     */
    @GameTest(template = "empty", batch = "proxychase", timeoutTicks = 400)
    public static void proxiesGetToYou(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos o = helper.absolutePos(new BlockPos(0, 30, 0));
        var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        var path = net.minecraft.world.level.block.Blocks.DIRT_PATH.defaultBlockState();
        var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var tuft = net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState();
        var door = net.minecraft.world.level.block.Blocks.OAK_DOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.EAST);
        // (the lanes go up, not along: everything stays in the test's own loaded chunks)
        final int STEP = 0, DOOR = 1, LEDGE = 2, WALL = 3, LANES = 4;
        for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) level.setChunkForced((o.getX() >> 4) + cx, (o.getZ() >> 4) + cz, true);
        java.util.List<com.faceless.entity.ProxyEntity> proxies = new java.util.ArrayList<>();
        java.util.List<ServerPlayer> players = new java.util.ArrayList<>();
        for (int n = 0; n < LANES; n++) {
            BlockPos l = o.offset(0, n * 10, 0);
            int high = n == STEP ? 1 : n == LEDGE ? 2 : n == WALL ? 3 : 0;
            for (int x = -1; x <= 12; x++) for (int z = 0; z < 5; z++) for (int y = 0; y <= 8; y++) {
                boolean edge = x == -1 || x == 12 || z == 0 || z == 4;
                var st = air;
                if (edge) st = dirt;
                else if (y == 0) st = z == 2 ? path : grass;
                else if (x >= 6 && y <= high) st = n == STEP ? (z == 1 ? path : y == 1 && z == 2 ? grass : dirt) : dirt;
                else if (n == STEP && x >= 6 && y == 2 && z != 1) st = z == 2 ? air : dirt; // a one-wide stair in the corner, by a wall
                else if (n == DOOR && x == 6 && y <= 4) st = z == 2 && y <= 2 ? air : dirt;
                level.setBlock(l.offset(x, y, z), st, 2);
            }
            if (n == DOOR) {
                level.setBlock(l.offset(6, 1, 2), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER), 2);
                level.setBlock(l.offset(6, 2, 2), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
            }
            for (int x = 0; x <= 5; x++) for (int z = 1; z <= 3; z += 2) if ((x + z) % 2 == 0) level.setBlock(l.offset(x, 1, z), tuft, 2);
            var proxy = com.faceless.entity.ProxyEntity.make(level, l.offset(1, 1, 2), null);
            level.addFreshEntity(proxy);
            ServerPlayer player = survivalPlayer(level, "Chased" + n, l.offset(n == STEP || n == DOOR ? 9 : 6, high + 1, n == STEP ? 1 : 2));
            if (n == LEDGE || n == WALL) player.teleportTo(level, l.getX() + 6.5, l.getY() + high + 1, l.getZ() + 2.5, 0f, 0f);
            proxy.setTarget(player);
            proxies.add(proxy);
            players.add(player);
        }
        // (they may be knocked back down again, or step off: what counts is that they got there, and how high they ever got)
        boolean[] reached = new boolean[LANES];
        double[] highest = new double[LANES];
        for (int t = 2; t < 300; t += 2) {
            final int at = t;
            helper.runAfterDelay(t, () -> {
                for (int n = 0; n < LANES; n++) {
                    var e = proxies.get(n);
                    var pl = players.get(n);
                    if (at % 20 == 0) pl.setHealth(20f);
                    if (e.distanceTo(pl) < 2.2 && Math.abs(e.getY() - pl.getY()) < 0.6) reached[n] = true;
                    highest[n] = Math.max(highest[n], e.getY() - o.getY() - n * 10);
                }
            });
        }
        helper.runAfterDelay(300, () -> {
            try {
                String[] what = {"up the corner step", "through the door", "up the ledge", "(not) up the wall"};
                for (int n = 0; n < LANES; n++) {
                    var e = proxies.get(n);
                    BlockPos l = o.offset(0, n * 10, 0);
                    String where = String.format("%s: at %.1f, %.2f, %.1f, %.1f from them, got as high as %.2f", what[n], e.getX() - l.getX(), e.getY() - l.getY(),
                            e.getZ() - l.getZ(), e.distanceTo(players.get(n)), highest[n]);
                    if (n == WALL) helper.assertTrue(!reached[n] && highest[n] < 2.7, where);
                    else helper.assertTrue(reached[n], where);
                }
            } finally {
                for (var pl : players) level.getServer().getPlayerList().remove(pl);
                for (var e : proxies) e.discard();
                for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) level.setChunkForced((o.getX() >> 4) + cx, (o.getZ() >> 4) + cz, false);
            }
            helper.succeed();
        });
    }

    /** With no AI key, a villager still answers what was asked, and never with a stock line that doesn't fit. */
    @GameTest(template = "empty")
    public static void villagersAnswerWhatYouAsked(GameTestHelper helper) {
        var r = net.minecraft.util.RandomSource.create(7);
        String[] asked = {"can i have your teeth", "Can I have your teeth?", "hey can i have your teeth", "give me your eyes", "i want blood",
                "what's your name", "who are you", "how are you", "what do you do", "can i have some bread", "just kidding", "where are you from",
                "do you like cats", "the moon is made of cheese", "what's in the woods", "hello", "good morning", "bye", "why", "ok",
                "will you marry me", "any news", "can you give me a hand"};
        for (int mood = 0; mood < 3; mood++) {
            String last = "";
            for (String q : asked) {
                for (int i = 0; i < 6; i++) {
                    String a = com.faceless.village.Villagers.smallTalk(q, mood, "Flint", "librarian", last, r);
                    helper.assertTrue(a != null && !a.isBlank() && !a.contains("{"), "an answer to \"" + q + "\"");
                    helper.assertTrue(!a.equals(last), "not the same line twice running (\"" + q + "\")");
                    helper.assertTrue(!a.contains("Fair enough") && !a.equals("Is that so?") && !a.equals("Well, I never."), "no stock line for \"" + q + "\": " + a);
                    if (q.toLowerCase(java.util.Locale.ROOT).contains("teeth")) helper.assertTrue(a.contains("teeth") || a.startsWith("No") || a.startsWith("Don't"), "teeth: " + a);
                    if (q.contains("name") || q.equals("who are you")) helper.assertTrue(a.contains("Flint"), "their name: " + a);
                    if (q.equals("can you give me a hand")) helper.assertTrue(!a.contains("My hand") && !a.contains("emeralds"), "an idiom, not a request for a hand: " + a);
                    if (q.equals("i want blood")) helper.assertTrue(a.contains("blood") || a.startsWith("No") || a.startsWith("Don't"), "blood: " + a);
                    last = a;
                }
            }
        }
        helper.assertTrue(com.faceless.village.Villagers.smallTalk("the moon is made of cheese", 0, "Flint", "librarian", "", r).matches(".*(mean|follow).*"),
                "they say so when they can't tell what you meant");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fallbackReplies(GameTestHelper helper) {
        net.minecraft.util.RandomSource r = net.minecraft.util.RandomSource.create(42);
        for (Him.Tier tier : Him.Tier.values()) {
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

        // Dying, or killing yourself, in the game: he stays in character, always.
        for (String msg : new String[] {"i want to die", "I think I'm going to KILL MYSELF", "gonna kill myself to get home", "kms lol"}) {
            helper.assertTrue(!FallbackReplies.isDistress(msg), "'" + msg + "' is game talk");
            for (Him.Tier tier : Him.Tier.values()) {
                String reply = FallbackReplies.reply(msg, tier, "Alex", r);
                helper.assertTrue(!reply.equals(FallbackReplies.GENTLE) && !reply.contains("helpline"), "'" + msg + "' at " + tier + " stays in character: " + reply);
            }
        }
        // The real person in distress (they say so, or it can only mean them): the gentle, out-of-character reply, every tier.
        for (String msg : new String[] {"i want to die irl", "I'm going to kill myself in real life", "i'm suicidal", "self-harm",
                "i want to die, not in the game, for real"}) {
            helper.assertTrue(FallbackReplies.isDistress(msg), "'" + msg + "' should count as distress");
            helper.assertTrue(FallbackReplies.affectionDelta(msg) == 0, "distress must not change affection");
            for (Him.Tier tier : Him.Tier.values()) {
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
        var pages = Him.splitPages(letter, 220);
        helper.assertTrue(pages.size() >= 3, "a long letter should take several pages");
        for (String page : pages) helper.assertTrue(page.length() <= 220, "letter page too long");
        helper.assertTrue(Him.splitPages("short", 220).size() == 1, "short letter is one page");

        helper.assertTrue(Correspondence.mentionsHim("hey Faceless are you out there"), "should notice his name");
        helper.assertTrue(Correspondence.mentionsHim("is someone there?"), "should notice 'is someone there'");
        helper.assertTrue(!Correspondence.mentionsHim("anyone have iron?"), "should ignore unrelated chat");

        helper.assertTrue(!Correspondence.isLetter(new ItemStack(Items.BOOK)), "a plain book is not a letter");
        helper.assertTrue(Correspondence.isLetter(new ItemStack(Items.WRITABLE_BOOK)), "book and quill is a letter");
        helper.assertTrue(Correspondence.bookText(new ItemStack(Items.WRITABLE_BOOK)).isEmpty(), "blank book has no text");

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

    /** A real sign near where they sleep is found and read, front and back. */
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


    /**
     * The fourth trip has no door (for those who aren't his already); on his tree means watching, and is undone; his
     * mask, once he binds it on, doesn't come off until it's undone.
     */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void endingsUndo(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        com.faceless.haunt.HauntData data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        data.escapes = 2;
        helper.assertTrue(!com.faceless.haunt.Endings.noDoor(data), "the third trip still has a door");
        data.escapes = 3;
        helper.assertTrue(com.faceless.haunt.Endings.noDoor(data), "the fourth doesn't");
        data.proxy = true;
        helper.assertTrue(!com.faceless.haunt.Endings.noDoor(data), "his proxies are his already");
        data.proxy = false;

        // On his tree (applied directly: in the game he's there first). Home: a field of their own, far off.
        ServerLevel level = helper.getLevel();
        BlockPos home = helper.absolutePos(new BlockPos(0, 0, 0)).offset(400, 30, 400); // (well away from every other test)
        for (BlockPos p : BlockPos.betweenClosed(home.offset(-30, 0, -30), home.offset(30, 0, 30))) {
            level.setChunkForced(p.getX() >> 4, p.getZ() >> 4, true);
        }
        for (BlockPos p : BlockPos.betweenClosed(home.offset(-30, -1, -30), home.offset(30, -1, 30))) {
            level.setBlock(p, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        }
        player.setRespawnPosition(net.minecraft.world.level.Level.OVERWORLD, home, 0f, true, false);
        // (once the field's chunks are loaded and its bodies can be found)
        helper.runAfterDelay(10, () -> {
            com.faceless.haunt.Endings.play(player, Ending.PUT_ON_TREE);
            // (test players always say they aren't spectating: ask the game mode itself)
            helper.assertTrue(data.ending == Ending.PUT_ON_TREE
                    && player.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.SPECTATOR, "on his tree, watching");
            var onTree = data.treeBody == null ? null : player.getServer().overworld().getEntity(data.treeBody);
            helper.assertTrue(onTree instanceof com.faceless.entity.CorpseEntity b && b.lie() == com.faceless.entity.CorpseEntity.Lie.IMPALED
                    && b.anchor() != null && com.faceless.world.SpindlyTree.part(player.getServer().overworld().getBlockState(b.anchor())),
                    "run through on one of his spindly trees: " + data.treeBody + " " + onTree
                            + (onTree instanceof com.faceless.entity.CorpseEntity c ? " " + c.lie() + " " + c.anchor() + " "
                            + (c.anchor() == null ? "" : player.getServer().overworld().getBlockState(c.anchor())) : "")
                            + " home " + com.faceless.haunt.PageManager.home(player));
            helper.assertTrue(!com.faceless.haunt.Endings.noDoor(data), "it's over: no more trips");
            helper.assertTrue(com.faceless.haunt.Endings.undo(player), "undo should work");
            helper.assertTrue(!(onTree != null && onTree.isAlive()), "their body's gone from it");
            helper.assertTrue(player.gameMode.getGameModeForPlayer() == net.minecraft.world.level.GameType.SURVIVAL, "back in survival");
            helper.assertTrue(data.ending == Ending.NONE && data.escapes < 3, "and one more ordinary trip before the last");

            // Becoming his: his mask, bound on, and his work.
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            com.faceless.haunt.Endings.play(player, Ending.BECOMING_HIS);
            ItemStack head = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
            helper.assertTrue(head.is(com.faceless.registry.ModItems.MASK.get()), "his mask on their face");
            helper.assertTrue(net.minecraft.world.item.enchantment.EnchantmentHelper.has(head,
                    net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE), "and it doesn't come off");
            helper.assertTrue(player.getInventory().countItem(Items.IRON_HELMET) == 1, "their helmet went in their pack");
            helper.assertTrue(data.proxy, "they work for him now");
            helper.assertTrue(com.faceless.haunt.Endings.undo(player), "undo should work");
            helper.assertTrue(!data.proxy && !net.minecraft.world.item.enchantment.EnchantmentHelper.has(
                    player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD),
                    net.minecraft.world.item.enchantment.EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE), "free of it");
            helper.assertTrue(!com.faceless.haunt.Endings.undo(player), "nothing left to undo");
            helper.succeed();
        });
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
        sounds.put("footstep", com.faceless.registry.ModSounds.FOOTSTEP);
        sounds.put("twig", com.faceless.registry.ModSounds.TWIG);
        sounds.put("music.ambient", com.faceless.registry.ModSounds.AMBIENT_MUSIC);
        sounds.put("music.dead_forest", com.faceless.registry.ModSounds.FOREST_MUSIC);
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
        // His footsteps: more often the closer he is.
        int far = com.faceless.haunt.DeadForest.walkInterval(40), near = com.faceless.haunt.DeadForest.walkInterval(8);
        helper.assertTrue(near < far, "he should walk more often when close (" + near + " vs " + far + ")");
        helper.assertTrue(near >= 60 && far <= 220, "walk timing out of range: " + near + " / " + far);
        // Sending the teleport sound to a player works (it plays wherever he moved to).
        ServerPlayer player = mock(helper);
        com.faceless.haunt.HauntManager.teleportSound(player, player.position().add(20, 0, 0));
        com.faceless.haunt.Him.musicBox(player, player.position().add(30, 0, 0));
        com.faceless.haunt.Him.whisper(player, "test");
        helper.succeed();
    }


    /** Proxy camps: their crates hold notes; their captive won't leave while proxies are about, then thanks you. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void proxyCampCaptiveAndNotes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var table = level.getServer().reloadableRegistries().getLootTable(com.faceless.world.ProxyCampFeature.LOOT);
        var params = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, helper.absoluteVec(net.minecraft.world.phys.Vec3.ZERO))
                .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
        boolean note = false;
        for (int i = 0; i < 60 && !note; i++) {
            for (var st : table.getRandomItems(params)) {
                var pages = st.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
                if (st.is(net.minecraft.world.item.Items.WRITTEN_BOOK) && pages != null && !pages.pages().isEmpty()) note = true;
            }
        }
        helper.assertTrue(note, "the crates should hold a note now and then");

        // a whole camp, on open flat ground well away from the test
        BlockPos campAt = helper.absolutePos(new BlockPos(0, 1, 0)).offset(0, 0, 60);
        for (BlockPos q : BlockPos.betweenClosed(campAt.offset(-14, -1, -14), campAt.offset(14, -1, 14))) level.setBlock(q, net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        for (BlockPos q : BlockPos.betweenClosed(campAt.offset(-14, 0, -14), campAt.offset(14, 12, 14))) level.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        boolean built = false;
        for (int i = 0; i < 10 && !built; i++) built = com.faceless.world.ProxyCampFeature.build(level, campAt, level.getRandom());
        helper.assertTrue(built, "a camp should build on flat ground: " + com.faceless.world.ProxyCampFeature.why);
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(campAt).inflate(16),
                e -> e instanceof com.faceless.entity.ProxyEntity || e instanceof net.minecraft.world.entity.npc.Villager)) e.discard();

        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        var v = com.faceless.village.Captives.make(level, at);
        level.addFreshEntity(v);
        var proxy = com.faceless.entity.ProxyEntity.make(level, at.east(3), at);
        level.addFreshEntity(proxy);
        ServerPlayer player = mock(helper);
        player.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5);
        var ev = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(player, net.minecraft.world.InteractionHand.MAIN_HAND, v);
        com.faceless.village.Captives.onInteract(ev);
        helper.assertTrue(com.faceless.village.Captives.is(v) && v.isNoAi(), "not while a proxy is about");
        proxy.discard();
        com.faceless.village.Captives.onInteract(ev);
        helper.assertTrue(!com.faceless.village.Captives.is(v) && !v.isNoAi(), "freed once they're gone");
        helper.assertTrue(player.getInventory().contains(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD)), "and they give what they have");
        helper.succeed();
    }

    /**
     * His people come for anyone who isn't his, by day, unhurt, untouched. His own they leave be; a proxy who hits one
     * has them all on him (until it's settled); his favorite who hits one gets an apology and nothing else.
     */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void proxiesComeForAnyoneNotHis(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = survivalPlayer(level, "Stranger", at);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        var proxy = com.faceless.entity.ProxyEntity.make(level, at.east(2), null);
        var friend = com.faceless.entity.ProxyEntity.make(level, at.east(3), null);
        level.addFreshEntity(proxy);
        level.addFreshEntity(friend);
        try {
            helper.assertTrue(player.getHealth() >= player.getMaxHealth(), "unhurt");
            helper.assertTrue(proxy.wants(player) && proxy.canAttack(player), "a stranger who never touched them: they come anyway");

            data.proxy = true;
            helper.assertTrue(!proxy.wants(player) && !proxy.canAttack(player), "one of his own is left alone");
            helper.assertTrue(proxy.hurt(level.damageSources().playerAttack(player), 1f), "the blow lands");
            helper.assertTrue(proxy.wants(player) && proxy.canAttack(player), "a proxy who hits one is fair game");
            helper.assertTrue(friend.wants(player) && friend.getTarget() == player, "and the one stood next to it has seen");
            helper.assertTrue(!proxy.sorry(), "nobody says sorry to a proxy");
            com.faceless.entity.ProxyEntity.forgive(player);
            friend.setTarget(null);
            helper.assertTrue(!proxy.wants(player), "settled: left alone again");

            data.missionsDone = com.faceless.haunt.Favorite.JOBS;
            proxy.invulnerableTime = 0;
            helper.assertTrue(proxy.hurt(level.damageSources().playerAttack(player), 1f), "his favorite's blow lands too");
            helper.assertTrue(proxy.sorry(), "and they say sorry for it");
            helper.assertTrue(!proxy.wants(player) && !proxy.canAttack(player) && proxy.getTarget() == null, "and don't lift a hand");
            helper.assertTrue(!friend.wants(player) && friend.getTarget() == null, "nor does the other");
        } finally {
            com.faceless.entity.ProxyEntity.forgive(player);
            proxy.discard();
            friend.discard();
            level.getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /**
     * One of the named ones sent along on a job: they're yours to work with (they go for nobody of his, take two careless
     * knocks and no more), what they kill counts as your work, they take on what you're fighting, they're the same one there
     * always was, and they go home when it's over.
     */
    @GameTest(template = "empty", batch = "partners", timeoutTicks = 200)
    public static void partnerOnAJob(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        com.faceless.haunt.NamedProxies.reset(server);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) level.setChunkForced((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz, true); // (or it can stop dead)
        ServerPlayer player = survivalPlayer(level, "Worker", at), friend = survivalPlayer(level, "Friend", at.east());
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        var who = com.faceless.entity.NamedProxy.MASKY;
        for (var n : com.faceless.entity.NamedProxy.values()) helper.assertTrue(com.faceless.haunt.Partners.hasWords(n), n.name + " has something to say");
        data.proxy = true;
        long now = server.overworld().getGameTime();
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS);
        data.missionGoal = 6;
        data.missionsDone = 1;
        data.partner = 0;
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(com.faceless.registry.ModItems.HOOD.get()));
        helper.assertTrue(com.faceless.haunt.Partners.send(player, data, who) == who && com.faceless.haunt.Partners.with(data) == who, "he's sent");
        helper.assertTrue(com.faceless.haunt.Partners.promised(server, who), "and promised to nobody else");
        helper.assertTrue(com.faceless.haunt.Proxy.journalText(data, now).contains("Going with you: Masky"), "it's in the journal");
        var e = com.faceless.haunt.NamedProxies.spawn(level, who, at.east(3), null, null);
        e.named().goWith(player);
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        var zombie = net.minecraft.world.entity.EntityType.HUSK.create(level);
        Runnable tidy = () -> {
            com.faceless.haunt.NamedProxies.reset(server);
            com.faceless.entity.ProxyEntity.forgive(player);
            villager.discard();
            zombie.discard();
            server.getPlayerList().remove(player);
            server.getPlayerList().remove(friend);
            for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) level.setChunkForced((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz, false);
        };
        try {
            helper.assertTrue(!e.wants(friend) && !e.wants(player) && !e.canAttack(player), "he goes for nobody who hasn't asked for it");

            // saved and brought back: still on the job with you
            var tag = new net.minecraft.nbt.CompoundTag();
            e.saveWithoutId(tag);
            var copy = com.faceless.registry.ModEntities.PROXY.get().create(level);
            copy.load(tag);
            helper.assertTrue(copy.named() != null && copy.named().with(player), "who he's with is kept");
            copy.discard();
            var again = new com.faceless.haunt.HauntData();
            again.deserializeNBT(level.registryAccess(), data.serializeNBT(level.registryAccess()));
            helper.assertTrue(again.partner == who.id, "and so is who you're with");

            // one he kills is one done
            villager.moveTo(at.getX() + 3.5, at.getY(), at.getZ() + 1.5, 0f, 0f);
            level.addFreshEntity(villager);
            com.faceless.village.Villagers.soul(villager).kind = com.faceless.village.VillagerSoul.ORDINARY;
            int before = data.missionProgress;
            villager.hurt(level.damageSources().mobAttack(e), 1000f);
            helper.assertTrue(!villager.isAlive() && data.missionProgress == before + 1 && data.partnerHelped == 1, "his work counts as yours: " + data.missionProgress);

            // what's got its hands on you, he takes on
            zombie.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + 3.5, 0f, 0f);
            zombie.setNoAi(true);
            level.addFreshEntity(zombie);
            player.setLastHurtByMob(zombie);
            helper.assertTrue(com.faceless.haunt.Partners.fight(player, e) == zombie, "he's seen who hit you");
        } catch (RuntimeException ex) {
            tidy.run();
            throw ex;
        }
        helper.runAfterDelay(60, () -> {
            try {
                helper.assertTrue(!zombie.isAlive() || zombie.getHealth() < zombie.getMaxHealth(), "and dealt with it: " + zombie.getHealth());
                zombie.discard();
                e.setTarget(null);

                // twice you can knock into him; not three times
                float whole = e.getHealth();
                helper.assertTrue(!e.hurt(level.damageSources().playerAttack(player), 5f) && e.getHealth() == whole && e.named().with(player), "once");
            } catch (RuntimeException ex) {
                tidy.run();
                throw ex;
            }
        });
        helper.runAfterDelay(80, () -> {
            try {
                helper.assertTrue(!e.hurt(level.damageSources().playerAttack(player), 5f) && e.named().with(player), "twice");
            } catch (RuntimeException ex) {
                tidy.run();
                throw ex;
            }
        });
        helper.runAfterDelay(100, () -> {
            try {
                e.invulnerableTime = 0;
                helper.assertTrue(e.hurt(level.damageSources().playerAttack(player), 5f) && !e.named().with(player), "three times and he's done with you");
                helper.assertTrue(e.canAttack(player) && e.wants(player) && data.partner == 0, "and comes for you");
                e.setTarget(player);
                helper.assertTrue(e.getTarget() == player, "mask or no mask");
                com.faceless.entity.ProxyEntity.forgive(player);
                e.setTarget(null);

                // back on it; and when the job's done, he goes, with nothing on his mind
                com.faceless.haunt.NamedProxies.clear(server, who);
                helper.assertTrue(com.faceless.haunt.Partners.send(player, data, who) == who, "sent again");
                var back = com.faceless.haunt.NamedProxies.spawn(level, who, at.east(3), null, null);
                back.named().goWith(player);
                com.faceless.haunt.Proxy.progress(player, data, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS, 50);
                helper.assertTrue(data.missionType.isEmpty() && data.partner == 0 && !back.named().with(player), "the job's done, and so is he");
                helper.assertTrue(!back.wants(friend), "going home, he leaves people be");

                // killed on a job: dead like any other
                data.missionType = "KILL_VILLAGERS";
                com.faceless.haunt.NamedProxies.clear(server, who);
                com.faceless.haunt.Partners.send(player, data, who);
                var last = com.faceless.haunt.NamedProxies.spawn(level, who, at.east(3), null, null);
                last.named().goWith(player);
                last.hurt(level.damageSources().playerAttack(friend), 10000f);
                helper.assertTrue(!last.isAlive() && data.partner == 0, "he can die of it");
                helper.assertTrue(com.faceless.haunt.Partners.send(player, data, who) == null, "and then there's no sending him");
                var other = com.faceless.haunt.Partners.send(player, data, null);
                helper.assertTrue(other != null && other != who, "someone else, then");
            } finally {
                tidy.run();
                for (var i : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(8))) i.discard();
                for (var x : level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new net.minecraft.world.phys.AABB(at).inflate(8))) x.discard();
            }
            helper.succeed();
        });
    }

    /** He plans a few moves ahead, watches what you really do, learns from it, and tries something else. */
    @GameTest(template = "empty", batch = "hismind", timeoutTicks = 200)
    public static void heThinksAhead(GameTestHelper helper) {
        String wrong = com.faceless.haunt.HisMindTests.thinking();
        helper.assertTrue(wrong == null, String.valueOf(wrong));
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        // (whoever other tests have left standing about near here would be company)
        for (ServerPlayer o : java.util.List.copyOf(level.players())) if (o.distanceToSqr(at.getCenter()) < 80 * 80) level.getServer().getPlayerList().remove(o);
        ServerPlayer player = survivalPlayer(level, "Planned", at);
        try {
            wrong = com.faceless.haunt.HisMindTests.plans(player, at);
            if (wrong == null) wrong = com.faceless.haunt.HisMindTests.blocks(player, at);
        } finally {
            player.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(net.minecraft.network.chat.Component.literal("done")));
        }
        helper.assertTrue(wrong == null, String.valueOf(wrong));
        helper.succeed();
    }

    /** The houses the named ones live in: written down in full, built into open air only, everywhere in them can be got to; and who's in, what they notice, and being caught. */
    @GameTest(template = "empty", batch = "homes", timeoutTicks = 400)
    public static void theyHaveHomes(GameTestHelper helper) {
        String wrong = com.faceless.haunt.HomesTests.written();
        helper.assertTrue(wrong == null, String.valueOf(wrong));
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2)).above(60);
        wrong = com.faceless.haunt.HomesTests.built(level, at);
        helper.assertTrue(wrong == null, String.valueOf(wrong));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "homelife", timeoutTicks = 400)
    public static void theyLiveInThem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2)).above(60);
        ServerPlayer player = survivalPlayer(level, "Watcher", at);
        java.util.function.Consumer<Boolean> hold = on -> {
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
        };
        hold.accept(true);
        helper.runAfterDelay(30, () -> { // (once the world round them's going)
            String wrong;
            try {
                wrong = com.faceless.haunt.HomesTests.life(player, at);
            } finally {
                hold.accept(false);
                level.getServer().getPlayerList().remove(player);
            }
            helper.assertTrue(wrong == null, String.valueOf(wrong));
            helper.succeed();
        });
    }

    /** The rooms his people would keep somebody in: a door, room to stand, somewhere for their things, and no other way out. */
    @GameTest(template = "empty", batch = "cells", timeoutTicks = 400)
    public static void theBackRoomsAreShut(GameTestHelper helper) {
        String wrong = com.faceless.haunt.CapturedTests.rooms(helper.getLevel(), helper.absolutePos(new BlockPos(2, 1, 2)).above(60));
        helper.assertTrue(wrong == null, String.valueOf(wrong));
        helper.succeed();
    }

    /** Taken alive: knocked out, locked up, and all the ways it can go from there. */
    @GameTest(template = "empty", batch = "captured", timeoutTicks = 400)
    public static void theyTakeYouAlive(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2)).above(60);
        ServerPlayer player = survivalPlayer(level, "Taken", at);
        java.util.function.Consumer<Boolean> hold = on -> {
            for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) level.setChunkForced((at.getX() >> 4) + x, (at.getZ() >> 4) + z, on);
        };
        hold.accept(true);
        helper.runAfterDelay(60, () -> {
            String wrong;
            try {
                wrong = com.faceless.haunt.CapturedTests.taken(player, at);
            } finally {
                hold.accept(false);
                level.getServer().getPlayerList().remove(player);
            }
            helper.assertTrue(wrong == null, String.valueOf(wrong));
            helper.succeed();
        });
    }

    /** Somebody with his sickness, in a village; and among the named ones. */
    @GameTest(template = "empty", batch = "unwell", timeoutTicks = 500)
    public static void peopleNoticeYoureSick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = survivalPlayer(level, "Unwell", at);
        helper.runAfterDelay(30, () -> {
            String wrong;
            try {
                player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
                wrong = com.faceless.village.UnwellTests.village(player, at);
                if (wrong == null) wrong = com.faceless.haunt.CapturedTests.caring(player, at);
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
            helper.assertTrue(wrong == null, String.valueOf(wrong));
            helper.succeed();
        });
    }

    /** The named ones have minds of their own: everyone's written down in full, and you can talk to them. */
    @GameTest(template = "empty", batch = "namedtalk", timeoutTicks = 500)
    public static void namedOnesTalk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        String wrong = com.faceless.ai.NamedMindTests.check(level.getRandom());
        helper.assertTrue(wrong == null, String.valueOf(wrong));

        com.faceless.haunt.NamedProxies.reset(server);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) level.setChunkForced((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz, true);
        ServerPlayer player = survivalPlayer(level, "Talker", at);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        data.proxy = true;
        data.missionsDone = 1;
        long now = server.overworld().getGameTime();
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS);
        data.partner = com.faceless.entity.NamedProxy.TOBY.id;
        data.conversationUntil = 0;
        var toby = com.faceless.haunt.NamedProxies.spawn(level, com.faceless.entity.NamedProxy.TOBY, at.east(4), null, null);
        toby.named().goWith(player);
        var masky = com.faceless.haunt.NamedProxies.spawn(level, com.faceless.entity.NamedProxy.MASKY, at.east(7), null, null);
        masky.setNoAi(true);
        helper.runAfterDelay(50, () -> {
            data.conversationUntil = 0; // (he's just told them what to do)
            try {
                var nearest = com.faceless.haunt.NamedTalk.heardBy(player, "is it always this cold?");
                helper.assertTrue(nearest == toby, "on your own with them, the nearest answers, not " + (nearest == null ? "nobody" : nearest.who()) + "; toby " + toby.distanceTo(player)
                        + " off, " + (toby.isAlive() ? "there" : "gone") + ", loaded: " + level.isPositionEntityTicking(toby.blockPosition()));
                helper.assertTrue(com.faceless.haunt.NamedTalk.heardBy(player, "masky, are you coming?") == masky, "or the one you name");
                helper.assertTrue(com.faceless.haunt.NamedTalk.heardBy(player, "slenderman, are you there") == null, "but not when it's him you're calling");
                com.faceless.haunt.Correspondence.openConversation(player, data, server.overworld().getGameTime() + 1);
                helper.assertTrue(com.faceless.haunt.NamedTalk.heardBy(player, "yes. i'll do it.") == null, "nor when he's just spoken to you");
                helper.assertTrue(com.faceless.haunt.NamedTalk.heardBy(player, "toby what do i say") == toby, "unless you name them");
                data.conversationUntil = 0;
                ServerPlayer friend = survivalPlayer(level, "Bystander", at.west());
                com.faceless.haunt.NamedTalk.forget(player.getUUID()); // (he'd said hello: they were talking)
                helper.assertTrue(com.faceless.haunt.NamedTalk.heardBy(player, "nice house") == null, "with a friend there, it could be the friend you mean");
                com.faceless.haunt.NamedTalk.greet(player, toby);
                helper.assertTrue(com.faceless.haunt.NamedTalk.heardBy(player, "nice house") == toby, "but you'd started talking to this one");
                helper.assertTrue(com.faceless.haunt.NamedTalk.heardBy(player, "what do you think of masky?") == toby, "who's being asked about the other");
                helper.assertTrue(com.faceless.haunt.NamedTalk.heardBy(player, "masky, come here") == masky, "and names still count");
                server.getPlayerList().remove(friend);
            } catch (RuntimeException e) {
                server.getPlayerList().remove(player);
                com.faceless.haunt.NamedProxies.reset(server);
                throw e;
            }
        });
        String[] say = {"wait here", "i like foxes", "you're an idiot"};
        for (int i = 0; i < say.length; i++) {
            String line = say[i];
            helper.runAfterDelay(80L * i + 90, () -> com.faceless.haunt.NamedTalk.hear(player, toby, line));
        }
        helper.runAfterDelay(80L * say.length + 90, () -> {
            var toldHim = com.faceless.haunt.NamedTalk.facts(player, com.faceless.entity.NamedProxy.TOBY);
            boolean waits = toby.named().waiting(), saved = com.faceless.haunt.NamedTalk.survivesSaving(server, player, com.faceless.entity.NamedProxy.TOBY);
            for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) level.setChunkForced((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz, false);
            int regard = com.faceless.haunt.NamedTalk.regard(player, com.faceless.entity.NamedProxy.TOBY), other = com.faceless.haunt.NamedTalk.regard(player, com.faceless.entity.NamedProxy.MASKY);
            server.getPlayerList().remove(player);
            com.faceless.haunt.NamedProxies.reset(server);
            helper.assertTrue(waits, "told to wait, he waits");
            helper.assertTrue(toldHim.contains("they like foxes"), "he remembers what you like: " + toldHim);
            helper.assertTrue(regard < 0 && other == 0, "and what you called him; nobody else holds it against you: " + regard + ", " + other);
            helper.assertTrue(saved, "and it's kept with the world");
            helper.succeed();
        });
    }

    /** Talked out of it, come round to you, hurt by you, and arguing over you: what the named ones come to feel. */
    @GameTest(template = "empty", batch = "bonds", timeoutTicks = 1500)
    public static void namedOnesCare(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        com.faceless.haunt.NamedProxies.reset(server);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        // (only the ones nobody else is holding on to: the next test stands in the same place)
        var forced = new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) {
            var ch = new net.minecraft.world.level.ChunkPos((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz);
            if (level.setChunkForced(ch.x, ch.z, true)) forced.add(ch);
        }
        ServerPlayer player = survivalPlayer(level, "Sweettalker", at);
        player.setInvulnerable(true);
        String wrong = com.faceless.haunt.BondTests.check(player);
        com.faceless.haunt.Bonds.forgetAll(player);
        var nathan = com.faceless.haunt.NamedProxies.spawn(level, com.faceless.entity.NamedProxy.NATHAN, at.east(4), null, player);
        Runnable done = () -> {
            for (var ch : forced) level.setChunkForced(ch.x, ch.z, false);
            server.getPlayerList().remove(player);
            com.faceless.haunt.NamedProxies.reset(server);
        };
        java.util.function.BiConsumer<Boolean, String> must = (ok, what) -> {
            if (!ok) done.run();
            helper.assertTrue(ok, what);
        };
        must.accept(wrong == null, String.valueOf(wrong));
        String rows = com.faceless.haunt.BondTests.rows();
        must.accept(rows == null, String.valueOf(rows));
        helper.runAfterDelay(50, () -> {
            nathan.setTarget(player);
            must.accept(nathan.getTarget() == player, "he's come to kill them");
            com.faceless.haunt.NamedTalk.speaking(player, true);
            must.accept(com.faceless.haunt.BondTests.holding(nathan), "he waits while they're typing");
            nathan.named().hesitate(0);
            com.faceless.haunt.NamedTalk.speaking(player, true);
            nathan.named().hesitate(0);
            com.faceless.haunt.NamedTalk.speaking(player, true);
            must.accept(!com.faceless.haunt.BondTests.holding(nathan), "but not for ever");
            com.faceless.haunt.NamedTalk.hear(player, nathan, "i'm sorry about your sister crystal, nathan");
            must.accept(com.faceless.haunt.BondTests.holding(nathan), "spoken to, he stops to hear it");
        });
        helper.runAfterDelay(150, () -> {
            must.accept(!com.faceless.haunt.Bonds.holds(player, com.faceless.entity.NamedProxy.NATHAN), "once isn't enough");
            if (nathan.getTarget() == null) nathan.setTarget(player);
            com.faceless.haunt.NamedTalk.hear(player, nathan, "you're somebody. you remember your brother, don't you?");
        });
        helper.runAfterDelay(300, () -> {
            must.accept(com.faceless.haunt.Bonds.holds(player, com.faceless.entity.NamedProxy.NATHAN), "but he lets them go in the end: " + com.faceless.haunt.Bonds.describe(player));
            must.accept(nathan.isRemoved() || nathan.getTarget() == null && !nathan.canAttack(player) && nathan.named().tame(), "and goes home");
            // one that loves them, and one that's come to kill them
            com.faceless.haunt.NamedProxies.reset(server);
            com.faceless.haunt.Bonds.set(player, com.faceless.entity.NamedProxy.ANN, 80);
        });
        var two = new com.faceless.entity.ProxyEntity[2];
        helper.runAfterDelay(305, () -> {
            two[0] = com.faceless.haunt.NamedProxies.spawn(level, com.faceless.entity.NamedProxy.ANN, at.east(3), null, null);
            two[0].named().visit(player, 4000, com.faceless.entity.Named.Why.VISIT);
            two[1] = com.faceless.haunt.NamedProxies.spawn(level, com.faceless.entity.NamedProxy.JEFF, at.east(6), null, player);
        });
        helper.runAfterDelay(340, () -> {
            must.accept(two[0].named().company() == com.faceless.entity.Named.Why.VISIT && !two[0].canAttack(player), "she's come to see them");
            two[1].setTarget(player);
            com.faceless.haunt.Scenes.argue(player, two[0], two[1], false);
            must.accept(two[0].named().parleying() && two[1].named().parleying(), "they turn to each other");
        });
        helper.runAfterDelay(700, () -> {
            boolean fought = two[1].getLastHurtByMob() == two[0] || two[0].getLastHurtByMob() == two[1];
            must.accept(fought, "neither gives way: they fight over them");
            must.accept(com.faceless.haunt.NamedProxies.get(server).state(com.faceless.entity.NamedProxy.ANN) != com.faceless.haunt.NamedProxies.DEAD
                    && com.faceless.haunt.NamedProxies.get(server).state(com.faceless.entity.NamedProxy.JEFF) != com.faceless.haunt.NamedProxies.DEAD, "and don't kill each other");
            // two with no quarrel over anybody, and one of them's lost its mind
            com.faceless.haunt.NamedProxies.reset(server);
            must.accept(!com.faceless.haunt.BondTests.stop(player, "stop!"), "nobody's fighting: that's said to nobody");
            must.accept(com.faceless.haunt.NamedProxies.quarrel(player, com.faceless.entity.NamedProxy.JEFF, com.faceless.entity.NamedProxy.LAUGHING_JACK, at.east(4)), "two of them");
        });
        var fought = new boolean[1];
        helper.onEachTick(() -> {
            if (helper.getTick() < 705 || fought[0]) return;
            var jeff = com.faceless.haunt.NamedProxies.find(server, com.faceless.entity.NamedProxy.JEFF);
            var jack = com.faceless.haunt.NamedProxies.find(server, com.faceless.entity.NamedProxy.LAUGHING_JACK);
            fought[0] = jeff != null && jack != null && jeff.getTarget() == jack && jack.getTarget() == jeff && com.faceless.haunt.BondTests.stop(player, "stop it, both of you!");
        });
        helper.runAfterDelay(1300, () -> {
            must.accept(fought[0], "and they came to blows, with nobody's life at stake");
            done.run();
            helper.succeed();
        });
    }

    /** Asked to do things, they do them: bread out of a chest, sitting down, standing guard, walking at your side; and not something plainly stupid. */
    @GameTest(template = "empty", batch = "errands", timeoutTicks = 1500)
    public static void namedOnesDoThings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        com.faceless.haunt.NamedProxies.reset(server);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        var forced = new java.util.ArrayList<net.minecraft.world.level.ChunkPos>();
        for (int cx = -1; cx <= 2; cx++) for (int cz = -1; cz <= 1; cz++) {
            var ch = new net.minecraft.world.level.ChunkPos((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz);
            if (level.setChunkForced(ch.x, ch.z, true)) forced.add(ch);
        }
        ServerPlayer player = survivalPlayer(level, "Asker", at);
        player.setInvulnerable(true);
        // (only the ones that weren't in the way)
        BlockPos box = at.offset(5, 0, 3);
        level.setBlock(box, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
        ((net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(box)).setItem(4, new ItemStack(net.minecraft.world.item.Items.BREAD, 3));
        var mobs = new java.util.ArrayList<net.minecraft.world.entity.Entity>();
        Runnable done = () -> {
            for (var m : mobs) m.discard();
            for (var i : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(40))) i.discard();
            if (level.getBlockEntity(box) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c) c.clearContent();
            level.removeBlock(box, false);
            for (var ch : forced) level.setChunkForced(ch.x, ch.z, false);
            server.getPlayerList().remove(player);
            com.faceless.haunt.NamedProxies.reset(server);
        };
        java.util.function.BiConsumer<Boolean, String> must = (ok, what) -> {
            if (!ok) done.run();
            helper.assertTrue(ok, what);
        };
        var toby = com.faceless.haunt.NamedProxies.spawn(level, com.faceless.entity.NamedProxy.TOBY, at.east(3), null, null);
        toby.named().hangAbout(player, 4000);
        helper.runAfterDelay(50, () -> com.faceless.haunt.NamedTalk.hear(player, toby, "can you get me some bread please"));
        var got = new boolean[1];
        helper.onEachTick(() -> {
            if (got[0] || helper.getTick() > 420) return;
            for (var i : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(6), i -> i.getItem().is(net.minecraft.world.item.Items.BREAD))) got[0] = true;
            got[0] |= player.getInventory().countItem(net.minecraft.world.item.Items.BREAD) > 0;
        });
        helper.runAfterDelay(420, () -> {
            must.accept(got[0], "the bread's fetched out of the chest: he's " + toby.named().doing() + ", carrying " + toby.named().pockets() + ", " + toby.distanceTo(player) + " off");
            must.accept(((net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(box)).isEmpty(), "and it isn't in the chest as well");
            com.faceless.haunt.NamedTalk.hear(player, toby, "sit down with me");
        });
        helper.runAfterDelay(500, () -> {
            must.accept(toby.doing() == com.faceless.entity.ProxyEntity.SITTING, "he sits when he's asked to");
            // off they go: he gets up and comes along
            com.faceless.haunt.NamedTalk.hear(player, toby, "come on, let's go");
        });
        for (int i = 0; i < 60; i++) {
            int n = i;
            helper.runAfterDelay(580 + i, () -> player.teleportTo(at.getX() + 0.5 + n * 0.2, at.getY(), at.getZ() + 0.5));
        }
        helper.runAfterDelay(660, () -> {
            double d = toby.distanceTo(player);
            must.accept(toby.doing() == com.faceless.entity.ProxyEntity.NOTHING && d < 6.5 && d > 0.8, "and walks with them: " + d + " off, " + toby.doing());
            com.faceless.haunt.NamedTalk.hear(player, toby, "guard this place");
        });
        helper.runAfterDelay(740, () -> {
            must.accept(toby.named().waiting(), "he stays to guard it");
            var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
            zombie.setNoAi(true);
            zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
            zombie.moveTo(toby.getX() + 5, toby.getY(), toby.getZ());
            level.addFreshEntity(zombie);
            mobs.add(zombie);
        });
        helper.runAfterDelay(940, () -> {
            must.accept(!mobs.get(0).isAlive(), "and nothing gets past him");
            var creeper = net.minecraft.world.entity.EntityType.CREEPER.create(level);
            creeper.setNoAi(true);
            creeper.moveTo(player.getX() + 3, player.getY(), player.getZ());
            level.addFreshEntity(creeper);
            mobs.add(creeper);
            com.faceless.haunt.NamedTalk.hear(player, toby, "follow me");
            toby.named().waitHere(false);
            com.faceless.haunt.NamedTalk.hear(player, toby, "kill the creeper");
        });
        helper.runAfterDelay(1000, () -> {
            must.accept(toby.getTarget() != mobs.get(1), "but he won't set off a creeper with them stood next to it");
            done.run();
            helper.succeed();
        });
    }

    /**
     * A partner's share of the work: his mark on a tree, a page, a sign, a thing out of a chest, the makings of a circle, a
     * villager; half of it and no more, only while you're dressed for it, and never put where there's anything but air.
     */
    @GameTest(template = "empty", batch = "partnerwork", timeoutTicks = 60)
    public static void partnerDoesHisShare(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        com.faceless.haunt.NamedProxies.reset(server);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = survivalPlayer(level, "Worker", at);
        player.setRespawnPosition(level.dimension(), at, 0f, true, false);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        data.proxy = true;
        data.missionsDone = 1;
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(com.faceless.registry.ModItems.HOOD.get()));
        var who = com.faceless.entity.NamedProxy.HOODIE;
        long now = server.overworld().getGameTime();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var tuft = net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState();
        BlockPos his = at.east(2), log = at.offset(2, 1, 2);
        var zone = new net.minecraft.world.phys.AABB(at).inflate(5);
        java.util.function.Function<net.minecraft.world.level.block.Block, Integer> count = b -> (int) BlockPos.betweenClosedStream(at.offset(-4, -1, -4), at.offset(6, 4, 6))
                .filter(q -> level.getBlockState(q).is(b)).count();
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        try {
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(5, 3, 5))) level.setBlock(q, air, 3);
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(5, -1, 5))) level.setBlock(q, net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 3);
            var e = com.faceless.haunt.NamedProxies.spawn(level, who, his, null, null);
            e.named().goWith(player);
            java.util.function.BiConsumer<com.faceless.haunt.Proxy.Mission, Integer> work = (m, goal) -> {
                data.partner = 0;
                com.faceless.haunt.Proxy.assign(player, data, now, m);
                data.missionGoal = goal;
                data.partner = who.id;
                data.partnerHelped = 0;
                e.named().goWith(player);
                for (int i = 0; i < 8; i++) {
                    data.partnerNext = 0;
                    com.faceless.haunt.Partners.tick(player, data, now);
                }
            };

            // a trunk with tufts of grass all round it: nowhere to draw. With one side clear: there, the once
            level.setBlock(log, net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState(), 3);
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                level.setBlock(log.relative(d).below(), net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                level.setBlock(log.relative(d), tuft, 3);
            }
            work.accept(com.faceless.haunt.Proxy.Mission.MARK_TREES, 6);
            helper.assertTrue(count.apply(com.faceless.registry.ModBlocks.HIS_MARK.get()) == 0 && count.apply(tuft.getBlock()) == 4 && data.missionProgress == 0, "nothing's drawn over the grass");
            level.setBlock(log.north(), air, 3);
            work.accept(com.faceless.haunt.Proxy.Mission.MARK_TREES, 6);
            helper.assertTrue(level.getBlockState(log.north()).is(com.faceless.registry.ModBlocks.HIS_MARK.get()) && data.missionProgress == 1, "a mark on the clear side, one to a tree: " + data.missionProgress);
            level.setBlock(log.north(), air, 3);

            // bare-faced, he does nothing for you
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
            work.accept(com.faceless.haunt.Proxy.Mission.MARK_TREES, 6);
            helper.assertTrue(data.missionProgress == 0, "not without your mask");
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));

            // where people live (by your bed): a page, and signs, half the job at most
            work.accept(com.faceless.haunt.Proxy.Mission.NAIL_PAGES, 4);
            helper.assertTrue(data.missionProgress >= 1 && data.missionProgress <= 2 && count.apply(com.faceless.registry.ModBlocks.NAILED_PAGES.get()) == data.missionProgress, "pages: " + data.missionProgress);
            work.accept(com.faceless.haunt.Proxy.Mission.POST_SIGNS, 4);
            helper.assertTrue(data.missionProgress == 2 && count.apply(net.minecraft.world.level.block.Blocks.DARK_OAK_SIGN) == 2, "two signs of four: " + data.missionProgress);
            helper.assertTrue(count.apply(tuft.getBlock()) == 3, "and the grass is all still there");

            // the makings of a circle, once
            work.accept(com.faceless.haunt.Proxy.Mission.BUILD_TOTEMS, 6);
            int totems = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, zone, i -> i.getItem().is(com.faceless.registry.ModBlocks.STICK_TOTEM.get().asItem()))
                    .stream().mapToInt(i -> i.getItem().getCount()).sum();
            helper.assertTrue(totems == 3, "three totems for a circle of six: " + totems);

            // and a villager, once you've started (or it's night)
            villager.moveTo(at.getX() + 4.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
            villager.setNoAi(true);
            level.addFreshEntity(villager);
            com.faceless.village.Villagers.soul(villager).kind = com.faceless.village.VillagerSoul.ORDINARY;
            work.accept(com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS, 4);
            e.setTarget(null);
            data.missionProgress = 1;
            data.partnerNext = 0;
            com.faceless.haunt.Partners.tick(player, data, now);
            helper.assertTrue(e.getTarget() == villager, "he goes for the villager: " + e.getTarget());
            com.faceless.village.Villagers.soul(villager).kind = com.faceless.village.VillagerSoul.HIS;
            helper.assertTrue(!com.faceless.haunt.Partners.foe(player, e, villager), "but never one of his");
        } finally {
            com.faceless.haunt.NamedProxies.reset(server);
            villager.discard();
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-4, 0, -4), at.offset(6, 4, 6))) level.setBlock(q, air, 2);
            for (var i : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, zone)) i.discard();
            server.getPlayerList().remove(player);
        }
        helper.succeed();
    }

    /**
     * The named ones: at least twenty of them, each with a boss's health and a boss's blow and a face of its own; one of
     * each in the world; one that leaves comes back with its wounds (and a quarter mended); one that's killed is gone
     * for good, and leaves what it carried.
     */
    @GameTest(template = "empty", batch = "named", timeoutTicks = 100)
    public static void namedProxiesAreOnePerWorld(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        com.faceless.haunt.NamedProxies.reset(server);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer player = survivalPlayer(level, "Hunted", at);
        var who = com.faceless.entity.NamedProxy.MASKY;
        var first = com.faceless.haunt.NamedProxies.spawn(level, who, at.east(3), null, null);
        // (someone dressed as him who the world knows nothing about: gone as soon as it looks)
        var fake = com.faceless.registry.ModEntities.PROXY.get().create(level);
        fake.moveTo(at.getX() + 4.5, at.getY(), at.getZ() + 2.5, 0f, 0f);
        fake.become(who);
        level.addFreshEntity(fake);
        helper.runAfterDelay(4, () -> {
            try {
                var ids = new java.util.HashSet<Integer>();
                for (var n : com.faceless.entity.NamedProxy.values()) {
                    helper.assertTrue(n.health >= 200f && n.health <= 300f, n.name + ": a boss's health");
                    helper.assertTrue(n.damage >= 12f && n.damage <= 16f, n.name + ": a boss's blow");
                    helper.assertTrue(n.tricks != 0, n.name + ": something of their own to do in a fight");
                    helper.assertTrue(FacelessGameTests.class.getResource("/assets/faceless/textures/entity/named/" + n.key + ".png") != null, n.name + ": a face of their own");
                    helper.assertTrue(com.faceless.entity.NamedProxy.byId(n.id) == n && com.faceless.entity.NamedProxy.byKey(n.key) == n, n.name + ": found by number and by name");
                    ids.add(n.id);
                }
                helper.assertTrue(ids.size() == com.faceless.entity.NamedProxy.values().length && ids.size() >= 20, "twenty of them at least, no two with a number: " + ids.size());

                helper.assertTrue(first != null && first.who() == who && first.isAlive(), "he's here");
                helper.assertTrue(first.getMaxHealth() == who.health && first.getHealth() == who.health, "with all his health: " + first.getHealth());
                helper.assertTrue(first.getCustomName() != null && first.getCustomName().getString().equals(who.name), "by name");
                helper.assertTrue(com.faceless.haunt.NamedProxies.keep(first, who), "the world knows this one");
                helper.assertTrue(fake.isRemoved() || !com.faceless.haunt.NamedProxies.keep(fake, who), "and knows nothing about the other, which goes");
                fake.discard();
                helper.assertTrue(com.faceless.haunt.NamedProxies.spawn(level, who, at.east(4), null, null) == null, "no second while one's about");
                helper.assertTrue(first.wants(player) && first.canAttack(player), "he comes for a stranger, as they all do");

                // a blow is exactly what he's down for (on something with no armor to take the edge off)
                var golem = net.minecraft.world.entity.EntityType.IRON_GOLEM.create(level);
                golem.moveTo(at.getX() + 3.5, at.getY(), at.getZ() + 1.5, 0f, 0f);
                level.addFreshEntity(golem);
                float before = golem.getHealth();
                helper.assertTrue(first.doHurtTarget(golem), "the blow lands");
                helper.assertTrue(Math.abs(before - golem.getHealth() - who.damage) < 0.01f, "for " + who.damage + ": " + (before - golem.getHealth()));
                golem.discard();

                // hurt, and gone back into the trees: next time he has what he left with and a quarter more
                first.setHealth(100f);
                com.faceless.haunt.NamedProxies.left(first, who);
                first.discard();
                var back = com.faceless.haunt.NamedProxies.spawn(level, who, at.east(3), null, null);
                helper.assertTrue(back != null, "he can come again");
                helper.assertTrue(Math.abs(back.getHealth() - (100f + who.health * 0.25f)) < 0.01f, "with his wounds, a quarter mended: " + back.getHealth());

                // saved and brought back: still him
                var tag = new net.minecraft.nbt.CompoundTag();
                back.saveWithoutId(tag);
                var copy = com.faceless.registry.ModEntities.PROXY.get().create(level);
                copy.load(tag);
                helper.assertTrue(copy.who() == who && copy.named() != null && copy.getMaxHealth() == who.health, "who he is is kept with him");
                copy.discard();

                // killed: that's the end of him, for everybody
                helper.assertTrue(back.hurt(level.damageSources().playerAttack(player), 10000f) && !back.isAlive(), "he can be killed");
                var all = com.faceless.haunt.NamedProxies.get(server);
                helper.assertTrue(all.state(who) == com.faceless.haunt.NamedProxies.DEAD && all.killer(who).equals("Hunted"), "and the world knows who did it: " + all.killer(who));
                helper.assertTrue(com.faceless.haunt.NamedProxies.spawn(level, who, at.east(3), null, null) == null, "dead stays dead");
                boolean pipe = !level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(8),
                        i -> i.getItem().getHoverName().getString().equals(who.weaponName)).isEmpty();
                helper.assertTrue(pipe, "and what he carried is on the ground with his name on it");
                helper.assertTrue(com.faceless.haunt.NamedProxies.spawn(level, com.faceless.entity.NamedProxy.HOODIE, at.east(3), null, null) != null, "the others are still to be met");
            } finally {
                com.faceless.haunt.NamedProxies.reset(server);
                for (var i : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(8))) i.discard();
                for (var x : level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, new net.minecraft.world.phys.AABB(at).inflate(8))) x.discard();
                level.getServer().getPlayerList().remove(player);
            }
            helper.succeed();
        });
    }

    /** His people each have a manner of their own: it's kept with them, it sets how fast they get about, and what they do at camp shows. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void proxiesHaveManners(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        var speed = net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED;
        var seen = new java.util.HashSet<Integer>();
        for (int i = 0; i < 60; i++) {
            var e = com.faceless.entity.ProxyEntity.make(level, at, null);
            helper.assertTrue(e.manner() >= 0 && e.manner() < com.faceless.entity.ProxyEntity.MANNERS, "a manner they can have");
            helper.assertTrue(e.getScale() > 0.9f && e.getScale() < 1.1f, "about a person's height: " + e.getScale());
            seen.add(e.manner());
            e.discard();
        }
        helper.assertTrue(seen.size() == com.faceless.entity.ProxyEntity.MANNERS, "every manner turns up among sixty of them: " + seen);

        var limper = com.faceless.entity.ProxyEntity.make(level, at, null);
        limper.setManner(com.faceless.entity.ProxyEntity.LIMP);
        var runner = com.faceless.entity.ProxyEntity.make(level, at, null);
        runner.setManner(com.faceless.entity.ProxyEntity.BOLT);
        helper.assertTrue(limper.getAttributeBaseValue(speed) < runner.getAttributeBaseValue(speed), "a dragged leg is slower");
        // (never faster than someone running flat out can get away from: 0.3 x 1.15 for the chase, squared, against a sprint)
        helper.assertTrue(runner.getAttributeBaseValue(speed) <= 0.31, "nobody outruns a sprint: " + runner.getAttributeBaseValue(speed));

        // kept with them
        var tag = new net.minecraft.nbt.CompoundTag();
        limper.saveWithoutId(tag);
        var back = com.faceless.registry.ModEntities.PROXY.get().create(level);
        back.load(tag);
        helper.assertTrue(back.manner() == com.faceless.entity.ProxyEntity.LIMP, "the manner's saved");
        helper.assertTrue(back.getAttributeBaseValue(speed) == limper.getAttributeBaseValue(speed), "and the pace that goes with it");
        // one from before they had manners gets one, and the same one every time
        tag.remove("Manner");
        back.load(tag);
        int first = back.manner();
        back.load(tag);
        helper.assertTrue(back.manner() == first, "an old one's manner doesn't change from one loading to the next");

        // whittling: a stick in the other hand while they're at it, and gone after
        limper.setDoing(com.faceless.entity.ProxyEntity.CARVING);
        helper.assertTrue(limper.getOffhandItem().is(net.minecraft.world.item.Items.STICK), "a stick to whittle");
        helper.assertTrue(limper.getMainHandItem().is(com.faceless.registry.ModItems.KNIFE.get()), "and the knife still in the other");
        limper.setDoing(com.faceless.entity.ProxyEntity.NOTHING);
        helper.assertTrue(limper.getOffhandItem().isEmpty(), "put away when they get up");
        limper.discard();
        runner.discard();
        back.discard();
        helper.succeed();
    }

    /** What you say to a villager they remember, save, pass on to the villager next to them, and bring up later. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void villagersGossip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = mock(helper);
        var a = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        var b = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        a.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        b.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        level.addFreshEntity(a);
        level.addFreshEntity(b);
        var sa = com.faceless.village.Villagers.soul(a);
        var sb = com.faceless.village.Villagers.soul(b);
        String name = player.getGameProfile().getName();
        sa.remember(name, "I saw a tall man in the trees", "", 0);
        // saved with the villager
        var tag = sa.serializeNBT(level.registryAccess());
        var copy = new com.faceless.village.VillagerSoul();
        copy.deserializeNBT(level.registryAccess(), tag);
        helper.assertTrue(copy.about(name).size() == 1, "the memory is saved");
        // passed on, sooner or later
        for (int i = 0; i < 2000 && sb.about(name).isEmpty(); i++) com.faceless.village.VillageGossip.tick(level, java.util.Set.of(a.getId()));
        helper.assertTrue(!sb.about(name).isEmpty() && sb.about(name).get(0).from().equals(sa.name), "the other villager heard it from them");
        // and brought up
        String line = null;
        for (int i = 0; i < 200 && line == null; i++) line = com.faceless.village.VillageGossip.recall(player, sb, 1);
        helper.assertTrue(line != null && line.contains(sa.name) && line.contains("tall man"), "they ask about it: " + line);
        // only a few kept about anyone
        for (int i = 0; i < 10; i++) sa.remember(name, "line number " + i, "", 0);
        helper.assertTrue(sa.about(name).size() == com.faceless.village.VillagerSoul.PER_PLAYER, "only a few remembered");
        helper.succeed();
    }

    /** Playing as him: his height, the hotbar and off hand put away, all of it back after. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void himModeStashesItems(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        player.getInventory().setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 5));
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
        player.getInventory().setItem(20, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE));
        com.faceless.haunt.HimMode.enter(player);
        helper.assertTrue(player.getInventory().getItem(2).isEmpty() && player.getOffhandItem().isEmpty(), "hotbar and off hand should be put away");
        helper.assertTrue(player.getInventory().getItem(20).is(net.minecraft.world.item.Items.APPLE), "the rest of the pack stays");
        helper.assertTrue(player.getScale() > 1.8f, "he should be his full height (" + player.getScale() + ")");
        helper.assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION), "he sees in the dark");
        player.getInventory().setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK)); // (picked up meanwhile)
        com.faceless.haunt.HimMode.leave(player);
        helper.assertTrue(player.getInventory().getItem(2).is(net.minecraft.world.item.Items.DIAMOND) && player.getInventory().getItem(2).getCount() == 5,
                "the hotbar comes back");
        helper.assertTrue(player.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD), "the off hand comes back");
        helper.assertTrue(player.getInventory().contains(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK)), "what was picked up isn't lost");
        helper.assertTrue(Math.abs(player.getScale() - 1f) < 0.01f && !player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION), "back to normal");
        helper.succeed();
    }

    /** Sanity: going in the dark, coming back in the light, a shock takes a piece, and the admin can set it. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void sanityFallsInTheDark(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        net.minecraft.core.BlockPos feet = player.blockPosition();
        // shut in: stone all round, no light
        for (net.minecraft.core.BlockPos b : net.minecraft.core.BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 2, 1))) {
            if (b.getX() == feet.getX() && b.getZ() == feet.getZ() && (b.getY() == feet.getY() || b.getY() == feet.getY() + 1)) continue;
            player.serverLevel().setBlock(b, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
        }
        helper.runAfterDelay(5, () -> {
            float dark = com.faceless.haunt.Sanity.change(player, data, 2);
            helper.assertTrue(dark < 0, "shut in the dark, it should go down (" + dark + ")");
            player.serverLevel().setBlock(feet.offset(1, 1, 0), net.minecraft.world.level.block.Blocks.GLOWSTONE.defaultBlockState(), 3);
            helper.runAfterDelay(5, () -> {
                float lit = com.faceless.haunt.Sanity.change(player, data, 0);
                helper.assertTrue(lit > 0, "in the light, not haunted, it should come back (" + lit + ")");
                data.sanity = 50f;
                com.faceless.haunt.Sanity.shock(data, 10f);
                helper.assertTrue(data.sanity == 40f && com.faceless.haunt.Sanity.madness(data) == 60, "a shock takes a piece");
                com.faceless.haunt.Sanity.set(player, data, 150f);
                helper.assertTrue(data.sanity == 100f, "set, and kept within 0..100");
                var back = new com.faceless.haunt.HauntData();
                data.sanity = 33f;
                back.deserializeNBT(player.registryAccess(), data.serializeNBT(player.registryAccess()));
                helper.assertTrue(back.sanity == 33f, "it's saved (" + back.sanity + ")");
                helper.succeed();
            });
        });
    }

    /** Killing villagers: the one who sees it remembers and is horrified; kill most of them and the rest beg. What you say, they take to heart. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void villagersRememberKillings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = mock(helper);
        java.util.List<net.minecraft.world.entity.npc.Villager> folk = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            var v = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
            BlockPos at = helper.absolutePos(new BlockPos(1 + i, 1, 2));
            v.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
            v.setNoAi(true);
            level.addFreshEntity(v);
            var soul = com.faceless.village.Villagers.soul(v);
            soul.kind = com.faceless.village.VillagerSoul.ORDINARY;
            soul.name = "Folk" + i;
            folk.add(v);
        }
        BlockPos stand = helper.absolutePos(new BlockPos(2, 1, 4));
        player.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        helper.runAfterDelay(2, () -> {
            var witness = folk.get(1);
            var ws = com.faceless.village.Villagers.soul(witness);
            helper.assertTrue(com.faceless.village.Bloodshed.view(player, witness, ws).stance() == com.faceless.village.Bloodshed.Stance.NONE, "nothing yet");
            folk.get(0).hurt(level.damageSources().playerAttack(player), 1000f);
            helper.assertTrue(ws.sawKill(player.getGameProfile().getName()) != null, "the one next to it saw it");
            var view = com.faceless.village.Bloodshed.view(player, witness, ws);
            helper.assertTrue(view.stance() == com.faceless.village.Bloodshed.Stance.WITNESS && view.victim().equals("Folk0"),
                    "and is horrified (" + view + ")");
            var back = new com.faceless.village.VillagerSoul();
            back.deserializeNBT(player.registryAccess(), ws.serializeNBT(player.registryAccess()));
            helper.assertTrue(back.sawKill(player.getGameProfile().getName()) != null, "it's saved");
            folk.get(1).hurt(level.damageSources().playerAttack(player), 1000f);
            folk.get(2).hurt(level.damageSources().playerAttack(player), 1000f);
            var last = folk.get(3);
            var lv = com.faceless.village.Bloodshed.view(player, last, com.faceless.village.Villagers.soul(last));
            helper.assertTrue(lv.count() == 3 && lv.afraid(), "the last one knows how many you killed (" + lv + ")");
            helper.assertTrue(com.faceless.village.Bloodshed.begs(3, 1) && com.faceless.village.Bloodshed.begs(8, 3)
                    && !com.faceless.village.Bloodshed.begs(3, 6) && !com.faceless.village.Bloodshed.begs(1, 1), "most of them dead: the rest beg");

            helper.assertTrue(com.faceless.village.Bloodshed.tone("I'm going to kill you") == com.faceless.village.Bloodshed.Tone.THREAT, "a threat");
            helper.assertTrue(com.faceless.village.Bloodshed.tone("you're next") == com.faceless.village.Bloodshed.Tone.THREAT, "a threat, shorter");
            helper.assertTrue(com.faceless.village.Bloodshed.tone("I won't hurt you, I promise") == com.faceless.village.Bloodshed.Tone.KIND, "not a threat");
            helper.assertTrue(com.faceless.village.Bloodshed.tone("shut up you idiot") == com.faceless.village.Bloodshed.Tone.INSULT, "an insult");
            helper.assertTrue(com.faceless.village.Bloodshed.tone("everybody else except one other villager is dead") == com.faceless.village.Bloodshed.Tone.DEATH_NEWS, "news");
            helper.assertTrue(com.faceless.village.Bloodshed.tone("I killed them all") == com.faceless.village.Bloodshed.Tone.CONFESS, "a confession");
            helper.assertTrue(com.faceless.village.Bloodshed.tone("who killed Folk0?") != com.faceless.village.Bloodshed.Tone.THREAT, "a question isn't a threat");
            helper.assertTrue(com.faceless.village.Bloodshed.tone("nice weather today") == com.faceless.village.Bloodshed.Tone.NONE, "nothing special");
            String facts = com.faceless.village.Bloodshed.facts(player, last);
            helper.assertTrue(facts.contains("Folk0") && facts.contains("Folk2"), "the AI is told what really happened: " + facts);

            // insulted three times: they're done with you
            var fresh = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
            fresh.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 6.5, 0f, 0f);
            fresh.setNoAi(true);
            level.addFreshEntity(fresh);
            var fs = com.faceless.village.Villagers.soul(fresh);
            fs.kind = com.faceless.village.VillagerSoul.ORDINARY;
            fs.witnessed("someone-else", "x", 0);
            for (int i = 0; i < 3; i++) com.faceless.village.Bloodshed.feltForTest(player, fresh, fs, com.faceless.village.Bloodshed.Tone.INSULT);
            helper.assertTrue(fs.insults.get(player.getGameProfile().getName()) == 3, "they count the insults");
            com.faceless.village.Bloodshed.feltForTest(player, fresh, fs, com.faceless.village.Bloodshed.Tone.THREAT);
            helper.assertTrue(fs.threatenedBy.containsKey(player.getGameProfile().getName()), "and remember the threat");
            helper.succeed();
        });
    }

    /**
     * A frightened villager stays frightened for as long as we said (left to itself the game calms them within a
     * second), is uneasy for a while after, and a caged one begs whoever comes near.
     */
    @GameTest(template = "empty", timeoutTicks = 220)
    public static void villagersStayFrightened(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = mock(helper);
        BlockPos stand = helper.absolutePos(new BlockPos(2, 1, 4));
        player.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        var v = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 1));
        v.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        level.addFreshEntity(v);
        com.faceless.village.Villagers.soul(v).kind = com.faceless.village.VillagerSoul.ORDINARY;
        var caged = com.faceless.village.Captives.make(level, helper.absolutePos(new BlockPos(4, 1, 3)));
        level.addFreshEntity(caged);
        var panic = net.minecraft.world.entity.schedule.Activity.PANIC;
        helper.runAfterDelay(5, () -> com.faceless.village.Nerves.frighten(v, player, 80));
        helper.runAfterDelay(55, () -> {
            int mood = com.faceless.village.Nerves.mood(v);
            helper.assertTrue(v.getBrain().isActive(panic), "still running, two and a half seconds on");
            helper.assertTrue(mood == com.faceless.village.Nerves.PANIC || mood == com.faceless.village.Nerves.COWER, "and it shows (" + mood + ")");
            helper.assertTrue(com.faceless.village.Nerves.mood(caged) == com.faceless.village.Nerves.BEG,
                    "the caged one begs (" + com.faceless.village.Nerves.mood(caged) + ")");
        });
        helper.runAfterDelay(170, () -> {
            helper.assertTrue(!v.getBrain().isActive(panic), "it wears off");
            helper.assertTrue(com.faceless.village.Nerves.mood(v) == com.faceless.village.Nerves.NERVOUS,
                    "but they stay uneasy (" + com.faceless.village.Nerves.mood(v) + ")");
            level.getServer().getPlayerList().remove(player);
            helper.succeed();
        });
    }

    /** A tearing comes in heaves: whole at the start, apart at the end, never slipping back far, and fastest as it goes through. */
    /** The things players are seen to do (coughs, the walkie-talkie, reading) each last a sensible while. */
    @GameTest(template = "empty")
    public static void playerGesturesHaveLengths(GameTestHelper helper) {
        for (int kind = 0; kind < com.faceless.haunt.PlayerGestures.KINDS; kind++) {
            int ticks = com.faceless.haunt.PlayerGestures.length(kind);
            if (ticks < 10) helper.fail("gesture " + kind + " is over before it can be seen (" + ticks + " ticks)");
        }
        if (com.faceless.haunt.PlayerGestures.length(com.faceless.haunt.PlayerGestures.COUGH) > 40) helper.fail("a cough shouldn't hold anyone for two seconds");
        if (com.faceless.haunt.PlayerGestures.length(com.faceless.haunt.PlayerGestures.COUGH_BLOOD)
                <= com.faceless.haunt.PlayerGestures.length(com.faceless.haunt.PlayerGestures.COUGH)) helper.fail("coughing blood should take longer than a cough");
        int few = com.faceless.haunt.PlayerGestures.talkTicks("ok"), more = com.faceless.haunt.PlayerGestures.talkTicks("where are you? I'm at the tower");
        if (more <= few) helper.fail("more to say should take longer to say");
        if (com.faceless.haunt.PlayerGestures.talkTicks("x".repeat(400)) > 120) helper.fail("nobody holds the radio up for more than six seconds");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void tearingComesInHeaves(GameTestHelper helper) {
        helper.assertTrue(com.faceless.death.TearCurve.stretch(com.faceless.death.TearCurve.PULL) == 0f, "whole when he starts to pull");
        helper.assertTrue(com.faceless.death.TearCurve.stretch(com.faceless.death.TearCurve.SNAP) == 1f, "apart at the end");
        float most = 0f, before = 0f, fastest = 0f;
        int holds = 0;
        for (int t = com.faceless.death.TearCurve.PULL; t <= com.faceless.death.TearCurve.SNAP; t++) {
            float at = com.faceless.death.TearCurve.stretch(t), strain = com.faceless.death.TearCurve.strain(t);
            helper.assertTrue(at >= 0f && at <= 1f && strain >= 0f && strain <= 1f, "in range at " + t + " (" + at + ", " + strain + ")");
            helper.assertTrue(at > most - 0.05f, "it never slips back far (" + t + ": " + at + " after " + most + ")");
            if (at < before - 0.0001f) holds++;
            if (t < com.faceless.death.TearCurve.SNAP) fastest = Math.max(fastest, at - before);
            most = Math.max(most, at);
            before = at;
        }
        helper.assertTrue(holds >= 8, "the body gives a little back between heaves (" + holds + " ticks of it)");
        float last = com.faceless.death.TearCurve.stretch(com.faceless.death.TearCurve.SNAP - 0.01f) - com.faceless.death.TearCurve.stretch(com.faceless.death.TearCurve.SNAP - 1f);
        helper.assertTrue(last > 0.03f, "still moving fast as it goes through (" + last + ")");
        helper.assertTrue(com.faceless.death.TearCurve.lift(com.faceless.death.TearCurve.LIFT + 1.5f) < 0f, "he takes the weight before he lifts");
        helper.assertTrue(Math.abs(com.faceless.death.TearCurve.lift(com.faceless.death.TearCurve.PULL) - 1f) < 0.001f, "lifted by the time he pulls");
        helper.succeed();
    }

    /** The admin panel can change how much of a quest someone has done, how much it needs, and how many jobs they've finished. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void adminEditsQuestAmounts(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        var d = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = helper.getLevel().getServer().overworld().getGameTime();
        String id = player.getStringUUID();
        com.faceless.haunt.Proxy.adminAssign(player, d, now, com.faceless.haunt.Proxy.Mission.MARK_TREES, 24000L, "", 2, net.minecraft.world.item.ItemStack.EMPTY);
        d.missionGoal = 5;
        com.faceless.haunt.AdminPanel.run(player, "quest_progress", id, "3");
        helper.assertTrue(d.missionProgress == 3, "progress set (" + d.missionProgress + ")");
        com.faceless.haunt.AdminPanel.run(player, "quest_goal", id, "2");
        helper.assertTrue(d.missionGoal == 4, "the goal can't go below what's done (" + d.missionGoal + ")");
        com.faceless.haunt.AdminPanel.run(player, "jobs_done", id, "7");
        helper.assertTrue(d.missionsDone == 7 && com.faceless.haunt.Proxy.level(d) == 2, "jobs done set");
        com.faceless.haunt.AdminPanel.run(player, "quest_progress", id, "4");
        helper.assertTrue(com.faceless.haunt.Proxy.Mission.byName(d.missionType) == null && d.missionsDone == 8, "reaching the goal finishes it");
        com.faceless.haunt.AdminPanel.run(player, "jobs_done", id, String.valueOf(com.faceless.haunt.Favorite.JOBS));
        helper.assertTrue(com.faceless.haunt.Favorite.is(d), "typing the full total makes them his favorite");
        helper.succeed();
    }

    /** A new proxy gets only the journal; the first job is to make a mask, a hood (any colour) and a knife. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void proxyMakesTheirOwnThings(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        var d = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = helper.getLevel().getServer().overworld().getGameTime();
        ItemStack his = new ItemStack(com.faceless.registry.ModItems.MASK.get());
        his.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(" wear it."));
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, his);
        com.faceless.haunt.Proxy.become(player, d, now);
        var inv = player.getInventory();
        helper.assertTrue(inv.countItem(com.faceless.registry.ModItems.JOURNAL.get()) == 1 && inv.countItem(com.faceless.registry.ModItems.MASK.get()) == 0
                && inv.countItem(com.faceless.registry.ModItems.CHARCOAL.get()) == 0, "only the journal: his mask goes back to him");
        helper.assertTrue(com.faceless.haunt.Proxy.Mission.byName(d.missionType) == com.faceless.haunt.Proxy.Mission.CRAFT_KIT && d.missionGoal == 3,
                "the first job is to make their things");
        helper.assertTrue(com.faceless.haunt.Proxy.journalText(d, now).contains("bone meal"), "the journal says how");
        ItemStack hood = com.faceless.item.HoodItem.coloured(new ItemStack(com.faceless.registry.ModItems.HOOD.get()), 12);
        helper.assertTrue(com.faceless.item.HoodItem.colour(hood) == 12 && com.faceless.item.HoodItem.wear(hood) == 0, "a blue hood");
        com.faceless.item.HoodItem.setWear(hood, 2);
        helper.assertTrue(com.faceless.item.HoodItem.colour(hood) == 12 && com.faceless.item.HoodItem.wear(hood) == 2, "wearing out keeps its colour");
        helper.assertTrue(helper.getLevel().getServer().getRecipeManager().byKey(com.faceless.Faceless.id("hood_blue")).isPresent(), "there's a recipe for it");
        inv.add(new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        inv.add(hood);
        inv.add(new ItemStack(com.faceless.registry.ModItems.KNIFE.get()));
        helper.assertTrue(com.faceless.haunt.Proxy.kitCountForTest(player) == 3, "all three made");
        helper.succeed();
    }

    /** Becoming a proxy, getting and finishing a mission, the reward, and the journal. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void proxyPath(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = 11 * com.faceless.haunt.HauntData.DAY + 100; // pretend it's day eleven (story days run 5x slower)
        data.affection = 0;
        data.pagesCollected = 3;
        data.firstTick = 50;
        helper.assertTrue(com.faceless.haunt.Proxy.eligible(data, now), "a wary player with pages should be eligible");
        data.affection = -60;
        helper.assertTrue(!com.faceless.haunt.Proxy.eligible(data, now), "someone he hates is not a proxy");
        data.affection = 0;

        // Wearing a mask he didn't offer does nothing.
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        com.faceless.haunt.Proxy.tick(player, data, now);
        helper.assertTrue(!data.proxy, "a random mask shouldn't make you his");
        data.maskOffered = true;
        com.faceless.haunt.Proxy.tick(player, data, now);
        helper.assertTrue(data.proxy, "his mask, worn, makes you his proxy");
        helper.assertTrue(player.getInventory().countItem(com.faceless.registry.ModItems.JOURNAL.get()) == 1, "you get his journal");

        var P = com.faceless.haunt.Proxy.Mission.class;
        helper.assertTrue(!com.faceless.haunt.Proxy.available(false, 6).contains(com.faceless.haunt.Proxy.Mission.KILL_PLAYER),
                "alone, he never asks you to kill a player");
        helper.assertTrue(com.faceless.haunt.Proxy.available(true, 6).contains(com.faceless.haunt.Proxy.Mission.LURE), "with others, he might");
        helper.assertTrue(!com.faceless.haunt.Proxy.available(true, 0).contains(com.faceless.haunt.Proxy.Mission.LURE)
                && !com.faceless.haunt.Proxy.available(true, 0).contains(com.faceless.haunt.Proxy.Mission.KILL_PLAYER),
                "not on your first jobs: he doesn't trust you with that yet");
        for (int lvl = 0; lvl <= 6; lvl++) {
            helper.assertTrue(!com.faceless.haunt.Proxy.available(true, lvl).contains(com.faceless.haunt.Proxy.Mission.SACRIFICE),
                    "the impossible one is only ever given by an admin");
        }

        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS);
        helper.assertTrue(data.missionGoal >= 2, "a kill mission needs a few");
        helper.assertTrue(data.missionDeadline - now == 7 * com.faceless.haunt.HauntData.DAY, "new proxies get a week");

        // Working with your face showing doesn't count, and he gets angry.
        ItemStack worn = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).copy();
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, ItemStack.EMPTY);
        com.faceless.haunt.Proxy.progress(player, data, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS, 1);
        helper.assertTrue(data.missionProgress == 0 && data.proxyAnger == 1, "unmasked work doesn't count, and angers him: "
                + data.missionProgress + "/" + data.proxyAnger);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, worn);
        String journal = com.faceless.haunt.Proxy.journalText(data, now);
        helper.assertTrue(journal.contains("0 / " + data.missionGoal), "journal should show progress: " + journal);
        com.faceless.haunt.Proxy.progress(player, data, com.faceless.haunt.Proxy.Mission.MARK_TREES, 5);
        helper.assertTrue(data.missionProgress == 0, "the wrong kind of work doesn't count");
        com.faceless.haunt.Proxy.progress(player, data, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS, data.missionGoal);
        helper.assertTrue(data.missionsDone == 1 && data.missionType.isEmpty(), "mission should be complete");
        helper.assertTrue(player.getInventory().countItem(com.faceless.registry.ModItems.KNIFE.get()) == 0
                && player.getInventory().countItem(com.faceless.registry.ModItems.CHARCOAL.get()) >= 1, "he gives no knife (they make their own): charcoal");
        helper.assertTrue(data.proxyAnger == 0, "a job done properly calms him");

        // From the second job on, the hood too (any colour of it).
        for (int job = 0; job < 2; job++) {
            com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS);
            if (job == 0) {
                com.faceless.haunt.Proxy.progress(player, data, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS, 1);
                helper.assertTrue(data.missionProgress == 0, "no hood: it doesn't count");
                data.proxyAnger = 0;
                data.lastScold = 0;
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, com.faceless.item.HoodItem.coloured(
                        new ItemStack(com.faceless.registry.ModItems.HOOD.get()), 15)); // (a red one)
            }
            com.faceless.haunt.Proxy.progress(player, data, com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS, data.missionGoal);
        }
        helper.assertTrue(data.missionsDone == 3, "three jobs done: " + data.missionsDone);
        helper.assertTrue(player.getInventory().countItem(com.faceless.registry.ModItems.KNIFE.get()) == 0, "no second knife");

        // The longer you're his, the more he asks, and the less time you get: a single day at the end.
        data.missionsDone = 18;
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.MARK_TREES);
        helper.assertTrue(data.missionDeadline - now == com.faceless.haunt.HauntData.DAY && data.missionGoal >= 17,
                "his hardest work: one day, many trees: " + data.missionGoal);
        data.missionsDone = 1;

        // The admin's impossible mission: sixty-four diamonds, one day.
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.SACRIFICE);
        helper.assertTrue(data.missionGoal == 64 && data.missionDeadline - now == com.faceless.haunt.HauntData.DAY, "64 diamonds in a day");

        // A mission that runs out of time makes you sick.
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.MARK_TREES);
        data.missionDeadline = now - 1;
        com.faceless.haunt.Proxy.tick(player, data, now);
        helper.assertTrue(data.sickStage == 1 && data.sickUntil > now && data.missionType.isEmpty(), "failing should make you sick");

        var reg = helper.getLevel().registryAccess();
        var loaded = new com.faceless.haunt.HauntData();
        loaded.deserializeNBT(reg, data.serializeNBT(reg));
        helper.assertTrue(loaded.proxy && loaded.missionsDone == 1 && loaded.sickUntil == data.sickUntil && loaded.sickStage == data.sickStage,
                "proxy state should be saved");
        helper.succeed();
    }

    /** The impossible mission: done (64 diamonds among his totems), he takes them; failed, he takes you to the woods. */
    @GameTest(template = "empty", batch = "sacrifice", timeoutTicks = 60)
    public static void impossibleMission(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        BlockPos here = helper.absolutePos(new BlockPos(2, 1, 2));
        player.moveTo(here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0f, 0f);
        var level = helper.getLevel();
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) level.setBlockAndUpdate(here.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = level.getServer().overworld().getGameTime();
        com.faceless.haunt.Proxy.become(player, data, now);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.SACRIFICE);
        int[][] ring = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {2, 2}, {-2, -2}};
        for (int[] o : ring) level.setBlockAndUpdate(here.offset(o[0], 0, o[1]), com.faceless.registry.ModBlocks.STICK_TOTEM.get().defaultBlockState());
        for (int k = 0; k < 2; k++) {
            var item = new net.minecraft.world.entity.item.ItemEntity(level, here.getX() + 1.5, here.getY() + 0.2, here.getZ() + 0.5,
                    new ItemStack(Items.DIAMOND, k == 0 ? 40 : 30));
            item.setPickUpDelay(32767);
            level.addFreshEntity(item);
        }
        player.tickCount = 100;
        com.faceless.haunt.Proxy.tick(player, data, now);
        helper.assertTrue(data.missionsDone == 1 && data.missionType.isEmpty(), "sixty-four laid in his circle: done");
        int left = 0;
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(8))) left += e.getItem().getCount();
        helper.assertTrue(left == 6, "he took exactly sixty-four: " + left + " left");

        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.SACRIFICE);
        data.missionDeadline = now - 1;
        player.tickCount = 101;
        com.faceless.haunt.Proxy.tick(player, data, now);
        // Failed: he takes you to the woods (or, where there's no Dead Forest, as the test server has none, the usual punishment).
        helper.assertTrue(data.missionType.isEmpty() && (data.forest.active || data.sickStage > 0), "failing it has consequences");
        // and straight back out again (nobody's here to play it, and a forest with no one in it never ends)
        if (data.forest.active) com.faceless.haunt.DeadForest.finish(player, data, true);
        helper.succeed();
    }

    /** The altar he asks for is recognized only when it's really built. */
    @GameTest(template = "empty")
    public static void altarIsRecognized(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(2, 1, 2));
        var reg = com.faceless.registry.ModBlocks.class;
        for (int y = 0; y < 3; y++) level.setBlock(base.above(y), com.faceless.registry.ModBlocks.DEAD_LOG.get().defaultBlockState(), 3);
        level.setBlock(base.below(), Blocks.STONE.defaultBlockState(), 3);
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            level.setBlock(base.relative(d).below(), com.faceless.registry.ModBlocks.DARK_STONE_BRICKS.get().defaultBlockState(), 3);
        }
        helper.assertTrue(com.faceless.haunt.Proxy.findAltar(level, base, 4) == null, "no mark yet: not an altar");
        BlockPos top = base.above(2);
        level.setBlock(top.north(), com.faceless.registry.ModBlocks.HIS_MARK.get().defaultBlockState()
                .setValue(com.faceless.block.WallDecalBlock.FACING, net.minecraft.core.Direction.NORTH), 3);
        helper.assertTrue(base.equals(com.faceless.haunt.Proxy.findAltar(level, base, 4)), "with the mark it's an altar");
        helper.succeed();
    }

    /** Every new block has its blockstate, its loot, and an item; the knife hits harder from behind. */
    @GameTest(template = "empty")
    public static void blocksAndKnife(GameTestHelper helper) {
        for (var block : com.faceless.registry.ModBlocks.WITH_ITEMS) {
            String name = block.getId().getPath();
            helper.assertTrue(Faceless.class.getResource("/assets/faceless/blockstates/" + name + ".json") != null, "no blockstate for " + name);
            helper.assertTrue(Faceless.class.getResource("/data/faceless/loot_table/blocks/" + name + ".json") != null, "no loot table for " + name);
            helper.assertTrue(Faceless.class.getResource("/assets/faceless/models/item/" + name + ".json") != null, "no item model for " + name);
            helper.assertTrue(block.get().asItem() != Items.AIR, "no item for " + name);
        }
        for (String item : new String[] {"knife", "mask", "hood", "marking_charcoal", "journal", "flashlight", "flashlight_on"}) {
            helper.assertTrue(Faceless.class.getResource("/assets/faceless/models/item/" + item + ".json") != null, "no model for " + item);
        }
        var level = helper.getLevel();
        var target = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        var attacker = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        target.moveTo(0, 0, 0, 0f, 0f); // facing south (+z)
        target.setYHeadRot(0f);
        attacker.moveTo(0, 0, -2, 0f, 0f); // standing north of it: behind
        helper.assertTrue(com.faceless.haunt.Proxy.fromBehind(target, attacker), "north of a south-facing target is behind it");
        attacker.moveTo(0, 0, 2, 180f, 0f);
        helper.assertTrue(!com.faceless.haunt.Proxy.fromBehind(target, attacker), "in front is not behind");
        helper.succeed();
    }

    /** Rarity: the story runs 5x slower by default, and newcomers get quiet days. */
    @GameTest(template = "empty")
    public static void rarityAndQuiet(GameTestHelper helper) {
        helper.assertTrue(com.faceless.config.FacelessConfig.rarity() == 5, "default rarity should be 5");
        helper.assertTrue(com.faceless.config.FacelessConfig.quietDays() == 3, "default quiet days should be 3");
        helper.assertTrue(com.faceless.config.FacelessConfig.subtle(), "subtle should be on by default");
        var data = new com.faceless.haunt.HauntData();
        long day = com.faceless.haunt.HauntData.DAY;
        data.firstTick = 0;
        helper.assertTrue(data.stage(3 * day) == 0, "three real days used to mean stage 1; now it's still stage 0");
        helper.assertTrue(data.stage(15 * day) == 1, "fifteen real days (about 5 hours) for the first treeline sightings");
        helper.assertTrue(data.stage(40 * day) == 3, "forty real days for the worst");
        helper.succeed();
    }

    /** The mask goes on after holding it up, comes off into your empty hand; camera-only sightings; lost time marks a tree. */
    @GameTest(template = "empty")
    public static void maskCameraLostTime(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        ItemStack mask = new ItemStack(com.faceless.registry.ModItems.MASK.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, mask);
        ItemStack left = mask.getItem().finishUsingItem(mask, helper.getLevel(), player);
        helper.assertTrue(com.faceless.item.MaskItem.wearing(player), "holding it up to your face puts it on");
        helper.assertTrue(left.isEmpty(), "the mask left your hand");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, left);
        com.faceless.item.MaskItem.takeOff(player);

        // Over a helmet: the helmet goes into your bag, not your hand (where the held button would swap it back on).
        ServerPlayer helmeted = mock(helper);
        helmeted.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        ItemStack mask2 = new ItemStack(com.faceless.registry.ModItems.MASK.get());
        helmeted.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, mask2);
        ItemStack left2 = mask2.getItem().finishUsingItem(mask2, helper.getLevel(), helmeted);
        helper.assertTrue(com.faceless.item.MaskItem.wearing(helmeted), "the mask goes on over a helmet");
        helper.assertTrue(left2.isEmpty(), "your hand is left empty, not holding the helmet");
        helper.assertTrue(helmeted.getInventory().countItem(Items.IRON_HELMET) == 1, "the helmet is in your inventory");
        helper.assertTrue(!com.faceless.item.MaskItem.wearing(player), "taken off");
        helper.assertTrue(player.getMainHandItem().is(com.faceless.registry.ModItems.MASK.get()), "it ends up in your empty hand");

        var f = com.faceless.registry.ModEntities.FACELESS.get().create(helper.getLevel());
        helper.assertTrue(!f.isCameraOnly(), "normally he can be seen");
        f.setCameraOnly(true);
        helper.assertTrue(f.isCameraOnly(), "camera-only sightings are flagged");

        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(at, com.faceless.registry.ModBlocks.DEAD_LOG.get().defaultBlockState(), 3);
        player.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5);
        helper.assertTrue(com.faceless.haunt.Proxy.markNearbyTree(player), "lost time leaves his mark on a nearby tree");
        int marks = 0;
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(at.relative(d)).is(com.faceless.registry.ModBlocks.HIS_MARK.get())) marks++;
        }
        helper.assertTrue(marks == 1, "exactly one mark, on the trunk");
        helper.succeed();
    }

    /** Charcoal switches between mark designs, and the mark it draws is the chosen one. */
    @GameTest(template = "empty")
    public static void markDesigns(GameTestHelper helper) {
        ItemStack charcoal = new ItemStack(com.faceless.registry.ModItems.CHARCOAL.get());
        helper.assertTrue(com.faceless.item.CharcoalItem.design(charcoal) == com.faceless.block.MarkDesign.CIRCLE, "starts with the crossed circle");
        com.faceless.item.CharcoalItem.setDesign(charcoal, com.faceless.block.MarkDesign.FIGURE);
        helper.assertTrue(com.faceless.item.CharcoalItem.design(charcoal) == com.faceless.block.MarkDesign.FIGURE, "remembers the chosen design");
        var d = com.faceless.block.MarkDesign.CIRCLE;
        for (int i = 0; i < com.faceless.block.MarkDesign.values().length; i++) d = d.next();
        helper.assertTrue(d == com.faceless.block.MarkDesign.CIRCLE, "switching goes all the way round");
        for (var design : com.faceless.block.MarkDesign.values()) {
            String tex = "/assets/faceless/textures/block/mark/" + design.getSerializedName() + ".png";
            helper.assertTrue(Faceless.class.getResource(tex) != null, "missing texture for " + design);
        }

        ServerLevel level = helper.getLevel();
        BlockPos wall = helper.absolutePos(new BlockPos(2, 1, 2));
        level.setBlock(wall, com.faceless.registry.ModBlocks.DEAD_LOG.get().defaultBlockState(), 3);
        ServerPlayer player = mock(helper);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, charcoal);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(wall),
                net.minecraft.core.Direction.EAST, wall, false);
        charcoal.useOn(new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        var placed = level.getBlockState(wall.east());
        helper.assertTrue(placed.is(com.faceless.registry.ModBlocks.HIS_MARK.get()), "the mark should be drawn into the air beside the log");
        helper.assertTrue(placed.getValue(com.faceless.block.MarkBlock.DESIGN) == com.faceless.block.MarkDesign.FIGURE, "in the chosen design");
        helper.succeed();
    }

    /** Missing posters go up with the right name; proxy gear wears with the work; settings use neutral names. */
    @GameTest(template = "empty")
    public static void postersGearSettings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(2, 1, 2));
        for (int i = 0; i < 6; i++) {
            BlockPos p = center.offset(4 + i, 0, 3);
            level.setBlock(p.below(), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(p, com.faceless.registry.ModBlocks.DEAD_LOG.get().defaultBlockState(), 3);
        }
        int placed = com.faceless.haunt.Posters.postAround(level, center, "Alex", 2);
        helper.assertTrue(placed >= 1, "at least one poster should go up near the trees");
        int found = 0;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-15, -3, -15), center.offset(15, 5, 15))) {
            if (level.getBlockEntity(p) instanceof com.faceless.block.MissingPosterBlockEntity poster) {
                helper.assertTrue(poster.getName().equals("Alex"), "the poster should carry the missing player's name");
                found++;
            }
        }
        helper.assertTrue(found == placed, "every poster placed should be there, found " + found + " of " + placed);
        // The photo: the missing player's own profile (and so their face) is kept with the poster.
        var poster = new com.faceless.block.MissingPosterBlockEntity(center,
                com.faceless.registry.ModBlocks.MISSING_POSTER.get().defaultBlockState());
        java.util.UUID bobId = java.util.UUID.randomUUID();
        poster.setMissing(new com.mojang.authlib.GameProfile(bobId, "Bob"));
        var tag = poster.saveWithoutMetadata(level.registryAccess());
        var copy = new com.faceless.block.MissingPosterBlockEntity(center,
                com.faceless.registry.ModBlocks.MISSING_POSTER.get().defaultBlockState());
        copy.loadWithComponents(tag, level.registryAccess());
        helper.assertTrue(copy.getName().equals("Bob"), "the name should be saved");
        helper.assertTrue(copy.getProfile() != null && bobId.equals(copy.getProfile().gameProfile().getId()),
                "whose face it is should be saved");

        helper.assertTrue(com.faceless.haunt.Proxy.gearWear(0) == 0 && com.faceless.haunt.Proxy.gearWear(3) == 1
                && com.faceless.haunt.Proxy.gearWear(7) == 2, "gear wears at 3 and 7 jobs");
        ServerPlayer player = mock(helper);
        player.getInventory().add(new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        data.missionsDone = 7;
        com.faceless.haunt.Proxy.ageGear(player, data);
        int slot = player.getInventory().findSlotMatchingItem(new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        ItemStack mask = slot >= 0 ? player.getInventory().getItem(slot) : player.getInventory().items.stream()
                .filter(st -> st.is(com.faceless.registry.ModItems.MASK.get())).findFirst().orElse(ItemStack.EMPTY);
        helper.assertTrue(com.faceless.item.HoodItem.wear(mask) == 2, "after 7 jobs the mask is marked");

        helper.assertTrue(com.faceless.config.FacelessConfig.RARITY.getPath().contains("eventSpacing"), "setting names are neutral");
        helper.assertTrue(com.faceless.config.FacelessConfig.ENDINGS.getPath().contains("finale"), "setting names are neutral");
        helper.succeed();
    }

    /** He learns your places (and forgets the ones you stop visiting); voice echoes are off by default and kept briefly. */
    @GameTest(template = "empty")
    public static void habitsAndEchoes(GameTestHelper helper) {
        var data = new com.faceless.haunt.HauntData();
        BlockPos base = new BlockPos(100, 64, -40), mine = new BlockPos(130, 20, -10);
        helper.assertTrue(com.faceless.haunt.Habits.center(com.faceless.haunt.Habits.key(base)).distSqr(base) < 64,
                "a cell's centre should be near where you were");
        helper.assertTrue(!com.faceless.haunt.Habits.knowsAny(data), "a newcomer has no places yet");
        data.habits.put(com.faceless.haunt.Habits.key(base), 3000);
        data.habits.put(com.faceless.haunt.Habits.key(mine), 900);
        data.habits.put(com.faceless.haunt.Habits.key(new BlockPos(0, 64, 0)), 100); // just passing through
        helper.assertTrue(com.faceless.haunt.Habits.knowsAny(data), "after 10 minutes somewhere, it's yours");
        BlockPos fav = com.faceless.haunt.Habits.favouriteNear(data, new BlockPos(110, 64, -30), 80);
        helper.assertTrue(fav != null && fav.distSqr(base) < 64, "the base is the favourite place nearby");
        helper.assertTrue(com.faceless.haunt.Habits.favouriteNear(data, new BlockPos(0, 64, 0), 30) == null,
                "a place you only passed through doesn't count");
        var reg = helper.getLevel().registryAccess();
        var loaded = new com.faceless.haunt.HauntData();
        loaded.deserializeNBT(reg, data.serializeNBT(reg));
        helper.assertTrue(loaded.habits.equals(data.habits), "his knowledge of your places is saved");

        helper.assertTrue(com.faceless.voice.VoiceHandler.echoesOn(), "voice clips are used unless the server owner turns them off");
        short[] second = new short[com.faceless.voice.VoiceAudio.RATE];
        short[] echoed = com.faceless.voice.VoiceAudio.distort(second, 1);
        helper.assertTrue(echoed.length > second.length, "echoes are slowed down and trail off");
        java.util.UUID me = java.util.UUID.randomUUID(), friend = java.util.UUID.randomUUID();
        long nowMs = System.currentTimeMillis();
        for (int i = 0; i < 9; i++) com.faceless.voice.VoiceHandler.remember(new com.faceless.voice.VoiceHandler.Clip(friend, "Friend", second, nowMs));
        com.faceless.voice.VoiceHandler.remember(new com.faceless.voice.VoiceHandler.Clip(me, "Me", second, nowMs - 3 * 60 * 60 * 1000L));
        var rand = net.minecraft.util.RandomSource.create(3);
        var clip = com.faceless.voice.VoiceHandler.pickClip(me, rand, nowMs);
        helper.assertTrue(clip != null && clip.speaker().equals(friend), "an echo should be a friend's voice (your own old clip has expired)");
        com.faceless.voice.VoiceHandler.forgetClips(friend);
        helper.assertTrue(com.faceless.voice.VoiceHandler.pickClip(me, rand, nowMs) == null, "forgotten clips are gone; expired ones too");
        com.faceless.voice.VoiceHandler.forgetAllClips();
        helper.succeed();
    }

    /** The dread director, his counters to your safe habits, and noise. */
    @GameTest(template = "empty")
    public static void dreadAdaptNoise(GameTestHelper helper) {
        // Tension decides how bold a scare may be.
        helper.assertTrue(com.faceless.haunt.Dread.allowed(com.faceless.haunt.ScareKind.FOOTSTEPS, 0f), "calm: sounds are fine");
        helper.assertTrue(!com.faceless.haunt.Dread.allowed(com.faceless.haunt.ScareKind.TORCHES, 10f), "calm: no snuffed torches yet");
        helper.assertTrue(com.faceless.haunt.Dread.allowed(com.faceless.haunt.ScareKind.TORCHES, 90f), "high tension: anything");
        helper.assertTrue(com.faceless.haunt.Dread.sightingFactor(new com.faceless.haunt.HauntData()) > 1.0, "calm: he takes his time");

        // Never the same scare twice in a row.
        var data = new com.faceless.haunt.HauntData();
        data.tension = 0f;
        var rand = net.minecraft.util.RandomSource.create(5);
        var last = com.faceless.haunt.ScareKind.FOOTSTEPS;
        for (int i = 0; i < 40; i++) {
            var kind = com.faceless.haunt.Torment.pickForTest(data, 3, Him.Tier.WARY, false, rand);
            helper.assertTrue(kind != last, "the same scare came twice in a row: " + kind);
            helper.assertTrue(kind.clientSide, "while calm, only sounds: " + kind);
            com.faceless.haunt.Dread.remember(data, kind);
            last = kind;
        }

        // A real encounter releases the tension and starts a breather.
        ServerPlayer player = mock(helper);
        var pd = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        pd.tension = 80f;
        com.faceless.haunt.Dread.peak(player, pd, 1000);
        helper.assertTrue(pd.tension == 0f && com.faceless.haunt.Dread.resting(pd, 1001), "after he's seen: quiet for a while");

        // He spots your safe habit.
        var h = new com.faceless.haunt.HauntData();
        helper.assertTrue(com.faceless.haunt.Adapt.strategy(h) == com.faceless.haunt.Adapt.Strategy.NONE, "no habit yet");
        h.nightInside = 2000; h.nightOutside = 100;
        helper.assertTrue(com.faceless.haunt.Adapt.strategy(h) == com.faceless.haunt.Adapt.Strategy.HIDER, "always indoors at night");
        h = new com.faceless.haunt.HauntData();
        h.litSeconds = 1800; h.darkSeconds = 100;
        helper.assertTrue(com.faceless.haunt.Adapt.strategy(h) == com.faceless.haunt.Adapt.Strategy.LIGHTER, "always in the light");
        h = new com.faceless.haunt.HauntData();
        h.woodsSeconds = 20; h.openSeconds = 2000;
        helper.assertTrue(com.faceless.haunt.Adapt.strategy(h) == com.faceless.haunt.Adapt.Strategy.AVOIDER, "never near trees");
        h = new com.faceless.haunt.HauntData();
        h.lookAways = 6; h.stares = 1;
        helper.assertTrue(com.faceless.haunt.Adapt.strategy(h) == com.faceless.haunt.Adapt.Strategy.LOOKER_AWAY, "always looks away");

        // Noise: enough of it and he comes to look, sooner than planned, then not again for a long while.
        pd.nextSighting = 1_000_000;
        pd.breatherUntil = 0;
        com.faceless.haunt.Noise.alert(player, pd, 5000);
        helper.assertTrue(pd.nextSighting < 6000 && pd.nextAlert > 5000 + com.faceless.haunt.HauntData.DAY, "he heard you: he's coming soon");

        var reg = helper.getLevel().registryAccess();
        h.tension = 42f;
        h.recentScares = "KNOCK,DOOR";
        var loaded = new com.faceless.haunt.HauntData();
        loaded.deserializeNBT(reg, h.serializeNBT(reg));
        helper.assertTrue(loaded.tension == 42f && loaded.lookAways == 6 && loaded.recentScares.equals("KNOCK,DOOR"), "all of it is saved");
        helper.succeed();
    }



    /** The animals stop, turn and stare, then go back to normal. */
    // Staged in its own space, on its own floor, in a batch of its own. Mock players appear by the world spawn,
    // where other tests (and earlier runs: the test world is kept) leave floors, chests and logs that can block
    // an animal's view of the player, or even surround its head.
    @GameTest(template = "empty", timeoutTicks = 220, batch = "watchers")
    public static void watchingMobs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (BlockPos p : BlockPos.betweenClosed(-3, 0, 1, 3, 3, 3)) { // beside the structure block, not on it
            level.setBlockAndUpdate(helper.absolutePos(p), (p.getY() == 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        ServerPlayer player = mock(helper);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 2.5));
        player.moveTo(at.x, at.y, at.z, 0f, 0f);
        var a = helper.spawn(net.minecraft.world.entity.EntityType.COW, new net.minecraft.world.phys.Vec3(3.5, 1, 2.5));
        var b = helper.spawn(net.minecraft.world.entity.EntityType.SHEEP, new net.minecraft.world.phys.Vec3(-2.5, 1, 3.5));
        helper.assertTrue(com.faceless.haunt.Watchers.start(player), "two animals should be enough to stare");
        helper.assertTrue(a.isNoAi() && b.isNoAi(), "they freeze");
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(!a.isNoAi() && !b.isNoAi(), "and go back to normal");
            helper.assertTrue(!a.getTags().contains("aw_still"), "no trace left");
            helper.succeed();
        });
    }

    /** Nothing kills him: not weapons, not /kill, not the void, not zeroed health. Touching him still sends him away. */
    @GameTest(template = "empty")
    public static void immortal(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        var level = helper.getLevel();
        var sources = level.damageSources();
        com.faceless.entity.FacelessEntity him = com.faceless.registry.ModEntities.FACELESS.get().create(level);
        helper.assertTrue(him != null, "he exists");
        him.moveTo(player.getX() + 2, player.getY(), player.getZ(), 0f, 0f);
        him.init(player, 2);
        level.addFreshEntity(him);
        java.util.function.Supplier<Boolean> fine = () -> him.isAlive() && !him.isRemoved() && !him.isDeadOrDying()
                && him.getHealth() == him.getMaxHealth();
        helper.assertTrue(!him.hurt(sources.genericKill(), Float.MAX_VALUE) && fine.get(), "/kill's damage does nothing");
        helper.assertTrue(!him.hurt(sources.fellOutOfWorld(), 1000f) && fine.get(), "the void's damage does nothing");
        helper.assertTrue(!him.hurt(sources.magic(), 1000f) && fine.get(), "magic does nothing");
        him.kill();
        helper.assertTrue(fine.get(), "kill() does nothing");
        him.setHealth(0f);
        helper.assertTrue(fine.get(), "his health can't be set to zero");
        him.remove(net.minecraft.world.entity.Entity.RemovalReason.KILLED);
        helper.assertTrue(fine.get(), "he can't be removed as killed");
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(),
                "kill @e[type=faceless:faceless]");
        helper.assertTrue(fine.get(), "the /kill command does nothing");
        ServerPlayer stranger = mock(helper);
        helper.assertTrue(!him.hurt(sources.playerAttack(stranger), 20f) && fine.get(), "a stranger's blow does nothing");

        // During a kill, nothing interrupts him; not even the one he's holding.
        com.faceless.entity.FacelessEntity executioner = com.faceless.registry.ModEntities.FACELESS.get().create(level);
        executioner.moveTo(player.getX() - 2, player.getY(), player.getZ(), 0f, 0f);
        executioner.init(player, 3);
        executioner.setExecutioner(true);
        level.addFreshEntity(executioner);
        executioner.hurt(sources.playerAttack(player), 20f);
        helper.assertTrue(!executioner.isRemoved(), "the executioner can't be sent away");

        // The one he haunts can still make him leave by touching him (he's gone, not dead).
        him.hurt(sources.playerAttack(player), 1f);
        helper.assertTrue(him.isRemoved() && him.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.DISCARDED,
                "touched, he leaves");
        helper.assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.DARKNESS), "and you pay for it");
        executioner.discard();
        helper.succeed();
    }

    /** /faceless scare cheesepull <player>: he comes up behind that player and tears them in half. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "cheesepull") // apart from tornInHalf: mock players share one identity
    public static void cheesepullCommand(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        BlockPos floor = player.blockPosition().below();
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            BlockPos f = floor.offset(dx, 0, dz);
            if (helper.getLevel().getBlockState(f).isAir()) helper.getLevel().setBlockAndUpdate(f, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        }
        var server = helper.getLevel().getServer();
        int ran;
        try {
            ran = server.getCommands().getDispatcher().execute("faceless scare cheesepull " + player.getGameProfile().getName(),
                    server.createCommandSourceStack().withSuppressedOutput());
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new net.minecraft.gametest.framework.GameTestAssertException("command failed: " + e.getMessage());
        }
        helper.assertTrue(ran == 1, "the command should send him");
        // (1 means he was sent. The tearing itself is checked by tornInHalf; mock players all share one name,
        // so which of them the name picks here isn't reliable.) Wait until it's over, so it can't reach
        // into the tests that run after this one.
        helper.runAfterDelay(150, helper::succeed);
    }

    /** He gets to the chest you're about to open first: inside, a book in his hand, about you. */
    // In its own space and batch, like watchingMobs: by the world spawn, signs and chests left by other tests and
    // earlier runs can be what you're looking at instead of this chest.
    @GameTest(template = "empty", batch = "noteplace")
    public static void noteInChest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (BlockPos p : BlockPos.betweenClosed(-1, 0, 1, 1, 3, 3)) { // beside the structure block, not on it
            level.setBlockAndUpdate(helper.absolutePos(p), (p.getY() == 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        ServerPlayer player = mock(helper);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 1.5));
        player.moveTo(at.x, at.y, at.z);
        BlockPos chestPos = player.blockPosition().offset(0, 0, 2);
        helper.getLevel().setBlockAndUpdate(chestPos.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        helper.getLevel().setBlockAndUpdate(chestPos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getLevel().getBlockEntity(chestPos);
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 23));
        player.moveTo(player.getX(), player.getY(), player.getZ(), 0f, 30f); // facing it, looking down at it
        helper.assertTrue(com.faceless.haunt.Notes.forceNext(player), "he should find the chest you're looking at");
        net.minecraft.world.item.ItemStack book = net.minecraft.world.item.ItemStack.EMPTY;
        for (int i = 0; i < chest.getContainerSize(); i++) if (chest.getItem(i).is(net.minecraft.world.item.Items.WRITTEN_BOOK)) book = chest.getItem(i);
        helper.assertTrue(!book.isEmpty(), "a book waiting inside");
        var content = book.get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT);
        helper.assertTrue(content != null && !content.pages().isEmpty(), "with his writing in it");
        helper.assertTrue(chest.getItem(0).getCount() == 23, "your things left alone");
        helper.succeed();
    }

    /** Proxy work: signs and nailed pages put up near a village count; the same far from anyone doesn't. */
    // In its own space, like watchingMobs: by the world spawn, earlier runs' signs take the spots, and a villager
    // left there by a failed run counts as people nearby in every run after.
    @GameTest(template = "empty", batch = "proxyplace")
    public static void proxyPostsNearPeople(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        var stand = helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 1, 4.5)); // its 7x7 floor stays clear of the structure block
        player.moveTo(stand.x, stand.y, stand.z);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        // Mock players appear near the middle of the world, among other tests' villagers: bring this one here.
        BlockPos here = helper.absolutePos(new BlockPos(2, 1, 2));
        player.moveTo(here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0f, 0f);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get())); // masked, or it doesn't count
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = helper.getLevel().getServer().overworld().getGameTime();
        com.faceless.haunt.Proxy.become(player, data, now);
        BlockPos floor = player.blockPosition().below();
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            helper.getLevel().setBlockAndUpdate(floor.offset(dx, 0, dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            for (int dy = 1; dy <= 3; dy++) helper.getLevel().setBlockAndUpdate(floor.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        }
        java.util.function.BiConsumer<net.minecraft.world.item.Item, BlockPos> place = (item, at) -> {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(item));
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at).add(0, 0.5, 0),
                    net.minecraft.core.Direction.UP, at, false);
            player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        };
        // Nobody around: doesn't count.
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.POST_SIGNS);
        place.accept(net.minecraft.world.item.Items.OAK_SIGN, floor.offset(1, 0, 0));
        helper.assertTrue(data.missionProgress == 0, "a sign in the middle of nowhere doesn't count: " + data.missionProgress);
        // A villager nearby: counts.
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(helper.getLevel());
        villager.moveTo(player.getX() + 10, player.getY(), player.getZ());
        villager.setNoAi(true);
        helper.getLevel().addFreshEntity(villager);
        place.accept(net.minecraft.world.item.Items.OAK_SIGN, floor.offset(-1, 0, 0));
        helper.assertTrue(data.missionProgress == 1, "a sign near a villager counts: " + data.missionProgress);
        // Nailed pages, the same.
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.NAIL_PAGES);
        BlockPos wall = floor.offset(0, 1, 2);
        helper.getLevel().setBlockAndUpdate(wall, net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(com.faceless.registry.ModBlocks.NAILED_PAGES.get().asItem()));
        var side = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(wall).add(0, 0, -0.5),
                net.minecraft.core.Direction.NORTH, wall, false);
        player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, side));
        helper.assertTrue(data.missionProgress == 1, "nailed pages near a villager count: " + data.missionProgress);
        villager.discard();
        // Your own bed counts too.
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.POST_SIGNS);
        player.setRespawnPosition(helper.getLevel().dimension(), floor.offset(3, 1, 3), 0f, true, false);
        place.accept(net.minecraft.world.item.Items.OAK_SIGN, floor.offset(2, 0, 0));
        helper.assertTrue(data.missionProgress == 1, "a sign near your own bed counts: " + data.missionProgress);
        helper.succeed();
    }

    /**
     * Asked for by command, every scare happens: here, in an empty place by day, with no chests, doors,
     * torches, trees, animals or far-away friends to use.
     */
    @GameTest(template = "empty", batch = "forcedscares", timeoutTicks = 100)
    public static void forcedScaresAlwaysWork(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        BlockPos here = helper.absolutePos(new BlockPos(2, 1, 2));
        player.moveTo(here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0f, 0f);
        for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) {
            helper.getLevel().setBlockAndUpdate(here.offset(dx, -1, dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        }
        helper.getLevel().setDayTime(6000); // noon
        var server = helper.getLevel().getServer();
        // (Straight to this player: mock players all share one name, so a command by name could pick another.)
        for (com.faceless.haunt.ScareKind kind : com.faceless.haunt.ScareKind.values()) {
            helper.assertTrue(com.faceless.haunt.Torment.trigger(player, kind, 2, true), kind + " should always work when asked for");
        }
        for (var level : server.getAllLevels()) { // don't leave fake friends or watching animals around for later tests
            for (var e : level.getAllEntities()) {
                if (e instanceof com.faceless.entity.DoppelgangerEntity || e instanceof net.minecraft.world.entity.animal.Animal) e.discard();
            }
        }
        helper.succeed();
    }

    /** He tears someone in half: they die, two halves are left, and blood stains the ground, then dries. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void tornInHalf(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        BlockPos floor = player.blockPosition().below();
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            BlockPos f = floor.offset(dx, 0, dz);
            if (helper.getLevel().getBlockState(f).isAir()) helper.getLevel().setBlockAndUpdate(f, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        }
        player.getInventory().items.set(2, new ItemStack(Items.DIAMOND_PICKAXE));
        player.getInventory().armor.set(3, new ItemStack(Items.IRON_HELMET));
        // (remains holding someone's things are kept with the world: none left over from an earlier run)
        for (var old : helper.getLevel().getEntitiesOfClass(com.faceless.entity.RemainsEntity.class, player.getBoundingBox().inflate(12))) old.discard();
        helper.assertTrue(com.faceless.haunt.Butcher.tear(player), "he should appear behind them");
        helper.runAfterDelay(40, () -> helper.assertTrue(player.isAlive(), "he takes his time"));
        helper.runAfterDelay(110, () -> {
            helper.assertTrue(player.isDeadOrDying(), "torn in half is fatal");
            var area = player.getBoundingBox().inflate(8);
            int halves = helper.getLevel().getEntitiesOfClass(com.faceless.entity.RemainsEntity.class, area).size();
            helper.assertTrue(halves == 2, "two halves: " + halves);
            // what they had is on what's left of them, where they had it (not scattered on the ground)
            boolean pick = false, helmet = false;
            for (var piece : helper.getLevel().getEntitiesOfClass(com.faceless.entity.RemainsEntity.class, area)) {
                if (piece.items.getItem(com.faceless.death.Corpses.bodySlot(2)).is(Items.DIAMOND_PICKAXE)) pick = true;
                if (piece.items.getItem(com.faceless.death.Corpses.bodySlot(39)).is(Items.IRON_HELMET)) helmet = true;
            }
            helper.assertTrue(pick && helmet, "their things are in their remains, as they had them: " + pick + " " + helmet);
            int stains = 0;
            for (BlockPos p : BlockPos.betweenClosed(floor.offset(-6, -2, -6), floor.offset(6, 3, 6))) {
                if (helper.getLevel().getBlockState(p).is(com.faceless.registry.ModBlocks.BLOOD.get())) stains++;
            }
            helper.assertTrue(stains >= 5, "blood on the ground: " + stains);
            helper.succeed();
        });
    }

    /** Someone he hates still gets answered (he doesn't go quiet on them), and it's ugly; a real apology he hears out. */
    @GameTest(template = "empty")
    public static void hatedStillAnswered(GameTestHelper helper) {
        var r = net.minecraft.util.RandomSource.create(5);
        java.util.Set<String> said = new java.util.HashSet<>();
        for (String m : new String[] {"hello", "what do you want", "you're pathetic", "fuck you slender", "leave me alone", "nice weather"}) {
            String a = FallbackReplies.reply(m, Him.Tier.HOSTILE, "Sam", r);
            helper.assertTrue(a != null && !a.isBlank() && a.equals(a.toLowerCase(java.util.Locale.ROOT)), "an answer to '" + m + "': " + a);
            said.add(a);
        }
        helper.assertTrue(said.size() >= 5, "not the same line over and over: " + said.size());
        helper.assertTrue(said.stream().anyMatch(a -> a.contains("you")), "aimed at them");
        String cold = FallbackReplies.reply("hello", Him.Tier.values()[0] == Him.Tier.HOSTILE ? Him.Tier.values()[1] : Him.Tier.values()[0], "Sam", r);
        helper.assertTrue(cold != null && !cold.isBlank(), "and others get their usual answers");
        helper.succeed();
    }

    /** His words are a plain grey chat line; after he speaks, what you type goes only to him for a while. */
    @GameTest(template = "empty")
    public static void talkingInChat(GameTestHelper helper) {
        var line = Him.line("you came back.");
        helper.assertTrue(line.getString().equals("you came back."), "just his words, no name, no 'whispers to you'");
        helper.assertTrue(line.getStyle().getColor() != null && line.getStyle().getColor().getValue() == 0xAAAAAA, "in grey");
        ServerPlayer player = mock(helper);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        helper.assertTrue(!com.faceless.haunt.Correspondence.inConversation(player), "not talking to him yet");
        com.faceless.haunt.Correspondence.openConversation(player, data, helper.getLevel().getServer().overworld().getGameTime());
        helper.assertTrue(com.faceless.haunt.Correspondence.inConversation(player), "after he speaks, you're talking to him");
        helper.assertTrue(FallbackReplies.affectionDelta("hello") == 0, "small talk doesn't move him");
        helper.succeed();
    }

    private static short[] tone(int samples, int amplitude) {
        short[] pcm = new short[samples];
        for (int i = 0; i < samples; i++) pcm[i] = (short) (Math.sin(i * 2 * Math.PI * 220 / 48000.0) * amplitude);
        return pcm;
    }

    /** His mind: new topics read the right way; what he remembers is harmless and never repeated; his actions are gated. */
    @GameTest(template = "empty")
    public static void brainRules(GameTestHelper helper) {
        String[][] topics = {{"wyd", "DOING"}, {"what are you up to", "DOING"}, {"who are you", "NAME"}, {"can you die?", "IMMORTAL"},
                {"how do i kill you", "IMMORTAL"}, {"i'll kill you", "THREAT"}, {"how do i get out of the dead forest", "ESCAPE"},
                {"what happens when i get all eight pages", "LORE"}, {"leave my friend alone", "PROTECT"}, {"help me i'm lost", "HELP"},
                {"tell me a joke", "JOKE"}, {"what's your favourite colour", "FAVORITE"}, {"tell me about yourself", "ABOUT"},
                {"i hate you", "INSULT"}};
        for (String[] t : topics) {
            String got = FallbackReplies.topic(t[0]);
            helper.assertTrue(got.equals(t[1]), "'" + t[0] + "' should be " + t[1] + ", got " + got);
        }
        helper.assertTrue(!FallbackReplies.topic("i hate mondays").equals("INSULT"), "hating mondays isn't hating him");

        ServerPlayer player = mock(helper);
        helper.assertTrue("pet|biscuit|dog".equals(com.faceless.ai.Memories.learn(player, "my dog is called biscuit")), "learns pets");
        helper.assertTrue("name|sam".equals(com.faceless.ai.Memories.learn(player, "you can call me sam")), "learns names");
        helper.assertTrue(com.faceless.ai.Memories.learn(player, "i love your suit") == null, "'your suit' is not about them");
        helper.assertTrue(com.faceless.ai.Memories.learn(player, "i love 221b baker street lol") == null, "never an address");
        int before = com.faceless.ai.Memories.of(player).size();
        com.faceless.ai.Memories.keepFromAI(player, "their dog's name is biscuit");
        com.faceless.ai.Memories.keepFromAI(player, "they live at 42 elm road");
        helper.assertTrue(com.faceless.ai.Memories.of(player).size() == before,
                "no repeats and nothing personal: " + com.faceless.ai.Memories.of(player));
        com.faceless.ai.Memories.keepFromAI(player, "they collect seashells");
        helper.assertTrue(com.faceless.ai.Memories.of(player).size() == before + 1, "keeps new things");
        helper.assertTrue("sam".equals(com.faceless.ai.Memories.preferredName(player)), "calls them what they asked");

        // What he does: only actions he knows, and "none" is nothing.
        helper.assertTrue(!com.faceless.haunt.TalkActions.run(player, "explode"), "unknown actions do nothing");
        helper.assertTrue(!com.faceless.haunt.TalkActions.run(player, "none"), "none does nothing");
        helper.succeed();
    }

    /** Villagers: a name each; his villagers can't be hurt by anything but a player; killing one; their quests; the slow burn. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void villageRules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = mock(helper);
        com.faceless.haunt.HauntData d = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = level.getServer().overworld().getGameTime();

        // The slow burn: nothing until he has shown himself.
        d.firstTick = now;
        helper.assertTrue(!Correspondence.hasShownHimself(d, now), "a newcomer hasn't seen him: he says nothing");
        d.sightings = 1;
        helper.assertTrue(!Correspondence.hasShownHimself(d, now), "a sighting before his story has begun doesn't count");
        d.stageOverride = 1;
        helper.assertTrue(Correspondence.hasShownHimself(d, now), "once he's showing himself, he may speak");
        d.stageOverride = -1;
        d.sightings = 0;

        var v = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 2));
        v.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        level.addFreshEntity(v);
        var soul = com.faceless.village.Villagers.soul(v);
        helper.assertTrue(!soul.name.isEmpty() && soul.decided(), "every villager gets a name");
        String name = soul.name;
        helper.assertTrue(com.faceless.village.Villagers.soul(v).name.equals(name), "and keeps it");

        // One of his: nothing but a player hurts them.
        soul.kind = com.faceless.village.VillagerSoul.HIS;
        float hp = v.getHealth();
        v.hurt(level.damageSources().generic(), 5f);
        helper.assertTrue(v.getHealth() == hp, "his villagers shrug off anything but a player");

        // Their quest: fetch, and deliver.
        d.vqType = com.faceless.village.VillagerQuests.FETCH;
        d.vqItem = "minecraft:bone";
        d.vqCount = 3;
        d.vqFrom = v.getUUID();
        d.vqDeadline = now + 1000;
        helper.assertTrue(com.faceless.village.VillagerQuests.owesFetch(d, v), "the quest is theirs to collect");
        player.getInventory().add(new ItemStack(Items.BONE, 5));
        int emeraldsBefore = player.getInventory().countItem(Items.EMERALD);
        com.faceless.village.VillagerTalk.onChoice(player, v.getId(), "give"); // not talking to them: ignored
        helper.assertTrue(player.getInventory().countItem(Items.BONE) == 5, "no conversation, no delivery");

        // Killed by a player: the mask falls, he wants revenge, the village remembers who freed them.
        v.hurt(player.damageSources().playerAttack(player), 1000f);
        helper.assertTrue(!v.isAlive(), "a player can kill them");
        helper.assertTrue(d.vengeance, "he comes for you the next night");
        var masks = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, v.getBoundingBox().inflate(3),
                e -> e.getItem().is(com.faceless.registry.ModItems.MASK.get()));
        helper.assertTrue(!masks.isEmpty(), "his mask falls to the ground");
        var freed = com.faceless.village.VillageRecords.get(level.getServer()).freedNear(com.faceless.village.Villagers.center(v), 64);
        helper.assertTrue(freed != null && freed.name().equals(name), "the village remembers");
        helper.assertTrue(player.getInventory().countItem(Items.EMERALD) == emeraldsBefore, "no pay for undelivered work");
        d.vengeance = false;
        d.vqType = "";
        masks.forEach(net.minecraft.world.entity.Entity::discard);

        helper.assertTrue(com.faceless.village.Villagers.suspicion(d) == 0, "no suspicion to start with");
        d.suspicion = 30;
        helper.assertTrue(com.faceless.village.Villagers.suspicion(d) == 1, "suspected");
        d.suspicion = 70;
        helper.assertTrue(com.faceless.village.Villagers.suspicion(d) == 2, "sure");
        d.suspicion = 0;
        helper.succeed();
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
    /**
     * Blood: a big splatter lies across every block it reaches (each knowing where its middle is), it sits on the wall
     * it hit, it goes with the floor under it, a pool lands where blood already is, and it's never in the way: nothing
     * to bump into or aim at, nothing on maps.
     */
    @GameTest(template = "empty")
    public static void bloodSplatters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).above(24);
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-5, -1, -5), c.offset(5, 4, 5))) {
            level.setBlock(p, p.getY() == c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
        for (int dx = -5; dx <= 5; dx++) for (int dy = 0; dy <= 3; dy++) level.setBlock(c.offset(dx, dy, -4), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        var r = net.minecraft.util.RandomSource.create(5);

        helper.assertTrue(com.faceless.block.BloodBlock.floor(level, c, r, com.faceless.block.BloodBlockEntity.POOL, 0.5f, 0.5f, 0.3f, 3f,
                com.faceless.block.BloodBlockEntity.AS_IS), "the pool landed");
        int blocks = 0;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, 0, -3), c.offset(3, 0, 3))) {
            var be = com.faceless.block.BloodBlock.at(level, p);
            if (be == null) continue;
            blocks++;
            var s = be.splats().get(0);
            helper.assertTrue(s.kind() == com.faceless.block.BloodBlockEntity.POOL && s.onFloor(), "a pool, on the floor");
            helper.assertTrue(Math.abs(s.cx() - (0.5f - (p.getX() - c.getX()))) < 1e-4 && Math.abs(s.cy() - (0.5f - (p.getZ() - c.getZ()))) < 1e-4,
                    "each block knows where the middle of it is: " + p.subtract(c) + " " + s);
        }
        helper.assertTrue(blocks >= 4 && blocks <= 16, "a pool three blocks across lies over several blocks: " + blocks);

        var blood = level.getBlockState(c);
        helper.assertTrue(blood.is(com.faceless.registry.ModBlocks.BLOOD.get()), "blood where the pool's middle is");
        helper.assertTrue(blood.getShape(level, c).isEmpty() && blood.getCollisionShape(level, c).isEmpty()
                && blood.getVisualShape(level, c, net.minecraft.world.phys.shapes.CollisionContext.empty()).isEmpty(), "nothing to bump into or aim at");
        helper.assertTrue(blood.getMapColor(level, c) == net.minecraft.world.level.material.MapColor.NONE, "nothing on maps");
        helper.assertTrue(blood.getRenderShape() == net.minecraft.world.level.block.RenderShape.INVISIBLE, "no block model for map mods to draw");
        helper.assertTrue(blood.canBeReplaced(), "anything can be built over it");

        BlockPos front = c.offset(0, 2, -3);
        helper.assertTrue(com.faceless.block.BloodBlock.wall(level, front, net.minecraft.core.Direction.SOUTH, r, com.faceless.block.BloodBlockEntity.WALL,
                0.5f, 0.5f, 0.9f, com.faceless.block.BloodBlockEntity.MIRROR), "blood on the wall");
        var onWall = com.faceless.block.BloodBlock.at(level, front);
        helper.assertTrue(onWall != null && onWall.hasWall(net.minecraft.core.Direction.SOUTH), "it's on the wall's south face");
        helper.assertFalse(com.faceless.block.BloodBlock.wall(level, c.offset(0, 2, 0), net.minecraft.core.Direction.SOUTH, r,
                com.faceless.block.BloodBlockEntity.WALL, 0.5f, 0.5f, 0.6f, com.faceless.block.BloodBlockEntity.AS_IS), "no wall, no blood on it");

        // the floor goes: so does the blood that was on it
        level.setBlockAndUpdate(c.below(), Blocks.AIR.defaultBlockState());
        helper.assertTrue(level.getBlockState(c).isAir(), "blood with nothing under it goes");
        level.setBlockAndUpdate(c.below(), Blocks.STONE.defaultBlockState());

        // a body falls where it was hit: its pool lands on the blood already there
        BlockPos spot = c.offset(2, 0, 2);
        com.faceless.block.BloodBlock.floor(level, spot, r, com.faceless.block.BloodBlockEntity.SPRAY, 0.5f, 0.5f, 0f, 1f,
                com.faceless.block.BloodBlockEntity.AS_IS);
        var cow = net.minecraft.world.entity.EntityType.COW.create(level);
        helper.assertTrue(cow != null, "a cow");
        cow.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0f, 0f);
        com.faceless.death.Bleeding.pool(level, cow);
        var here = com.faceless.block.BloodBlock.at(level, spot);
        helper.assertTrue(here != null && here.has(com.faceless.block.BloodBlockEntity.POOL, com.faceless.block.BloodBlockEntity.FLOOR),
                "the pool lands on the spray already there");
        helper.succeed();
    }
    /**
     * Ragdolls: a body falls (on the server, so everyone sees the same) and comes to rest lying on the floor, not
     * through it; its hitbox follows it; a hanged body stays hanging; what's saved is the pose everyone saw.
     */
    @GameTest(template = "empty", timeoutTicks = 240)
    public static void ragdollsFall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).above(30);
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-5, -1, -5), c.offset(5, 5, 5))) {
            level.setBlock(p, p.getY() == c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
        // (the test server only keeps the test's own chunk running: bodies over a chunk border wouldn't move at all)
        var chunks = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(c.offset(-6, 0, -6)),
                new net.minecraft.world.level.ChunkPos(c.offset(6, 0, 6))).toList();
        for (var ch : chunks) level.setChunkForced(ch.x, ch.z, true);
        var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        helper.assertTrue(zombie != null, "a zombie");
        zombie.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 30f, 0f);
        zombie.setYBodyRot(30f);
        level.addFreshEntity(zombie);
        zombie.kill();
        // two cows, struck from either side: each goes over onto a side, on the ground, not into it
        java.util.List<net.minecraft.world.entity.animal.Cow> cows = new java.util.ArrayList<>();
        for (int side = -1; side <= 1; side += 2) {
            var cow = net.minecraft.world.entity.EntityType.COW.create(level);
            helper.assertTrue(cow != null, "a cow");
            cow.moveTo(c.getX() + 0.5 + side * 2.5, c.getY(), c.getZ() - 2.5, 0f, 0f);
            cow.setYBodyRot(0f);
            level.addFreshEntity(cow);
            cows.add(cow);
        }
        var hitter = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        helper.assertTrue(hitter != null, "something to hit them");
        hitter.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 2.5, 0f, 0f);
        for (var cow : cows) cow.hurt(level.damageSources().mobAttack(hitter), 1000f);
        // a spider (flat: it goes over onto its back) and a pig (square: it mustn't rock back onto its feet)
        var spider = net.minecraft.world.entity.EntityType.SPIDER.create(level);
        var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
        helper.assertTrue(spider != null && pig != null, "a spider and a pig");
        spider.moveTo(c.getX() - 2.5, c.getY(), c.getZ() + 2.5, 0f, 0f);
        pig.moveTo(c.getX() + 1.5, c.getY(), c.getZ() + 3.2, 90f, 0f);
        pig.setYBodyRot(90f);
        level.addFreshEntity(spider);
        level.addFreshEntity(pig);
        spider.kill();
        pig.kill();
        var hanged = com.faceless.entity.CorpseEntity.create(level);
        hanged.setLooks(com.faceless.death.BodyLooks.person("steve", false, ""));
        hanged.moveTo(c.getX() + 3.5, c.getY() + 0.6, c.getZ() + 0.5, 0f, 0f);
        hanged.setLie(com.faceless.entity.CorpseEntity.Lie.HANGING);
        hanged.setPreserved(true);
        level.addFreshEntity(hanged);

        helper.runAfterDelay(160, () -> {
            var bodies = level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, new net.minecraft.world.phys.AABB(c).inflate(4),
                    b -> b.kind().equals("minecraft:zombie"));
            helper.assertTrue(bodies.size() == 1, "the zombie left a body: " + bodies.size());
            var body = bodies.get(0);
            helper.assertTrue(body.ragdoll() != null && body.ragdoll().asleep(), "it has come to rest");
            double[][] p = com.faceless.death.Ragdoll.points(body.poseInfo());
            helper.assertTrue(p != null && p[0].length == 9, "a person-shaped ragdoll");
            double floor = c.getY(), highest = -1e9, lowest = 1e9;
            for (int i = com.faceless.death.Ragdoll.HIP_L; i <= com.faceless.death.Ragdoll.HEAD; i++) highest = Math.max(highest, p[1][i]);
            for (int i = 0; i < 9; i++) lowest = Math.min(lowest, p[1][i]);
            helper.assertTrue(highest < floor + 0.5, "lying down, not standing: its chest and head are " + (highest - floor) + " up");
            helper.assertTrue(lowest > floor - 0.03, "on the floor, not through it: " + (lowest - floor));
            double cx = 0, cz = 0;
            for (int i = 0; i < 9; i++) { cx += p[0][i] / 9; cz += p[2][i] / 9; }
            helper.assertTrue(Math.abs(body.getX() - cx) < 0.2 && Math.abs(body.getZ() - cz) < 0.2, "its hitbox is where it lies");

            var cowBodies = level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, new net.minecraft.world.phys.AABB(c).inflate(5),
                    b -> b.kind().equals("minecraft:cow"));
            if (cowBodies.size() != 2) {
                var near = level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, new net.minecraft.world.phys.AABB(c).inflate(16), b -> true);
                StringBuilder sb = new StringBuilder();
                for (var b : near) sb.append(b.kind()).append(" at ").append(b.blockPosition().subtract(c)).append("; ");
                for (var cow : cows) sb.append("cow alive=").append(cow.isAlive()).append(" removed=").append(cow.getRemovalReason()).append("; ");
                helper.fail("both cows left bodies: " + cowBodies.size() + " — " + sb);
            }
            for (var cowBody : cowBodies) {
                double[][] q = com.faceless.death.Ragdoll.points(cowBody.poseInfo());
                helper.assertTrue(q != null && q[0].length == 8, "a box");
                double low = 1e9, high = -1e9;
                for (int i = 0; i < 8; i++) { low = Math.min(low, q[1][i]); high = Math.max(high, q[1][i]); }
                helper.assertTrue(low > floor - 0.03, "a cow on the ground, not sunk into it: " + (low - floor));
                helper.assertTrue(high < floor + 1.15, "a cow over on its side, not standing: " + (high - floor));
                helper.assertTrue(cowBody.getLightProbePosition(1f).y > floor, "lit from above the ground");
            }
            // (which way a creature's box is up: 1 on its feet, 0 on its side, -1 on its back)
            java.util.function.Function<com.faceless.entity.CorpseEntity, Double> upright = b -> {
                double[][] q = com.faceless.death.Ragdoll.points(b.poseInfo());
                double ux = 0, uy = 0, uz = 0;
                for (int i = 0; i < 8; i++) {
                    double su = (i & 2) != 0 ? 1 : -1;
                    ux += su * q[0][i]; uy += su * q[1][i]; uz += su * q[2][i];
                }
                return uy / Math.sqrt(ux * ux + uy * uy + uz * uz);
            };
            var spiderBodies = level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, new net.minecraft.world.phys.AABB(c).inflate(5),
                    b -> b.kind().equals("minecraft:spider"));
            helper.assertTrue(spiderBodies.size() == 1, "the spider left a body");
            helper.assertTrue(upright.apply(spiderBodies.get(0)) < -0.8, "the spider's on its back: " + upright.apply(spiderBodies.get(0)));
            double[][] sq = com.faceless.death.Ragdoll.points(spiderBodies.get(0).poseInfo());
            double sLow = 1e9;
            for (int i = 0; i < 8; i++) sLow = Math.min(sLow, sq[1][i]);
            helper.assertTrue(sLow > floor - 0.03 && sLow < floor + 0.1, "on the ground: " + (sLow - floor));
            var pigBodies = level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, new net.minecraft.world.phys.AABB(c).inflate(5),
                    b -> b.kind().equals("minecraft:pig"));
            helper.assertTrue(pigBodies.size() == 1, "the pig left a body");
            helper.assertTrue(Math.abs(upright.apply(pigBodies.get(0))) < 0.5, "the pig's over on its side: " + upright.apply(pigBodies.get(0)));

            double[][] h = com.faceless.death.Ragdoll.points(hanged.poseInfo());
            helper.assertTrue(h != null && h[1][com.faceless.death.Ragdoll.HEAD] > floor + 1.8, "the hanged body still hangs");
            helper.assertTrue(h[1][com.faceless.death.Ragdoll.FOOT_L] > floor + 0.1, "its feet off the ground");
            helper.assertTrue(h[1][com.faceless.death.Ragdoll.HEAD] > h[1][com.faceless.death.Ragdoll.FOOT_L] + 1, "hanged by the neck: head up");

            var saved = new net.minecraft.nbt.CompoundTag();
            body.saveWithoutId(saved);
            double[][] again = com.faceless.death.Ragdoll.points(saved.getCompound("Ragdoll"));
            for (int k = 0; k < 3; k++) for (int i = 0; i < 9; i++) {
                helper.assertTrue(Math.abs(again[k][i] - p[k][i]) < 1e-6, "saved as everyone saw it");
            }
            var reloaded = com.faceless.death.Ragdoll.load(saved.getCompound("Ragdoll"), body.getYRot());
            helper.assertTrue(reloaded != null && reloaded.asleep() && !reloaded.held(), "and comes back the same, at rest");
            helper.succeed(); // (its chunks stay loaded: tests alongside may be using them too)
        });
    }

    /** An empty room at {@code c}: stone floor below, stone ceiling {@code height} up. */
    private static void room(ServerLevel level, BlockPos c, int height) {
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-4, -1, -4), c.offset(4, height, 4))) {
            boolean shell = p.getY() == c.getY() - 1 || p.getY() == c.getY() + height;
            level.setBlock(p, shell ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /**
     * Bodies can be carried: lifted over a shoulder (slower), put on a meat hook, bled into a cauldron under it a level
     * at a time till it's pale; a bottle takes a level out, a bucket only a full one; take the hook away and it falls.
     */
    @GameTest(template = "empty")
    public static void carryAndHook(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).above(40);
        room(level, c, 4);
        BlockPos hook = c.above(3);
        level.setBlock(hook, com.faceless.registry.ModBlocks.MEAT_HOOK.get().defaultBlockState(), 3);
        level.setBlock(c, Blocks.CAULDRON.defaultBlockState(), 3);
        helper.assertTrue(level.getBlockState(hook).is(com.faceless.registry.ModBlocks.MEAT_HOOK.get()), "a hook on the ceiling");
        ServerPlayer player = mock(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 1.5, 180f, 0f);
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        villager.moveTo(c.getX() + 1.5, c.getY(), c.getZ() + 1.5, 0f, 0f);
        var body = com.faceless.death.Corpses.bodyOf(villager);
        level.addFreshEntity(body);
        helper.assertTrue(body.blood() == 3, "a villager has a cauldron's worth of blood");

        helper.assertTrue(!com.faceless.death.Carrying.tryPickUp(player, body), "lifting takes a sneak");
        player.setShiftKeyDown(true);
        helper.assertTrue(com.faceless.death.Carrying.tryPickUp(player, body) && body.carried() && body.carrier() == player, "lifted");
        helper.assertTrue(com.faceless.death.Carrying.carried(player) == body, "carrying it");
        var speed = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        helper.assertTrue(speed.getValue() < speed.getBaseValue() - 1e-6, "slower while carrying");
        body.tick();
        helper.assertTrue(body.distanceTo(player) < 1.5, "it rides along");
        player.setShiftKeyDown(false);

        helper.assertTrue(com.faceless.death.Carrying.hook(player, hook), "hung on the hook");
        helper.assertTrue(body.lie() == com.faceless.entity.CorpseEntity.Lie.HOOKED && hook.equals(body.anchor()) && !body.carried(), "on the hook");
        helper.assertTrue(Math.abs(speed.getValue() - speed.getBaseValue()) < 1e-6, "not slowed any more");
        // it only bleeds once it's cut: an empty hand searches it, a blade cuts it
        helper.assertTrue(!body.cut() && !com.faceless.death.Corpses.interact(player, body) && !body.cut(), "not cut by hand");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.faceless.registry.ModItems.KNIFE.get()));
        helper.assertTrue(com.faceless.death.Corpses.interact(player, body) && body.cut(), "cut with the knife");
        helper.assertTrue(!com.faceless.death.BloodWork.tryCut(player, body), "only cut once");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        for (int i = 0; i < 3; i++) com.faceless.death.BloodWork.bleed(body, level, hook);
        var cauldron = level.getBlockState(c);
        helper.assertTrue(cauldron.is(com.faceless.registry.ModBlocks.BLOOD_CAULDRON.get())
                && cauldron.getValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL) == 3, "a full cauldron of blood: " + cauldron);
        helper.assertTrue(body.drained() && body.blood() == 0, "and the body pale");

        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, new ItemStack(net.minecraft.world.item.Items.GLASS_BOTTLE));
        com.faceless.death.BloodWork.CAULDRON.map().get(net.minecraft.world.item.Items.GLASS_BOTTLE)
                .interact(level.getBlockState(c), level, c, player, hand, player.getMainHandItem());
        helper.assertTrue(player.getMainHandItem().is(com.faceless.registry.ModItems.BLOOD_BOTTLE.get()), "a bottle of blood");
        helper.assertTrue(level.getBlockState(c).getValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL) == 2, "a level less");
        player.setItemInHand(hand, new ItemStack(net.minecraft.world.item.Items.BUCKET));
        com.faceless.death.BloodWork.CAULDRON.map().get(net.minecraft.world.item.Items.BUCKET)
                .interact(level.getBlockState(c), level, c, player, hand, player.getMainHandItem());
        helper.assertTrue(player.getMainHandItem().is(net.minecraft.world.item.Items.BUCKET), "a bucket only takes a full cauldron");

        level.setBlock(hook, Blocks.AIR.defaultBlockState(), 3);
        com.faceless.death.Corpses.everySecond(body, level);
        helper.assertTrue(!body.lie().anchored() && body.anchor() == null, "no hook: it falls");

        // a cow on a hook: the hook in its back, head up, its hind end down
        level.setBlock(hook, com.faceless.registry.ModBlocks.MEAT_HOOK.get().defaultBlockState(), 3);
        var cow = net.minecraft.world.entity.EntityType.COW.create(level);
        cow.moveTo(c.getX() + 1.5, c.getY(), c.getZ() + 1.5, 0f, 0f);
        var cowBody = com.faceless.death.Corpses.bodyOf(cow);
        level.addFreshEntity(cowBody);
        player.setItemInHand(hand, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        helper.assertTrue(com.faceless.death.Carrying.tryPickUp(player, cowBody), "a cow can be lifted");
        player.setShiftKeyDown(false);
        helper.assertTrue(com.faceless.death.Carrying.hook(player, hook) && cowBody.lie() == com.faceless.entity.CorpseEntity.Lie.HOOKED, "the cow's on the hook");
        double[][] q = com.faceless.death.Ragdoll.points(cowBody.poseInfo());
        double hx = hook.getX() + 0.5, hy = hook.getY() + 0.42, hz = hook.getZ() + 0.5;
        double lo = 1e9, hi = -1e9, cx = 0, cy = 0, cz = 0;
        for (int i = 0; i < 8; i++) { lo = Math.min(lo, q[1][i]); hi = Math.max(hi, q[1][i]); cx += q[0][i] / 8; cy += q[1][i] / 8; cz += q[2][i] / 8; }
        helper.assertTrue(hi > hy - 0.05 && lo < hy - 0.9, "hanging from the hook, not under it: " + (hi - hy) + " / " + (lo - hy));
        helper.assertTrue(Math.abs(cx - hx) < 0.6 && Math.abs(cz - hz) < 0.6 && cy < hy, "its weight under the hook");
        // the front of its back (where the hook goes in) is the highest part of it
        double front = (q[1][2] + q[1][3]) / 2, rear = (q[1][6] + q[1][7]) / 2;
        helper.assertTrue(front > rear + 0.5, "head up, hind end down: " + front + " vs " + rear);
        helper.succeed();
    }

    /**
     * His body work: a villager they killed, left under his mark, counts (and he takes it once nobody's looking); one
     * strung up from a tree by a village counts; blood poured out under his mark counts.
     */
    @GameTest(template = "empty")
    public static void bodyMissions(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).above(40);
        room(level, c, 6);
        BlockPos log = c.offset(2, 0, 0);
        level.setBlock(log, Blocks.OAK_LOG.defaultBlockState(), 3);
        BlockPos mark = log.west();
        level.setBlock(mark, com.faceless.block.MarkBlock.of(com.faceless.registry.ModBlocks.HIS_MARK.get(), net.minecraft.core.Direction.WEST,
                com.faceless.block.MarkDesign.random(level.getRandom())), 3);
        ServerPlayer player = mock(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = level.getServer().overworld().getGameTime();
        data.proxy = true;
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(com.faceless.registry.ModItems.HOOD.get()));
        var M = com.faceless.haunt.Proxy.Mission.class;

        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.BRING_BODY);
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        villager.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f);
        var body = com.faceless.death.Corpses.bodyOf(villager);
        level.addFreshEntity(body);
        com.faceless.haunt.Proxy.onBodyPlaced(player, body);
        helper.assertTrue(data.missionProgress == 0, "a body they didn't kill doesn't count");
        body.setKiller(player.getUUID());
        com.faceless.haunt.Proxy.onBodyPlaced(player, body);
        helper.assertTrue(data.missionsDone == 1 && player.getUUID().equals(body.forHim()), "left under his mark: done, and it's his");
        player.moveTo(c.getX() + 200, c.getY(), c.getZ(), 0f, 0f); // (nobody's looking)
        for (int i = 0; i < 4; i++) com.faceless.death.Corpses.everySecond(body, level);
        helper.assertTrue(body.isRemoved(), "he took it while nobody was looking");
        player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f);

        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.HANG_BODY);
        var witness = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        witness.moveTo(c.getX() - 3.5, c.getY(), c.getZ() - 3.5, 0f, 0f);
        level.addFreshEntity(witness);
        var other = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        other.moveTo(c.getX() - 1.5, c.getY(), c.getZ() + 0.5, 0f, 0f);
        var hung = com.faceless.death.Corpses.bodyOf(other);
        hung.setKiller(player.getUUID());
        level.addFreshEntity(hung);
        BlockPos branch = c.offset(-2, 4, 0);
        level.setBlock(branch, Blocks.OAK_LOG.defaultBlockState(), 3);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY); // (his knife, from the last job)
        player.setShiftKeyDown(true);
        helper.assertTrue(com.faceless.death.Carrying.tryPickUp(player, hung), "lifted");
        player.setShiftKeyDown(false);
        com.faceless.death.Carrying.hang(player, hung, branch);
        helper.assertTrue(hung.lie() == com.faceless.entity.CorpseEntity.Lie.HANGING && branch.equals(hung.anchor()), "strung up from the branch");
        helper.assertTrue(data.missionsDone == 2, "by their village: done (" + data.missionsDone + ")");
        com.faceless.haunt.Proxy.onBodyPlaced(player, hung);
        helper.assertTrue(data.missionsDone == 2 && data.missionType.isEmpty() || data.missionProgress == 0, "the same body never counts twice");

        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(com.faceless.registry.ModItems.HOOD.get()));
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.BRING_BLOOD);
        data.missionTarget = "bottles";
        data.missionGoal = 2;
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        for (int i = 0; i < 2; i++) {
            player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModItems.BLOOD_BOTTLE.get()));
            com.faceless.death.BloodWork.offer(player, hand, mark, 1);
            helper.assertTrue(player.getMainHandItem().is(net.minecraft.world.item.Items.GLASS_BOTTLE), "poured out");
        }
        helper.assertTrue(data.missionsDone == 3, "two bottles under his mark: done (" + data.missionsDone + ")");
        witness.discard(); // (other tests count the villagers near them)
        helper.succeed();
    }

    /**
     * Blood is a drug for his proxies: two days without, the craving; three, withdrawal; four, worse, and the sickness
     * worsens. A drink settles it (and brings the next craving sooner); five at once is poison. Set free, it's over.
     */
    @GameTest(template = "empty")
    public static void bloodIsADrug(GameTestHelper helper) {
        ServerPlayer player = mock(helper);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long day = com.faceless.haunt.HauntData.DAY, now = 20 * day;
        var S = com.faceless.haunt.Thirst.Stage.class;
        data.proxy = true;
        com.faceless.haunt.Thirst.start(data, now);
        helper.assertTrue(com.faceless.haunt.Thirst.stage(data, now + day) == com.faceless.haunt.Thirst.Stage.FINE, "fine for a day");
        helper.assertTrue(com.faceless.haunt.Thirst.stage(data, now + 2 * day + 10) == com.faceless.haunt.Thirst.Stage.CRAVING, "craving after two");
        helper.assertTrue(com.faceless.haunt.Thirst.stage(data, now + 3 * day + 10) == com.faceless.haunt.Thirst.Stage.WITHDRAWAL, "withdrawal after three");
        long later = now + 4 * day + 10;
        helper.assertTrue(com.faceless.haunt.Thirst.stage(data, later) == com.faceless.haunt.Thirst.Stage.SEVERE, "worse after four");
        com.faceless.haunt.Thirst.tick(player, data, later);
        helper.assertTrue(data.sickStage == 1, "the worst of it makes them sick: " + data.sickStage);
        helper.assertTrue(player.hasEffect(com.faceless.registry.ModEffects.CRAVING), "and they can see it");

        com.faceless.haunt.Thirst.drank(player, data, later);
        helper.assertTrue(com.faceless.haunt.Thirst.stage(data, later) == com.faceless.haunt.Thirst.Stage.FINE && data.sickCalmUntil > later,
                "a drink settles it");
        helper.assertTrue(com.faceless.haunt.Thirst.stage(data, later + 2 * day - day / 20) == com.faceless.haunt.Thirst.Stage.CRAVING,
                "and the next craving comes sooner");
        for (int i = 0; i < 4; i++) com.faceless.haunt.Thirst.drank(player, data, later);
        helper.assertTrue(data.bloodDose == 5 && data.sickStage == 2, "five at once: poison, and sicker for it: " + data.sickStage);

        com.faceless.haunt.Thirst.stop(player, data);
        helper.assertTrue(com.faceless.haunt.Thirst.stage(data, later + 9 * day) == com.faceless.haunt.Thirst.Stage.FINE, "set free: it's over");
        helper.succeed();
    }

    /**
     * His spindly tree: grows tall out of open ground, only ever into empty air (the flower beside it and the stone in
     * its way are just as they were), every branch joined to what it grew from; a body run through its low branch stays
     * there, the tree's remembered, and when the branch is broken, the body falls.
     */
    @GameTest(template = "empty", timeoutTicks = 260)
    public static void spindlyTree(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).offset(-400, 30, 400); // (well away from every other test)
        var chunks = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-12, 0, -12), c.offset(12, 0, 12))) chunks.add(new net.minecraft.world.level.ChunkPos(p));
        for (var ch : chunks) level.setChunkForced(ch.x, ch.z, true);
        java.util.function.Consumer<Boolean> ground = clearAll -> {
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-11, -1, -11), c.offset(11, 24, 11))) {
                level.setBlock(p, p.getY() == c.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
        };
        BlockPos flower = c.offset(2, 0, -1), stone = c.offset(0, 9, -2);
        int grew = 0;
        for (int seed = 0; seed < 24; seed++) {
            ground.accept(true);
            level.setBlock(flower, Blocks.POPPY.defaultBlockState(), 2);
            level.setBlock(stone, Blocks.STONE.defaultBlockState(), 2);
            var tree = com.faceless.world.SpindlyTree.grow(level, c, net.minecraft.util.RandomSource.create(seed), false, net.minecraft.core.Direction.SOUTH);
            if (tree == null) continue;
            grew++;
            helper.assertTrue(level.getBlockState(flower).is(Blocks.POPPY) && level.getBlockState(stone).is(Blocks.STONE),
                    "it never grows into anything (seed " + seed + ")");
            helper.assertTrue(tree.height() >= 11 && tree.height() <= 19, "tall and thin: " + tree.height());
            helper.assertTrue(tree.out() == net.minecraft.core.Direction.SOUTH && tree.impale().getY() - c.getY() >= 2
                    && tree.impale().getY() - c.getY() <= 3, "the low branch, where asked: " + tree.impale());
            helper.assertTrue(level.getBlockState(tree.impale()).is(com.faceless.registry.ModBlocks.SPINDLY_BRANCH.get())
                    && level.getBlockState(tree.impale()).getValue(net.minecraft.world.level.block.PipeBlock.NORTH)
                    && !level.getBlockState(tree.impale()).getValue(net.minecraft.world.level.block.PipeBlock.SOUTH), "a branch, out from the trunk");
            int trunk = 0;
            while (level.getBlockState(c.above(trunk)).is(com.faceless.registry.ModBlocks.SPINDLY_TRUNK.get())) trunk++;
            int rooted = 0;
            helper.assertTrue(trunk >= 5 && trunk <= 7, "a trunk, forking into limbs: " + trunk);
            for (BlockPos p : tree.blocks()) {
                var st = level.getBlockState(p);
                helper.assertTrue(com.faceless.world.SpindlyTree.part(st), "all of it his tree's wood: " + st);
                if (!(st.getBlock() instanceof com.faceless.block.SpindlyBranchBlock)) continue;
                int joins = 0;
                for (var d : net.minecraft.core.Direction.values()) {
                    if (!st.getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(d))) continue;
                    joins++;
                    helper.assertTrue(com.faceless.world.SpindlyTree.part(level.getBlockState(p.relative(d))), "joined to wood only, at " + p + " " + d);
                }
                helper.assertTrue(joins >= 1, "every branch grows from something: " + p);
                // where it grows out of something thicker its arm flares (and only toward that)
                var root = st.getValue(com.faceless.block.SpindlyBranchBlock.ROOT);
                if (root != com.faceless.block.SpindlyBranchBlock.Root.NONE) {
                    rooted++;
                    var d = net.minecraft.core.Direction.byName(root.getSerializedName());
                    helper.assertTrue(st.getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(d))
                            && com.faceless.block.SpindlyBranchBlock.girth(level.getBlockState(p.relative(d))) > com.faceless.block.SpindlyBranchBlock.girth(st),
                            "it flares only into something thicker: " + p + " " + root);
                }
            }
            helper.assertTrue(rooted >= 4, "its branches grow smoothly out of the trunk: " + rooted);
            helper.assertTrue(c.equals(com.faceless.world.SpindlyTree.footOf(level, tree.impale())), "back along the branch to its foot");
        }
        helper.assertTrue(grew >= 16, "it grows wherever there's room: " + grew + " of 24");

        // someone on it
        ground.accept(true);
        var tree = com.faceless.world.SpindlyTree.grow(level, c, net.minecraft.util.RandomSource.create(7), false, net.minecraft.core.Direction.SOUTH);
        helper.assertTrue(tree != null, "a tree to put them on");
        var body = com.faceless.world.SpindlyVictim.body(level, tree, level.getRandom(),
                com.faceless.death.BodyLooks.person("builtin:wide/steve", false, ""));
        level.addFreshEntity(body);
        var frame = com.faceless.world.SpindlyVictim.dropped(level, level, tree, level.getRandom());
        helper.assertTrue(frame != null && frame.isInvisible() && com.faceless.world.SpindlyVictim.footage(frame.getItem()) != null,
                "their camcorder at the foot of it, the tape still in it");
        level.addFreshEntity(frame);
        BlockPos impale = tree.impale();
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(body.isAlive() && body.lie() == com.faceless.entity.CorpseEntity.Lie.IMPALED, "still on the branch");
            var tip = body.spikeTip();
            helper.assertTrue(tip != null && tip.z > impale.getZ() + 0.5 && Math.abs(tip.x - (impale.getX() + 0.5)) < 0.05,
                    "the point comes out of them, out along the branch: " + tip);
            helper.assertTrue(Math.abs(body.getX() - (impale.getX() + 0.5)) < 0.3 && Math.abs(body.getZ() - (impale.getZ() + 0.5)) < 0.3
                    && body.getY() < impale.getY() && body.getY() > impale.getY() - 1.6, "hanging there, off the ground: " + body.position());
            helper.assertTrue(body.pooled(), "it's bled under them");
            helper.assertTrue(c.equals(com.faceless.world.SpindlyTrees.nearest(level, c.offset(5, 0, 5), 40)), "and the tree's remembered");
            level.setBlock(impale, Blocks.AIR.defaultBlockState(), 3);
        });
        helper.runAfterDelay(130, () -> {
            helper.assertTrue(body.lie() != com.faceless.entity.CorpseEntity.Lie.IMPALED && body.anchor() == null, "the branch gone, they fall");
            helper.assertTrue(body.getY() < c.getY() + 0.6, "down to the ground: " + body.position());
            com.faceless.world.SpindlyTrees.forget(level, c);
            body.discard();
            frame.discard();
            ground.accept(true);
            helper.succeed(); // (its chunks stay loaded: tests alongside may be using them too)
        });
    }

    /**
     * The old lookout tower and the old well: built whole into open air (or not at all), the log up on its stand, the
     * ladder all the way up; the well's shaft dug through earth and stone only, black water at the bottom; neither where
     * anything's in the way (a tree, a cave beside the shaft, a tuft of grass).
     */
    @GameTest(template = "empty", batch = "landmarks", timeoutTicks = 400)
    public static void lookoutAndWell(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(-1200, 40, 600);
        whenReady(helper, c, 24, () -> {
            Runnable ground = () -> {
                for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, -18, -10), c.offset(32, 44, 10))) {
                    level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState()
                            : q.getY() < c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
            };
            ground.run();
            var r = net.minecraft.util.RandomSource.create(5);
            helper.assertTrue(com.faceless.world.LookoutFeature.build(level, c, r), "a lookout, on level ground");
            int ladders = 0, glass = 0, lecterns = 0;
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, 0, -10), c.offset(10, 44, 10))) {
                var st = level.getBlockState(q);
                if (st.is(Blocks.SPRUCE_STAIRS) && q.getY() < c.getY() + com.faceless.world.LookoutFeature.FLOOR) ladders++;
                if (st.is(Blocks.GLASS_PANE)) glass++;
                if (st.is(Blocks.LECTERN) || st.is(Blocks.BARREL)) lecterns++;
            }
            helper.assertTrue(ladders >= 28 && glass >= 40 && lecterns == 1
                    && level.getBlockState(c.above(41)).is(Blocks.LIGHTNING_ROD) && level.getBlockState(c.offset(6, 32, 6)).is(Blocks.SPRUCE_FENCE) && level.getBlockState(c.offset(0, 32, 6)).isAir(), "stairs up, windows round, the barrel: " + ladders + " " + glass + " " + lecterns);
            BlockPos up = c.above(com.faceless.world.LookoutFeature.FLOOR + 1);
            helper.assertTrue(com.faceless.haunt.Landmarks.inLookout(level, up), "up in the cabin");
            helper.assertTrue(!com.faceless.haunt.Landmarks.inLookout(level, c), "not on the ground");
            // a tree in the way: no tower, and nothing of one
            ground.run();
            level.setBlock(c.offset(5, 31, 5), Blocks.OAK_LOG.defaultBlockState(), 2); // (where the deck goes)
            helper.assertTrue(!com.faceless.world.LookoutFeature.build(level, c, r), "not through a tree");
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, 0, -10), c.offset(10, 44, 10))) {
                helper.assertTrue(!level.getBlockState(q).is(Blocks.SPRUCE_STAIRS) && !level.getBlockState(q).is(Blocks.SPRUCE_LOG), "none of it built: " + q);
            }

            // the well
            ground.run();
            BlockPos w = c.offset(14, 0, 4);
            helper.assertTrue(com.faceless.world.WellFeature.build(level, w, r), "a well, in open ground");
            int depth = com.faceless.world.WellFeature.wellDepth(level, w);
            helper.assertTrue(depth >= 9 && depth <= 13, "a deep shaft down to water: " + depth);
            helper.assertTrue(level.getBlockState(w.below(depth + 1)).is(Blocks.WATER) && level.getBlockState(w.below(depth + 2)).is(Blocks.STONE),
                    "black water at the bottom, stone under it");
            int ring = 0;
            for (BlockPos q : BlockPos.betweenClosed(w.offset(-1, 0, -1), w.offset(1, 0, 1))) {
                if (level.getBlockState(q).is(Blocks.COBBLESTONE) || level.getBlockState(q).is(Blocks.MOSSY_COBBLESTONE)) ring++;
            }
            helper.assertTrue(ring == 8 && level.getBlockState(w.above(2)).is(Blocks.CHAIN), "a ring of old stones, a chain hanging: " + ring);
            // a cave beside where the shaft would go: no well, nothing dug
            BlockPos w2 = c.offset(21, 0, 4);
            level.setBlock(w2.offset(1, -6, 0), Blocks.AIR.defaultBlockState(), 2);
            helper.assertTrue(!com.faceless.world.WellFeature.build(level, w2, r) && level.getBlockState(w2.below()).is(Blocks.GRASS_BLOCK)
                    && level.getBlockState(w2.below(3)).is(Blocks.STONE), "not into a cave");
            // grass growing where it'd go: left alone
            BlockPos w3 = c.offset(27, 0, 4);
            level.setBlock(w3, Blocks.SHORT_GRASS.defaultBlockState(), 2);
            helper.assertTrue(!com.faceless.world.WellFeature.build(level, w3, r) && level.getBlockState(w3).is(Blocks.SHORT_GRASS), "never through a plant");
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, -18, -10), c.offset(32, 44, 10))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);

            // the walkie-talkies: a channel each, clear close by, broken up far off
            var radio = new net.minecraft.world.item.ItemStack(com.faceless.registry.ModItems.WALKIE_TALKIE.get());
            helper.assertTrue(com.faceless.item.WalkieTalkieItem.channel(radio) == 1, "a new one's on channel 1");
            com.faceless.item.WalkieTalkieItem.setChannel(radio, 7);
            helper.assertTrue(com.faceless.item.WalkieTalkieItem.channel(radio) == 7, "tuned to 7");
            String said = "meet me at the old well before dark";
            helper.assertTrue(com.faceless.haunt.Radio.garble(said, -0.2, r).equals(said), "close by, every word");
            String far = com.faceless.haunt.Radio.garble(said, 0.8, r);
            helper.assertTrue(far.length() == said.length() && !far.equals(said), "far off, broken up: " + far);

            // what he learns of you: someone always checking behind them, and someone who doesn't
            var watcher = new com.faceless.haunt.HauntData();
            watcher.watchedSeconds = 1800;
            watcher.lookBacks = 60;
            var calm = new com.faceless.haunt.HauntData();
            calm.watchedSeconds = 1800;
            calm.lookBacks = 5;
            helper.assertTrue(com.faceless.haunt.Tactics.looksBack(watcher) && !com.faceless.haunt.Tactics.looksBack(calm), "he knows who looks behind them");

            // his encampment: a fire, tents, crates, and three to five of his people living round it
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, -18, -10), c.offset(32, 44, 10))) {
                level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState()
                        : q.getY() < c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            helper.assertTrue(com.faceless.world.ProxyCampFeature.build(level, c, r), "an encampment, on open ground");
            int fires = 0, crates = 0;
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, 0, -10), c.offset(10, 4, 10))) {
                if (level.getBlockState(q).is(Blocks.CAMPFIRE)) fires++;
                if (level.getBlockState(q).is(Blocks.BARREL)) crates++;
            }
            var people = level.getEntitiesOfClass(com.faceless.entity.ProxyEntity.class, new net.minecraft.world.phys.AABB(c).inflate(12));
            helper.assertTrue(fires == 1 && crates == 2 && people.size() >= 3 && people.size() <= 5, "a fire, crates, his people: " + fires + " " + crates + " " + people.size());
            for (var e : people) {
                helper.assertTrue(e.getMainHandItem().is(com.faceless.registry.ModItems.KNIFE.get()), "each with a knife");
                helper.assertTrue(e.hasRestriction() && e.getRestrictCenter().closerThan(c, 2), "living round the fire");
                e.discard();
            }
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, -18, -10), c.offset(32, 44, 10))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            helper.succeed();
        });
    }

    /**
     * His trees grow in the oak woods, dark oak forests and the spruce (not out on the plains); the feature puts one up
     * with someone on it and their camcorder by it; and the tape plays once: after the first look it's blank.
     */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void spindlyTreesInTheWoods(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var biomes = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        var placed = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE)
                .getHolderOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.PLACED_FEATURE, Faceless.id("spindly_tree")));
        java.util.function.Predicate<net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome>> has = key -> {
            for (var step : biomes.getOrThrow(key).getGenerationSettings().features()) {
                for (var f : step) if (f.is(placed.key())) return true;
            }
            return false;
        };
        for (var key : java.util.List.of(net.minecraft.world.level.biome.Biomes.FOREST, net.minecraft.world.level.biome.Biomes.DARK_FOREST,
                net.minecraft.world.level.biome.Biomes.TAIGA, net.minecraft.world.level.biome.Biomes.OLD_GROWTH_SPRUCE_TAIGA)) {
            helper.assertTrue(has.test(key), "his trees grow in " + key.location());
        }
        helper.assertTrue(!has.test(net.minecraft.world.level.biome.Biomes.PLAINS) && !has.test(net.minecraft.world.level.biome.Biomes.DESERT),
                "not out on the plains");

        // the feature itself, on a patch of open ground
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).offset(400, 30, -400); // (well away from every other test)
        // (once its chunks are loaded and what's put there can be found)
        whenReady(helper, c, 12, () -> {
            Runnable clear = () -> {
                for (BlockPos p : BlockPos.betweenClosed(c.offset(-11, -1, -11), c.offset(11, 24, 11))) {
                    level.setBlock(p, p.getY() == c.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
            };
            clear.run();
            var configured = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE)
                    .getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE, Faceless.id("spindly_tree")));
            boolean grew = false;
            for (int seed = 0; seed < 6 && !grew; seed++) {
                grew = configured.place(level, level.getChunkSource().getGenerator(), net.minecraft.util.RandomSource.create(seed), c);
            }
            helper.assertTrue(grew && level.getBlockState(c).is(com.faceless.registry.ModBlocks.SPINDLY_TRUNK.get()), "the feature grows one");
            // (a moment later: what was put there settles into the world; in a chunk only just loaded that can take a while)
            var box = new net.minecraft.world.phys.AABB(c).inflate(8, 20, 8);
            final int[] waited = {0};
            final boolean[] looked = {false};
            eachTick(helper, () -> {
                if (looked[0]) return;
                var bodies = level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, box);
                var frames = level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ItemFrame.class, box);
                if ((bodies.isEmpty() || frames.isEmpty()) && ++waited[0] < 60) return;
                looked[0] = true;
                helper.assertTrue(bodies.size() == 1 && bodies.get(0).lie() == com.faceless.entity.CorpseEntity.Lie.IMPALED, "someone on it: " + bodies.size());
                helper.assertTrue(frames.size() == 1 && c.equals(com.faceless.world.SpindlyVictim.footageAt(frames.get(0).getItem())),
                        "and their camcorder by it, the tape ending at this tree");

                // the first look plays the tape; after that, it's blank
                ServerPlayer player = mock(helper);
                player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                player.moveTo(c.getX() + 3.5, c.getY(), c.getZ() + 0.5, 90f, 0f);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, frames.get(0).getItem().copy());
                var cam = player.getMainHandItem();
                helper.assertTrue(com.faceless.world.SpindlyVictim.footage(cam) != null, "something on the tape");
                cam.use(level, player, net.minecraft.world.InteractionHand.MAIN_HAND);
                helper.assertTrue(com.faceless.world.SpindlyVictim.footage(player.getMainHandItem()) == null
                        && player.getMainHandItem().is(com.faceless.registry.ModItems.CAMCORDER.get()), "watched once, and then it's just a camcorder");

                for (var b : bodies) b.discard();
                for (var f : frames) f.discard();
                player.discard();
                com.faceless.world.SpindlyTrees.forget(level, c);
                clear.run();
                helper.succeed(); // (its chunks stay loaded: tests alongside may be using them too)
            });
        });
    }

    /**
     * His gestures at the edge of the trees. A wave: once you've watched it a while he turns and walks off, and the
     * moment he's out of your sight he's gone. Walk toward him and he stays; run at him and he isn't there. A beckon:
     * walk toward him (don't run) and he leads you, always ahead, to one of his trees, and stops beside it.
     */
    @GameTest(template = "empty", batch = "gestures", timeoutTicks = 1000)
    public static void gestures(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).offset(-400, 30, -400); // (well away from every other test)
        var chunks = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-16, 0, -16), c.offset(16, 0, 90))) chunks.add(new net.minecraft.world.level.ChunkPos(p));
        for (var ch : chunks) level.setChunkForced(ch.x, ch.z, true);
        ServerPlayer player = mock(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        level.setDayTime(6000);
        final int[] t = {0};
        final com.faceless.entity.FacelessEntity[] him = {null};
        final boolean[] lookAway = {false}, sprint = {false}, follow = {false};
        final double[] walk = {0};
        final BlockPos[] tree = {null};
        java.util.function.Function<com.faceless.entity.FacelessEntity.Gesture, com.faceless.entity.FacelessEntity> show = g -> {
            net.minecraft.world.phys.Vec3 at = player.position().add(0, 0, 20);
            var placed = com.faceless.haunt.Gestures.placeAt(player, 2, g, at, false);
            helper.assertTrue(placed != null, "he's there: " + g);
            return placed;
        };
        // each step waits for the one before (a forced chunk can take a few ticks longer to get going some runs)
        final int[] step = {0}, since = {0};
        helper.onEachTick(() -> {
            t[0]++;
            since[0]++;
            Runnable next = () -> {
                step[0]++;
                since[0] = 0;
            };
            if (step[0] == 0 && t[0] == 40) {
                // open grass, a long strip of it
                for (BlockPos p : BlockPos.betweenClosed(c.offset(-14, -1, -8), c.offset(14, 22, 88))) {
                    level.setBlock(p, p.getY() == c.getY() - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
                player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f);
                him[0] = show.apply(com.faceless.entity.FacelessEntity.Gesture.WAVE);
                next.run();
            } else if (step[0] == 1) {
                helper.assertTrue(him[0].isAlive(), "watched, he stays (waving)");
                if (him[0].walkingAway()) {
                    helper.assertTrue(him[0].isLeaving() && since[0] > 90, "he's waved a while; now he walks away (" + since[0] + ")");
                    lookAway[0] = true;
                    next.run();
                } else if (since[0] > 300) {
                    helper.fail("he never walked away");
                }
            } else if (step[0] == 2 && since[0] == 6) {
                helper.assertTrue(!him[0].isAlive(), "you looked away: he's gone");
                lookAway[0] = false;
                him[0] = show.apply(com.faceless.entity.FacelessEntity.Gesture.WAVE);
                walk[0] = 0.3;
                next.run();
            } else if (step[0] == 3 && since[0] == 14) {
                helper.assertTrue(him[0].isAlive(), "walking toward him, he's still there");
                sprint[0] = true;
                next.run();
            } else if (step[0] == 4 && since[0] == 5) {
                helper.assertTrue(!him[0].isAlive(), "run at him: he isn't there");
                sprint[0] = false;
                walk[0] = 0;
                player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f);
                // one of his trees, off past where he'll stand
                var grown = com.faceless.world.SpindlyTree.grow(level, c.offset(0, 0, 62), net.minecraft.util.RandomSource.create(3), false);
                helper.assertTrue(grown != null, "a tree for him to lead them to");
                tree[0] = grown.base();
                com.faceless.world.SpindlyTrees.remember(level, tree[0]);
                him[0] = show.apply(com.faceless.entity.FacelessEntity.Gesture.BECKON);
                next.run();
            } else if (step[0] == 5 && since[0] == 30) {
                helper.assertTrue(him[0].isAlive() && him[0].gesture() == com.faceless.entity.FacelessEntity.Gesture.BECKON, "he beckons");
                walk[0] = 0.2; // (walking, not running)
                next.run();
            } else if (step[0] == 6 && him[0].isAlive() && him[0].leadingTo() != null) {
                helper.assertTrue(tree[0].equals(him[0].leadingTo()) && him[0].isLeaving(), "you came: he's leading you to his tree");
                walk[0] = 0;
                follow[0] = true;
                next.run();
            } else if (step[0] == 7 && him[0].isAlive() && him[0].gesture() == com.faceless.entity.FacelessEntity.Gesture.NONE) {
                double dx = him[0].getX() - (tree[0].getX() + 0.5), dz = him[0].getZ() - (tree[0].getZ() + 0.5);
                helper.assertTrue(Math.sqrt(dx * dx + dz * dz) < 3.5, "he stops beside it: " + him[0].position() + " tree " + tree[0]);
                him[0].discard();
                com.faceless.world.SpindlyTrees.forget(level, tree[0]);
                for (BlockPos p : BlockPos.betweenClosed(c.offset(-14, 0, -8), c.offset(14, 22, 88))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                helper.succeed(); // (its chunks stay loaded: tests alongside may be using them too)
                return;
            } else if (step[0] >= 5 && !him[0].isAlive()) {
                helper.fail("he went before he got there (step " + step[0] + ", tick " + t[0] + ")");
            }
            // you: watching him (or not), walking up to him, or following on behind
            var h = him[0];
            if (h == null || !h.isAlive()) return;
            double dx = h.getX() - player.getX(), dz = h.getZ() - player.getZ(), d = Math.sqrt(dx * dx + dz * dz);
            double x = player.getX(), z = player.getZ();
            if (follow[0] && d > 13) {
                double go = Math.min(0.3, d - 13);
                x += dx / d * go;
                z += dz / d * go;
            } else if (walk[0] > 0) {
                x += dx / d * walk[0];
                z += dz / d * walk[0];
            }
            player.setSprinting(sprint[0]);
            float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
            float pitch = (float) -Math.toDegrees(Math.atan2(h.getY() + 2.2 - player.getEyeY(), d));
            player.moveTo(x, player.getY(), z, lookAway[0] ? yaw + 180f : yaw, lookAway[0] ? 0f : pitch);
            player.setYHeadRot(player.getYRot()); // (where a player looks is where their head turns)
            player.yHeadRotO = player.getYRot();
        });
    }

    /** The admin panel's "Call to the trees": he's out at the edge of the trees, beckoning them over (it used to do nothing). */
    @GameTest(template = "empty", batch = "adminpanel", timeoutTicks = 100)
    public static void adminCallToTheTrees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = mock(helper);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        BlockPos here = helper.absolutePos(new BlockPos(2, 1, 2));
        player.moveTo(here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 0f, 0f);
        // (everywhere he might stand, loaded: he's put 24 to 42 blocks off, and a test only keeps its own chunk going)
        for (var ch : net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(here.offset(-48, 0, -48)),
                new net.minecraft.world.level.ChunkPos(here.offset(48, 0, 48))).toList()) {
            level.setChunkForced(ch.x, ch.z, true);
        }
        for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) {
            level.setBlockAndUpdate(here.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
        }
        level.setDayTime(6000);
        helper.runAfterDelay(20, () -> {
            String status = com.faceless.haunt.AdminPanel.run(player, "call", player.getStringUUID(), "");
            helper.assertTrue(status != null && !status.startsWith("Unknown button") && status.contains("calling"), "the button does something: " + status);
            helper.runAfterDelay(3, () -> {
                var out = level.getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, player.getBoundingBox().inflate(160),
                        f -> f.isVictim(player));
                helper.assertTrue(out.size() == 1 && out.get(0).gesture() == com.faceless.entity.FacelessEntity.Gesture.BECKON,
                        "he's out there, beckoning them over: " + out.size() + " " + status);
                out.forEach(net.minecraft.world.entity.Entity::discard);
                helper.succeed(); // (its chunks stay loaded: tests alongside may be using them too)
            });
        });
    }

    /**
     * An admin sends one of his villagers after someone (survival, on a village's paths): while they watch it, it stands
     * perfectly still; once they look away it comes, a few steps at a time, to their back, and the knife.
     */
    @GameTest(template = "empty", batch = "villagerhunt", timeoutTicks = 800)
    public static void villagerSentAfterSomeone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).offset(400, 30, 400); // (well away from every other test)
        var chunks = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-10, 0, -10), c.offset(10, 0, 22))) chunks.add(new net.minecraft.world.level.ChunkPos(p));
        for (var ch : chunks) level.setChunkForced(ch.x, ch.z, true);
        ServerPlayer player = survivalPlayer(level, "Hunted", c);
        final net.minecraft.world.entity.npc.Villager[] villager = {null};
        final double[] start = {0};
        final boolean[] away = {false};
        final int[] t = {0}, waited = {0};
        helper.onEachTick(() -> {
            if (t[0] == 19 && waited[0]++ < 300) {
                // (not until the place has settled in: a villager in a chunk that's still arriving can't be found or moved)
                for (var ch : chunks) if (!level.areEntitiesLoaded(ch.toLong())) return;
            }
            t[0]++;
            if (t[0] == 20) {
                // a village's dirt path, and nothing else around
                for (BlockPos p : BlockPos.betweenClosed(c.offset(-8, -1, -6), c.offset(8, 4, 20))) {
                    level.setBlock(p, p.getY() == c.getY() - 1 ? Blocks.DIRT_PATH.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
                player.moveTo(c.getX() + 0.5, c.getY() - 0.0625, c.getZ() + 0.5, 0f, 0f);
                var v = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
                helper.assertTrue(v != null, "a villager");
                v.moveTo(c.getX() + 0.5, c.getY() - 0.0625, c.getZ() + 12.5, 180f, 0f);
                level.addFreshEntity(v);
                com.faceless.village.Villagers.soul(v).kind = com.faceless.village.VillagerSoul.HIS;
                String msg = com.faceless.village.VillagerHunt.force(v, player);
                helper.assertTrue(msg.contains("is coming for"), "sent after them: " + msg);
                villager[0] = v;
                start[0] = v.distanceTo(player);
            } else if (t[0] == 90) {
                // (watched, it keeps coming: they don't freeze any more)
                helper.assertTrue(villager[0].distanceTo(player) < start[0] - 1 || com.faceless.haunt.Backstab.inScene(villager[0]),
                        "watched, it still comes on: " + villager[0].distanceTo(player) + " from " + start[0]);
                away[0] = true; // and now they look away
            } else if (t[0] > 90 && com.faceless.haunt.Backstab.inScene(villager[0])) {
                helper.assertTrue(villager[0].distanceTo(player) < 4.5, "right on them");
                // (the scene plays out and they die: as tested with the knife; here it's enough that it got to them)
                level.getServer().getPlayerList().remove(player);
                villager[0].discard();
                helper.succeed();
                return;
            }
            if (t[0] >= 20) {
                float yaw = away[0] ? 180f : 0f; // (it's in front of them, +z; looking away, it's behind)
                player.moveTo(player.getX(), player.getY(), player.getZ(), yaw, 0f);
                player.setYHeadRot(yaw);
                player.yHeadRotO = yaw;
            }
            if (t[0] == 380) {
                level.getServer().getPlayerList().remove(player);
                helper.fail("it never got to them: still " + villager[0].distanceTo(player) + " away (from " + start[0] + ")");
            }
        });
    }

    /**
     * Runs {@code then} once every chunk round {@code c} (out to {@code reach} blocks) is loaded and what's in it can be
     * found: a chunk only just forced takes a few ticks, some runs more than others, before its creatures are there to
     * look up. (Forces them; they stay forced: tests alongside may be using them too.)
     */
    /**
     * Steps a test's body (run by {@link #whenReady}) wants run every tick. The game's own onEachTick and runAfterDelay
     * must not be called from inside a step it is already running (it is going through its list of them, and adding to
     * that list there can bring the whole test server down, now and then). These are kept here and run from whenReady's
     * one step.
     */
    private static final java.util.Map<GameTestHelper, java.util.List<Runnable>> STEPS = new java.util.concurrent.ConcurrentHashMap<>();

    /** From inside a whenReady body: {@code step}, every tick from now on. */
    private static void eachTick(GameTestHelper helper, Runnable step) {
        STEPS.get(helper).add(step);
    }

    /** From inside a whenReady body: {@code step}, once, {@code ticks} from now. */
    private static void afterDelay(GameTestHelper helper, int ticks, Runnable step) {
        int[] left = {ticks};
        java.util.List<Runnable> steps = STEPS.get(helper);
        steps.add(new Runnable() {
            @Override
            public void run() {
                if (--left[0] > 0) return;
                steps.remove(this);
                step.run();
            }
        });
    }

    private static void whenReady(GameTestHelper helper, BlockPos c, int reach, Runnable then) {
        whenReady(helper, c, reach, 120, then);
    }

    /** As above, giving up waiting (and going on anyway) after {@code patience} ticks. */
    private static void whenReady(GameTestHelper helper, BlockPos c, int reach, int patience, Runnable then) {
        ServerLevel level = helper.getLevel();
        var chunks = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(c.offset(-reach, 0, -reach)),
                new net.minecraft.world.level.ChunkPos(c.offset(reach, 0, reach))).toList();
        for (var ch : chunks) level.setChunkForced(ch.x, ch.z, true);
        int[] waited = {0}, readyFor = {0};
        boolean[] went = {false};
        java.util.List<Runnable> steps = new java.util.ArrayList<>();
        STEPS.put(helper, steps);
        helper.onEachTick(() -> {
            if (went[0]) {
                // the body's own every-tick steps (see eachTick): run from here, the one step the game knows about
                for (Runnable step : new java.util.ArrayList<>(steps)) step.run();
                return;
            }
            waited[0]++;
            boolean ready = true;
            for (var ch : chunks) if (!level.areEntitiesLoaded(ch.toLong())) ready = false;
            readyFor[0] = ready ? readyFor[0] + 1 : 0;
            // (ready, and has been for a second; or it's waited long enough: on with it)
            if (readyFor[0] >= 20 || waited[0] >= patience) {
                went[0] = true;
                then.run();
            }
        });
    }

    /**
     * An ordinary player in survival (a test's mock player always counts as creative), someone of their own, standing
     * at {@code at}. Take them out of the player list when done.
     */
    /**
     * A pretend player for a test (in the test's world, counted as creative): what the game's own helper makes, except
     * that another mod's greeting to someone logging in, which can't be sent down a pretend connection, doesn't stop it.
     */
    private static ServerPlayer mock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-mock-player"), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return true;
            }
        };
        join(level, player, cookie);
        return player;
    }

    private static void join(ServerLevel level, ServerPlayer player, net.minecraft.server.network.CommonListenerCookie cookie) {
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        try {
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        } catch (UnsupportedOperationException e) {
            // (Sophisticated Core says hello to everyone who logs in; there's nobody on the other end of this one)
        }
    }

    private static ServerLevel level0(GameTestHelper helper) {
        return helper.getLevel();
    }

    private static ServerPlayer survivalPlayer(ServerLevel level, String name, BlockPos at) {
        var profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), name);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        join(level, player, cookie);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
        return player;
    }

    /**
     * A player's body holds their things just as they had them (armour and off hand along the top, their inventory, their
     * hotbar under it); found by them, everything goes back where it was.
     */
    @GameTest(template = "empty", batch = "playerbody", timeoutTicks = 80)
    public static void playerBodyKeepsTheirInventory(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2));
        ServerPlayer p = survivalPlayer(level, "Packed", c);
        var inv = p.getInventory();
        inv.items.set(3, new ItemStack(Items.DIAMOND_SWORD));
        inv.items.set(20, new ItemStack(Items.COBBLESTONE, 32));
        inv.items.set(27, new ItemStack(Items.COBBLESTONE, 32));
        inv.items.set(8, new ItemStack(Items.BREAD, 5));
        inv.armor.set(3, new ItemStack(Items.IRON_HELMET));
        inv.armor.set(0, new ItemStack(Items.LEATHER_BOOTS));
        inv.offhand.set(0, new ItemStack(Items.SHIELD));
        java.util.UUID who = p.getUUID();
        p.kill();
        helper.runAfterDelay(3, () -> {
            var bodies = level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, new net.minecraft.world.phys.AABB(c).inflate(6),
                    b -> who.equals(b.owner()));
            helper.assertTrue(bodies.size() == 1, "they left a body: " + bodies.size());
            var body = bodies.get(0);
            java.util.function.BiConsumer<Integer, net.minecraft.world.item.Item> at = (slot, item) -> helper.assertTrue(
                    body.items.getItem(com.faceless.death.Corpses.bodySlot(slot)).is(item),
                    "slot " + slot + " should hold " + item + ", not " + body.items.getItem(com.faceless.death.Corpses.bodySlot(slot)));
            at.accept(3, Items.DIAMOND_SWORD);
            at.accept(8, Items.BREAD);
            at.accept(20, Items.COBBLESTONE);
            at.accept(27, Items.COBBLESTONE);
            at.accept(36, Items.LEATHER_BOOTS);
            at.accept(39, Items.IRON_HELMET);
            at.accept(40, Items.SHIELD);
            helper.assertTrue(body.items.getItem(com.faceless.death.Corpses.bodySlot(20)).getCount() == 32, "not merged into one stack");
            helper.assertTrue(body.items.getItem(0).is(Items.IRON_HELMET) && body.items.getItem(3).is(Items.LEATHER_BOOTS)
                    && body.items.getItem(4).is(Items.SHIELD) && body.items.getItem(39).is(Items.DIAMOND_SWORD),
                    "laid out like their inventory screen: armour and off hand on top, the hotbar on the fifth row");

            // and they take it all back, just as they had it
            ServerPlayer back = survivalPlayer(level, "Back", c);
            int took = com.faceless.death.Corpses.takeBack(back, body);
            var b = back.getInventory();
            helper.assertTrue(took == 7 && body.items.isEmpty(), "all of it taken back: " + took);
            helper.assertTrue(b.items.get(3).is(Items.DIAMOND_SWORD) && b.items.get(8).is(Items.BREAD) && b.items.get(20).getCount() == 32
                    && b.items.get(27).is(Items.COBBLESTONE) && b.armor.get(3).is(Items.IRON_HELMET) && b.armor.get(0).is(Items.LEATHER_BOOTS)
                    && b.offhand.get(0).is(Items.SHIELD), "each thing back where it was");
            level.getServer().getPlayerList().remove(back);
            level.getServer().getPlayerList().remove(p);
            body.discard();
            helper.succeed();
        });
    }

    /**
     * A custom reward is the admin's item exactly (whatever it is, a modded one too: its name, enchantments and any
     * other data it carries), kept through a save, and paid when the quest's done; a saved quest keeps it the same way.
     */
    @GameTest(template = "empty", batch = "customreward")
    public static void customRewardKeepsTheItem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = mock(helper);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = level.getGameTime();
        ItemStack prize = new ItemStack(Items.DIAMOND_SWORD);
        prize.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Prize"));
        prize.set(net.minecraft.core.component.DataComponents.DAMAGE, 7);
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("other_mod", "its own data");
        prize.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
        com.faceless.haunt.Proxy.adminAssign(player, data, now, com.faceless.haunt.Proxy.Mission.CUSTOM, 0, "do the thing", 1, prize);
        // saved and loaded again (a restart)
        var saved = data.serializeNBT(level.registryAccess());
        data.deserializeNBT(level.registryAccess(), saved);
        helper.assertTrue(ItemStack.matches(data.questReward, prize), "kept through a save: " + data.questReward);
        player.getInventory().clearContent();
        helper.assertTrue(com.faceless.haunt.Proxy.adminComplete(player, data, now), "done");
        boolean got = false;
        for (ItemStack st : player.getInventory().items) if (ItemStack.matches(st, prize)) got = true;
        helper.assertTrue(got, "paid: that very item, with everything on it");
        helper.assertTrue(player.getInventory().countItem(Items.DIAMOND_SWORD) == 1, "and only that");
        // the saved quests keep it too
        var book = new com.faceless.haunt.QuestBook.Entry("do the thing", 0, 1, prize);
        helper.assertTrue(ItemStack.matches(ItemStack.parseOptional(level.registryAccess(), (net.minecraft.nbt.CompoundTag) book.reward().save(level.registryAccess())), prize),
                "a saved quest's reward comes back the same");
        com.faceless.haunt.Proxy.adminCancel(player, data, now);
        data.proxy = false;
        helper.succeed();
    }

    /**
     * Every job he gives can be finished the way its journal page says, by doing the thing itself (not by counting it
     * for them): killing villagers, marking trees, signs, nailed pages, totems, an altar, stealing, killing someone,
     * luring someone. (Bodies, hanging and blood are in bodyMissions; the impossible one in impossibleMission.)
     */
    @GameTest(template = "empty", batch = "everymission", timeoutTicks = 900)
    public static void everyMissionCanBeDone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).offset(800, 30, 0); // (well away from every other test)
        // (a wide margin, and plenty of patience: the neighbour has to be findable, which a chunk still settling in isn't)
        whenReady(helper, c, 24, 500, () -> {
            var M = com.faceless.haunt.Proxy.Mission.values();
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-12, -1, -12), c.offset(12, 8, 12))) {
                level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            ServerPlayer player = mock(helper);
            player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f);
            var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
            long now = level.getServer().overworld().getGameTime();
            com.faceless.haunt.Proxy.become(player, data, now);
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(com.faceless.registry.ModItems.HOOD.get()));
            var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
            // someone living near by (signs, pages and stealing only count near people)
            var neighbour = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
            neighbour.moveTo(c.getX() + 10.5, c.getY(), c.getZ() + 10.5, 0f, 0f);
            neighbour.setNoAi(true);
            level.addFreshEntity(neighbour);
            final int[] done = {data.missionsDone};
            java.util.function.Consumer<com.faceless.haunt.Proxy.Mission> start = m -> {
                com.faceless.haunt.Proxy.assign(player, data, now, m);
                helper.assertTrue(m.name().equals(data.missionType) && data.missionGoal >= 1, "given: " + m);
            };
            java.util.function.Consumer<String> finished = what -> {
                helper.assertTrue(data.missionType.isEmpty() && data.missionsDone == done[0] + 1,
                        what + " should be done: " + data.missionProgress + "/" + data.missionGoal + " (" + data.missionType + ")");
                done[0] = data.missionsDone;
            };
            // (what a click with what's in their hand on that face of that block does)
            java.util.function.BiConsumer<BlockPos, net.minecraft.core.Direction> click = (at, face) -> {
                var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), face, at, false);
                player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, hand, hit));
            };
            Runnable fiveSeconds = () -> {
                player.tickCount = 100; // (building is looked at every five seconds)
                com.faceless.haunt.Proxy.tick(player, data, now);
            };

            // ---- kill villagers: with his knife
            start.accept(com.faceless.haunt.Proxy.Mission.KILL_VILLAGERS);
            for (int i = data.missionGoal; i > 0; i--) {
                var v = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
                v.moveTo(c.getX() + 2.5, c.getY(), c.getZ() - 6.5, 0f, 0f);
                level.addFreshEntity(v);
                v.hurt(level.damageSources().playerAttack(player), 1000f);
            }
            finished.accept("killing villagers");

            // ---- mark trees: his charcoal on the side of a log
            start.accept(com.faceless.haunt.Proxy.Mission.MARK_TREES);
            player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModItems.CHARCOAL.get()));
            int marks = data.missionGoal;
            for (int i = 0; i < marks; i++) {
                BlockPos log = c.offset(-10 + (i % 10) * 2, 2 + i / 10 * 2, -10); // (up off the floor: the blood down there is in the way)
                level.setBlock(log, Blocks.OAK_LOG.defaultBlockState(), 3);
                click.accept(log, net.minecraft.core.Direction.SOUTH);
            }
            finished.accept("marking trees");

            // ---- signs, and nailed pages, near where people live
            start.accept(com.faceless.haunt.Proxy.Mission.POST_SIGNS);
            for (int i = data.missionGoal, k = 0; i > 0; i--, k++) {
                player.setItemInHand(hand, new ItemStack(Items.OAK_SIGN));
                click.accept(c.offset(-10 + k * 2, -1, 8), net.minecraft.core.Direction.UP);
            }
            helper.assertTrue(data.missionType.isEmpty(), "signs: neighbour alive " + neighbour.isAlive() + " at " + neighbour.blockPosition().subtract(c)
                    + ", near people " + com.faceless.haunt.Proxy.nearPeople(player, c.offset(-10, 0, 8)) + ", there: " + level.getBlockState(c.offset(-10, 0, 8))
                    + ", geared " + com.faceless.haunt.Proxy.geared(player, data) + ", anger " + data.proxyAnger);
            finished.accept("putting up signs");
            start.accept(com.faceless.haunt.Proxy.Mission.NAIL_PAGES);
            for (int i = data.missionGoal, k = 0; i > 0; i--, k++) {
                BlockPos wall = c.offset(-10 + k * 2, 0, 10);
                level.setBlock(wall, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModBlocks.NAILED_PAGES.get().asItem()));
                click.accept(wall, net.minecraft.core.Direction.NORTH);
            }
            finished.accept("nailing pages up");

            // ---- stick totems, close together
            start.accept(com.faceless.haunt.Proxy.Mission.BUILD_TOTEMS);
            for (int i = data.missionGoal, k = 0; i > 0; i--, k++) {
                player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModBlocks.STICK_TOTEM.get().asItem()));
                click.accept(c.offset(-3 + k, -1, 3), net.minecraft.core.Direction.UP);
            }
            fiveSeconds.run();
            finished.accept("building totems");

            // ---- an altar: three dead logs, his mark on the top one, dark stone bricks round its foot
            start.accept(com.faceless.haunt.Proxy.Mission.BUILD_ALTAR);
            BlockPos foot = c.offset(4, 0, -3);
            for (int h = 0; h < 3; h++) level.setBlock(foot.above(h), com.faceless.registry.ModBlocks.DEAD_LOG.get().defaultBlockState(), 3);
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                level.setBlock(foot.relative(d), com.faceless.registry.ModBlocks.DARK_STONE_BRICKS.get().defaultBlockState(), 3);
            }
            player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModItems.CHARCOAL.get()));
            click.accept(foot.above(2), net.minecraft.core.Direction.SOUTH);
            fiveSeconds.run();
            finished.accept("building his altar");

            // ---- stealing: out of a chest near people
            start.accept(com.faceless.haunt.Proxy.Mission.STEAL);
            var wanted = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(data.missionTarget));
            var chest = new net.minecraft.world.SimpleContainer(27);
            chest.setItem(0, new ItemStack(wanted, data.missionGoal));
            player.getInventory().items.replaceAll(st -> ItemStack.EMPTY); // (not what they're wearing)
            var menu = net.minecraft.world.inventory.ChestMenu.threeRows(1, player.getInventory(), chest);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open(player, menu));
            player.getInventory().add(chest.removeItemNoUpdate(0));
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close(player, menu));
            finished.accept("stealing");

            // ---- someone else: killed; and another, lured (kept by the trees, outside, at night)
            ServerPlayer victim = survivalPlayer(level, "Marked", c.offset(3, 0, 3));
            start.accept(com.faceless.haunt.Proxy.Mission.KILL_PLAYER);
            data.missionTarget = "Marked";
            victim.setHealth(0f); // (someone who's only just arrived can't be hurt for a few seconds: this is the blow landing)
            victim.die(level.damageSources().playerAttack(player));
            finished.accept("killing them");
            level.getServer().getPlayerList().remove(victim);

            ServerPlayer lured = survivalPlayer(level, "Lured", c.offset(2, 0, 0));
            start.accept(com.faceless.haunt.Proxy.Mission.LURE);
            data.missionTarget = "Lured";
            level.setBlock(c.offset(4, 0, 2), Blocks.OAK_LOG.defaultBlockState(), 3);
            long was = level.getDayTime();
            level.setDayTime(18000);
            afterDelay(helper, 5, () -> { // (once it's dark)
            player.tickCount = 1;
            for (int sec = 0; sec < 600 && !data.missionType.isEmpty(); sec++) com.faceless.haunt.Proxy.tick(player, data, now);
            level.setDayTime(was);
            finished.accept("luring them");
            level.getServer().getPlayerList().remove(lured);

            neighbour.discard();
            for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(c).inflate(14),
                    e -> !(e instanceof net.minecraft.world.entity.player.Player))) e.discard();
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-12, -1, -12), c.offset(12, 8, 12))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            data.proxy = false;
            helper.succeed(); // (its chunks stay loaded: tests alongside may be using them too)
            });
        });
    }

    /**
     * The work his villagers give, done in their village: his figures stood up, his marks drawn, his pages nailed up,
     * their bell rung in the night, their lights put out, their animals killed, their iron guard brought down. Each is
     * paid when it's done; none of it counts far from that village.
     */
    @GameTest(template = "empty", batch = "villagerwork", timeoutTicks = 400)
    public static void villagerWorkCanBeDone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).offset(-800, 30, 0); // (well away from every other test)
        whenReady(helper, c, 14, () -> {
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-12, -1, -12), c.offset(12, 8, 12))) {
                level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            ServerPlayer player = mock(helper);
            player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f);
            var d = player.getData(com.faceless.registry.ModAttachments.HAUNT);
            var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
            long was = level.getDayTime();
            level.setDayTime(18000);
            final int[] done = {d.vqDone};
            java.util.function.BiConsumer<String, Integer> given = (kind, count) -> {
                d.vqType = kind;
                d.vqCount = count;
                d.vqProgress = 0;
                d.vqCenter = c;
                d.vqFromName = "Hollis";
                d.vqDeadline = level.getGameTime() + 24000;
            };
            java.util.function.Consumer<String> paid = what -> {
                helper.assertTrue(d.vqType.isEmpty() && d.vqDone == done[0] + 1, what + " should be done and paid: " + d.vqProgress + "/" + d.vqCount);
                done[0] = d.vqDone;
            };
            java.util.function.BiConsumer<BlockPos, net.minecraft.core.Direction> click = (at, face) -> {
                var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), face, at, false);
                player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, hand, hit));
            };

            given.accept(com.faceless.village.VillagerQuests.TOTEMS, 3);
            for (int k = 0; k < 3; k++) {
                player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModBlocks.STICK_TOTEM.get().asItem()));
                click.accept(c.offset(-4 + k * 2, -1, 4), net.minecraft.core.Direction.UP);
            }
            paid.accept("his figures");

            given.accept(com.faceless.village.VillagerQuests.MARKS, 3);
            player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModItems.CHARCOAL.get()));
            for (int k = 0; k < 3; k++) {
                BlockPos wall = c.offset(-6 + k * 2, 1, -8);
                level.setBlock(wall, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                click.accept(wall, net.minecraft.core.Direction.SOUTH);
            }
            paid.accept("his marks");

            given.accept(com.faceless.village.VillagerQuests.PAGES, 2);
            for (int k = 0; k < 2; k++) {
                BlockPos wall = c.offset(2 + k * 2, 1, -8);
                level.setBlock(wall, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModBlocks.NAILED_PAGES.get().asItem()));
                click.accept(wall, net.minecraft.core.Direction.SOUTH);
            }
            paid.accept("his pages");

            given.accept(com.faceless.village.VillagerQuests.BELL, 2);
            BlockPos bell = c.offset(6, 0, 6);
            level.setBlock(bell, Blocks.BELL.defaultBlockState(), 3);
            var ring = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(bell), net.minecraft.core.Direction.NORTH, bell, false);
            for (int k = 0; k < 2; k++) {
                com.faceless.village.VillagerQuests.onUseBlock(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player, hand, bell, ring));
            }
            paid.accept("ringing the bell");

            given.accept(com.faceless.village.VillagerQuests.ANIMALS, 2);
            for (int k = 0; k < 2; k++) {
                var cow = net.minecraft.world.entity.EntityType.COW.create(level);
                cow.moveTo(c.getX() - 6.5, c.getY(), c.getZ() + 8.5, 0f, 0f);
                level.addFreshEntity(cow);
                cow.hurt(level.damageSources().playerAttack(player), 1000f);
            }
            paid.accept("their animals");

            given.accept(com.faceless.village.VillagerQuests.GOLEM, 1);
            var golem = net.minecraft.world.entity.EntityType.IRON_GOLEM.create(level);
            golem.moveTo(c.getX() + 8.5, c.getY(), c.getZ() - 4.5, 0f, 0f);
            level.addFreshEntity(golem);
            golem.hurt(level.damageSources().playerAttack(player), 1000f);
            paid.accept("their iron guard");

            // a long way from that village, it doesn't count
            given.accept(com.faceless.village.VillagerQuests.MARKS, 1);
            d.vqCenter = c.offset(500, 0, 0);
            player.setItemInHand(hand, new ItemStack(com.faceless.registry.ModItems.CHARCOAL.get()));
            BlockPos far = c.offset(0, 1, -8);
            level.setBlock(far, Blocks.OAK_PLANKS.defaultBlockState(), 3);
            click.accept(far, net.minecraft.core.Direction.SOUTH);
            helper.assertTrue(d.vqProgress == 0 && !d.vqType.isEmpty(), "not in their village: it doesn't count");

            d.vqType = "";
            d.vqCenter = null;
            level.setDayTime(was);
            for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(c).inflate(14),
                    e -> !(e instanceof net.minecraft.world.entity.player.Player))) e.discard();
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-12, -1, -12), c.offset(12, 8, 12))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            helper.succeed(); // (its chunks stay loaded: tests alongside may be using them too)
        });
    }

    /**
     * What people put round their homes (see world/Wards): a lit incense burner, salt and a charm each keep him off the
     * ground near them, a cold burner doesn't, and all of it is used up by turning him away, so he's never kept out
     * for good. An incense burner burns down by itself; the recipes are there.
     */
    @GameTest(template = "empty", batch = "wards")
    public static void wardsKeepHimOffForAWhile(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(-800, 0, 400);
        level.setChunkForced(c.getX() >> 4, c.getZ() >> 4, true);
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-4, -1, -4), c.offset(4, -1, 4))) level.setBlock(q, Blocks.STONE.defaultBlockState(), 2);
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-4, 0, -4), c.offset(4, 3, 4))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
        var burner = com.faceless.registry.ModBlocks.INCENSE_BURNER.get();
        var charges = com.faceless.block.IncenseBurnerBlock.CHARGES;

        // a cold burner keeps nothing out; with incense in it, it does (and a long way off, it doesn't)
        level.setBlock(c, burner.defaultBlockState(), 3);
        helper.assertTrue(!com.faceless.world.Wards.covers(level, c.offset(3, 0, 0)), "a cold burner does nothing");
        ServerPlayer player = mock(helper);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.faceless.registry.ModItems.INCENSE.get(), 3));
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(c), net.minecraft.core.Direction.UP, c, false);
        level.getBlockState(c).useItemOn(player.getMainHandItem(), level, player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(level.getBlockState(c).getValue(charges) == 2, "incense lights it: " + level.getBlockState(c));
        helper.assertTrue(com.faceless.world.Wards.covers(level, c.offset(3, 0, 0)), "lit, it keeps him off");
        helper.assertTrue(com.faceless.world.Wards.covers(level, c.offset(10, 2, 0)), "a good way round it");
        helper.assertTrue(!com.faceless.world.Wards.covers(level, c.offset(20, 0, 0)), "but not everywhere");
        // it burns down by itself
        level.getBlockState(c).tick(level, c, level.getRandom());
        helper.assertTrue(level.getBlockState(c).getValue(charges) == 1, "it burns down");
        // he comes to kill: turned away, and that's the last of it
        helper.assertTrue(com.faceless.world.Wards.turnAway(level, c.offset(2, 0, 0), true), "turned away");
        helper.assertTrue(level.getBlockState(c).getValue(charges) == 0, "which uses it up");
        helper.assertTrue(!com.faceless.world.Wards.turnAway(level, c.offset(2, 0, 0), true), "and the next time, nothing stops him");
        level.setBlock(c, Blocks.AIR.defaultBlockState(), 3);

        // salt: only close by; scattered when he comes to kill
        var salt = com.faceless.registry.ModBlocks.SALT.get();
        level.setBlock(c, salt.defaultBlockState(), 3);
        level.setBlock(c.east(), salt.defaultBlockState(), 3);
        helper.assertTrue(com.faceless.world.Wards.covers(level, c.offset(0, 0, 2)), "salt keeps him off, close by");
        helper.assertTrue(!com.faceless.world.Wards.covers(level, c.offset(0, 0, 5)), "only close by");
        helper.assertTrue(com.faceless.world.Wards.turnAway(level, c.offset(0, 0, 1), true), "salt turns him away");
        helper.assertTrue(level.getBlockState(c).isAir() && level.getBlockState(c.east()).isAir(), "and is scattered");
        helper.assertTrue(!com.faceless.world.Wards.covers(level, c.offset(0, 0, 1)), "so it's gone");

        // a charm: frays with each scare it turns away, and in the end comes apart
        var charm = com.faceless.registry.ModBlocks.WARD_CHARM.get();
        level.setBlock(c.above(), charm.defaultBlockState(), 3);
        helper.assertTrue(com.faceless.world.Wards.covers(level, c.offset(5, 0, 0)), "a charm keeps him out of the room");
        int turned = 0;
        boolean turnedOver = false;
        while (turned < 400 && !level.getBlockState(c.above()).isAir()) {
            // now and then he leaves it hanging upside down: it does nothing until it's set right (a touch does it)
            if (level.getBlockState(c.above()).getValue(com.faceless.block.WardCharmBlock.FLIPPED)) {
                turnedOver = true;
                helper.assertTrue(!com.faceless.world.Wards.covers(level, c.offset(1, 0, 0)), "upside down, it keeps nothing out");
                level.getBlockState(c.above()).useWithoutItem(level, player,
                        new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(c.above()), net.minecraft.core.Direction.NORTH, c.above(), false));
                helper.assertTrue(com.faceless.world.Wards.covers(level, c.offset(1, 0, 0)), "set right, it works again");
            }
            if (com.faceless.world.Wards.turnAway(level, c.offset(1, 0, 0), false)) turned++;
        }
        helper.assertTrue(turned >= 3 && turned < 200, "a charm turns away a few things, not everything: " + turned);
        helper.assertTrue(level.getBlockState(c.above()).isAir(), "then it comes apart");

        // when he comes to kill and is turned away, he always leaves a sign that he was there
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-12, -2, -12), c.offset(12, 5, 12))) {
            var st = level.getBlockState(q);
            if (st.is(com.faceless.registry.ModBlocks.CLAW_MARKS.get()) || st.is(com.faceless.registry.ModBlocks.HIS_MARK.get())) level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
        }
        level.setBlock(c.offset(3, 0, 3), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(c.offset(3, 1, 3), Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(c, salt.defaultBlockState(), 3);
        helper.assertTrue(com.faceless.world.Wards.turnAway(level, c.offset(0, 0, 1), true), "turned away again");
        int signs = 0;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-26, -4, -26), c.offset(26, 6, 26))) {
            var st = level.getBlockState(q);
            if (st.is(com.faceless.registry.ModBlocks.CLAW_MARKS.get()) || st.is(com.faceless.registry.ModBlocks.HIS_MARK.get())) {
                signs++;
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        helper.assertTrue(signs == 1, "he leaves a sign that he tried: " + signs);
        level.setBlock(c.offset(3, 0, 3), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(c.offset(3, 1, 3), Blocks.AIR.defaultBlockState(), 3);

        // his proxies are sent to break them: other people's count, their own don't
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = level.getServer().overworld().getGameTime();
        com.faceless.haunt.Proxy.become(player, data, now);
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(com.faceless.registry.ModItems.HOOD.get()));
        player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 2.5, 0f, 0f);
        com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.BREAK_WARDS);
        helper.assertTrue("BREAK_WARDS".equals(data.missionType) && data.missionGoal == 2, "sent to break them: " + data.missionType + " " + data.missionGoal);
        int done = data.missionsDone;
        level.setBlock(c, salt.defaultBlockState(), 3);
        com.faceless.world.Wards.placedBy(level, c, player); // their own
        player.gameMode.destroyBlock(c);
        helper.assertTrue(data.missionProgress == 0, "their own doesn't count");
        level.setBlock(c, salt.defaultBlockState(), 3);
        level.setBlock(c.east(), burner.defaultBlockState().setValue(charges, 4), 3);
        player.gameMode.destroyBlock(c);
        helper.assertTrue(data.missionProgress == 1, "someone else's salt counts (even standing in the smoke): " + data.missionProgress);
        player.gameMode.destroyBlock(c.east());
        helper.assertTrue(data.missionType.isEmpty() && data.missionsDone == done + 1, "and that's the job done: " + data.missionType);

        // wind chimes keep nothing out
        level.setBlock(c.above(2), com.faceless.registry.ModBlocks.WIND_CHIMES.get().defaultBlockState(), 3);
        helper.assertTrue(!com.faceless.world.Wards.covers(level, c), "chimes only warn");
        com.faceless.world.Wards.ring(level, net.minecraft.world.phys.Vec3.atCenterOf(c.offset(6, 0, 0)));
        level.setBlock(c.above(2), Blocks.AIR.defaultBlockState(), 3);

        // and all of it can be made
        var recipes = level.getServer().getRecipeManager();
        for (String name : new String[] {"incense_burner", "incense", "salt", "ward_charm", "wind_chimes"}) {
            helper.assertTrue(recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("faceless", name)).isPresent(), "recipe: " + name);
        }
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-4, -1, -4), c.offset(4, -1, 4))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
        helper.succeed();
    }

    /**
     * Where you stand with him: eight steps, from marked for death up to useful. Kind words stop at wary; only being of
     * use (his work, offerings) gets past it; and the worse he thinks of you, the more he's at you.
     */
    @GameTest(template = "empty", batch = "standing")
    public static void standingHasEightSteps(GameTestHelper helper) {
        var S = Him.Standing.class;
        int[] at = {-100, -80, -50, -30, -15, 0, 12, 25};
        Him.Standing[] want = Him.Standing.values();
        helper.assertTrue(want.length == 8, "eight of them");
        for (int i = 0; i < at.length; i++) {
            helper.assertTrue(Him.Standing.of(at[i]) == want[i], at[i] + " should be " + want[i] + ": " + Him.Standing.of(at[i]));
            if (i > 0) helper.assertTrue(want[i].pressure < want[i - 1].pressure, "the better he thinks of you, the less he's at you");
            // (the old, coarse split still holds: hated and worse is hostile)
            helper.assertTrue((Him.Tier.of(at[i]) == Him.Tier.HOSTILE) == (i <= 2), "hostile from hated down: " + at[i]);
        }
        ServerPlayer player = mock(helper);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        Him.set(player, 0);
        for (int i = 0; i < 60; i++) Him.add(player, 10, null);
        helper.assertTrue(data.affection == Him.KIND_CEILING && Him.standing(data) == Him.Standing.WARY, "kindness stops at wary: " + data.affection);
        Him.earn(player, 3);
        helper.assertTrue(Him.standing(data) == Him.Standing.TOLERATED, "being of use gets past it: " + data.affection);
        Him.add(player, 10, null);
        helper.assertTrue(data.affection == 12, "and words still add nothing there: " + data.affection);
        for (int i = 0; i < 30; i++) Him.earn(player, 2);
        helper.assertTrue(data.affection == Him.CEILING && Him.standing(data) == Him.Standing.USEFUL, "useful is as far as it goes: " + data.affection);
        Him.add(player, -30, null);
        helper.assertTrue(Him.standing(data).disliked(), "and it's lost much faster than it's earned: " + data.affection);
        Him.set(player, 0);
        helper.succeed();
    }

    /**
     * Working for him pays, more the further he trusts you, and each step of trust brings a gift and a lasting perk.
     * Failing him gets worse each time: sickness, then he takes things back, a last warning, and the fourth time he's
     * finished with you (no longer his, no rank, hunted). A job done makes up for one failure.
     */
    @GameTest(template = "empty", batch = "proxypay")
    public static void proxyPayAndPunishment(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = mock(helper);
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        long now = level.getServer().overworld().getGameTime();
        var P = com.faceless.haunt.Proxy.Mission.MARK_TREES;
        com.faceless.haunt.Proxy.become(player, data, now);
        Him.set(player, 0);
        helper.assertTrue(com.faceless.haunt.Proxy.PERKS.length == 7, "a perk for each level");

        // pay grows with trust
        data.missionsDone = 0;
        int few = com.faceless.haunt.Proxy.payForTest(player, data).size();
        data.missionsDone = 18;
        var best = com.faceless.haunt.Proxy.payForTest(player, data);
        helper.assertTrue(few == 1 && best.size() == 4, "more of it the more he trusts you: " + few + " then " + best.size());
        for (ItemStack st : best) helper.assertTrue(!st.isEmpty(), "real things");

        // a step of trust: a gift, and standing earned
        data.missionsDone = 2;
        player.getInventory().clearContent();
        com.faceless.haunt.Proxy.assign(player, data, now, P);
        helper.assertTrue(com.faceless.haunt.Proxy.adminComplete(player, data, now), "done");
        helper.assertTrue(com.faceless.haunt.Proxy.level(data) == 1 && player.getInventory().countItem(Items.IRON_INGOT) >= 16
                && player.getInventory().countItem(Items.GOLDEN_APPLE) >= 2, "the first step's gift");
        helper.assertTrue(data.affection == 2, "and it counts with him: " + data.affection);
        // (the first perk: rotten flesh feeds them, and doesn't sicken them)
        player.getFoodData().setFoodLevel(4);
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HUNGER, 600, 0));
        com.faceless.haunt.Proxy.onEaten(new net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Finish(player,
                new ItemStack(Items.ROTTEN_FLESH), 0, ItemStack.EMPTY));
        helper.assertTrue(player.getFoodData().getFoodLevel() == 8 && !player.hasEffect(net.minecraft.world.effect.MobEffects.HUNGER),
                "and he can live on rotten flesh now: " + player.getFoodData().getFoodLevel());

        // failing: one, two (he takes things back), three, and the fourth is the end
        java.util.function.IntConsumer failOnce = n -> {
            com.faceless.haunt.Proxy.assign(player, data, now, P);
            helper.assertTrue(com.faceless.haunt.Proxy.adminFail(player, data, now), "failed " + n);
        };
        player.getInventory().clearContent();
        player.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        player.getInventory().add(new ItemStack(Items.DIRT, 5));
        failOnce.accept(1);
        helper.assertTrue(data.proxyFails == 1 && player.getInventory().countItem(Items.DIAMOND) == 5, "once: a warning");
        failOnce.accept(2);
        helper.assertTrue(data.proxyFails == 2 && player.getInventory().countItem(Items.DIAMOND) == 0
                && player.getInventory().countItem(Items.DIRT) == 5, "twice: he takes back what's worth taking");
        // a job done makes up for one
        com.faceless.haunt.Proxy.assign(player, data, now, P);
        com.faceless.haunt.Proxy.adminComplete(player, data, now);
        helper.assertTrue(data.proxyFails == 1, "work makes up for it: " + data.proxyFails);
        failOnce.accept(2);
        failOnce.accept(3);
        helper.assertTrue(data.proxy && data.proxyFails == 3, "three: still his, just");
        failOnce.accept(4);
        helper.assertTrue(!data.proxy && data.missionsDone == 0 && data.proxyFails == 0, "four: he's finished with them");
        helper.assertTrue(Him.standing(data) == Him.Standing.HUNTED, "and he's after them: " + Him.standing(data));
        Him.set(player, 0);
        helper.succeed();
    }

    /**
     * His woods are laid over the ordinary world's biomes: in patches, forest and taiga become the Slender Woods (and
     * nothing else does); the game can still work out what to generate where with them added; and the biome has its
     * trees, his pale trees, and no animals.
     */
    @GameTest(template = "empty", batch = "woods")
    public static void slenderWoodsGrowInTheForest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var access = level.registryAccess();
        var biomes = access.registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        var woods = biomes.getHolderOrThrow(com.faceless.world.Woods.BIOME);
        helper.assertTrue(woods.value().getMobSettings().getMobs(net.minecraft.world.entity.MobCategory.CREATURE).isEmpty(), "nothing lives there");
        var preset = access.registryOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD);
        long seed = 12345L;
        var source = new com.faceless.world.WoodsBiomeSource(net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(preset),
                java.util.List.of(new com.faceless.world.WoodsBiomeSource.Kind(woods, com.faceless.world.Woods.BECOMES, com.faceless.world.Woods.TAKES_IN)), seed);
        helper.assertTrue(source.possibleBiomes().contains(woods), "it's one of the world's biomes now");
        // (this throws if his biome's features can't be ordered with everyone else's)
        var steps = net.minecraft.world.level.biome.FeatureSorter.buildFeaturesPerStep(java.util.List.copyOf(source.possibleBiomes()),
                b -> b.value().getGenerationSettings().features(), true);
        helper.assertTrue(!steps.isEmpty(), "the world can still be generated");
        var names = new java.util.HashSet<String>();
        for (var step : woods.value().getGenerationSettings().features()) for (var f : step) f.unwrapKey().ifPresent(k -> names.add(k.location().toString()));
        helper.assertTrue(names.contains("faceless:woods_trees") && names.contains("faceless:woods_spindly_tree"), "his trees grow there: " + names);

        // a real overworld's climate, over 8 km by 8 km: some of the forest is his, and nothing but forest and grass
        var random = net.minecraft.world.level.levelgen.RandomState.create(access.asGetterLookup(),
                net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD, seed);
        var plain = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(preset);
        int his = 0, forest = 0, wrong = 0, all = 0;
        for (int x = -1000; x < 1000; x += 8) for (int z = -1000; z < 1000; z += 8) {
            var was = plain.getNoiseBiome(x, 20, z, random.sampler());
            var is = source.getNoiseBiome(x, 20, z, random.sampler());
            all++;
            if (was.is(com.faceless.world.Woods.BECOMES)) forest++;
            if (is.is(com.faceless.world.Woods.BIOME)) {
                his++;
                if (!was.is(com.faceless.world.Woods.BECOMES) && !was.is(com.faceless.world.Woods.TAKES_IN)) wrong++;
            } else if (is != was) wrong++;
        }
        helper.assertTrue(wrong == 0, "only forest and grass change, and only into his woods: " + wrong);
        // and where it's cold, his woods are the frozen ones: snowy taiga and groves, nothing else
        var frozen = biomes.getHolderOrThrow(com.faceless.world.Woods.FROZEN);
        helper.assertTrue(frozen.value().coldEnoughToSnow(new BlockPos(0, 70, 0)), "it snows there");
        var both = new com.faceless.world.WoodsBiomeSource(plain, java.util.List.of(
                new com.faceless.world.WoodsBiomeSource.Kind(woods, com.faceless.world.Woods.BECOMES, com.faceless.world.Woods.TAKES_IN),
                new com.faceless.world.WoodsBiomeSource.Kind(frozen, com.faceless.world.Woods.BECOMES_FROZEN, com.faceless.world.Woods.TAKES_IN_FROZEN)), seed);
        net.minecraft.world.level.biome.FeatureSorter.buildFeaturesPerStep(java.util.List.copyOf(both.possibleBiomes()),
                b -> b.value().getGenerationSettings().features(), true);
        int cold = 0, coldWrong = 0;
        for (int x = -3000; x < 3000; x += 12) for (int z = -3000; z < 3000; z += 12) {
            var is = both.getNoiseBiome(x, 20, z, random.sampler());
            if (!is.is(com.faceless.world.Woods.FROZEN)) continue;
            cold++;
            var was = plain.getNoiseBiome(x, 20, z, random.sampler());
            if (!was.is(com.faceless.world.Woods.BECOMES_FROZEN) && !was.is(com.faceless.world.Woods.TAKES_IN_FROZEN)) coldWrong++;
        }
        helper.assertTrue(cold > 0 && coldWrong == 0, "the frozen woods grow where it was snowy taiga or grove, and only there: " + cold + ", " + coldWrong);
        helper.assertTrue(forest > 0 && his > 0 && his * 100 / forest >= 3 && his * 100 / forest <= 30,
                "some of the forest is his: " + his + " of " + forest + " (of " + all + ")");
        // and wherever his woods are, they're woods: hardly any of it is in scraps
        String sizes = woodsAreWhole(both, random.sampler());
        com.faceless.Faceless.LOGGER.info("His woods: {}", sizes);
        helper.assertTrue(!sizes.startsWith("no:"), sizes);
        helper.succeed();
    }

    /** How big the pieces of his woods are, over 9.6 km by 9.6 km ("no: ..." if too much of it's in scraps under 150 blocks across, or there's hardly any). */
    private static String woodsAreWhole(net.minecraft.world.level.biome.BiomeSource source, net.minecraft.world.level.biome.Climate.Sampler sampler) {
        int n = 400, step = 6; // (biome steps: 24 blocks)
        boolean[][] his = new boolean[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            var b = source.getNoiseBiome((i - n / 2) * step, 17, (j - n / 2) * step, sampler);
            his[i][j] = b.is(com.faceless.world.Woods.BIOME) || b.is(com.faceless.world.Woods.FROZEN);
        }
        var sizes = new java.util.ArrayList<Integer>();
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
            if (!his[i][j]) continue;
            int size = 0;
            var todo = new java.util.ArrayDeque<int[]>();
            todo.add(new int[]{i, j});
            his[i][j] = false;
            while (!todo.isEmpty()) {
                int[] c = todo.poll();
                size++;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int a = c[0] + d[0], b = c[1] + d[1];
                    if (a < 0 || b < 0 || a >= n || b >= n || !his[a][b]) continue;
                    his[a][b] = false;
                    todo.add(new int[]{a, b});
                }
            }
            sizes.add(size * 24 * 24);
        }
        sizes.sort(null);
        long all = sizes.stream().mapToLong(Integer::longValue).sum(), scraps = sizes.stream().filter(a -> a < 150 * 150).mapToLong(Integer::longValue).sum();
        long whole = sizes.stream().filter(a -> a >= 150 * 150).count(), few = sizes.size() - whole;
        String said = whole + " woods and " + few + " scraps; middling wood " + (sizes.isEmpty() ? 0 : Math.round(Math.sqrt(sizes.stream().filter(a -> a >= 150 * 150).skip(whole / 2).findFirst().orElse(0)))) + " blocks across; "
                + (all == 0 ? 0 : scraps * 100 / all) + "% of it in scraps; " + all * 100 / (9600L * 9600L) + "% of the world";
        return whole < 6 || scraps * 100 > all * 2 ? "no: " + said : said;
    }

    /**
     * A friend's voice, used against you: each word someone says is kept on its own (when a transcript says which is
     * which) and put together into something they never said; things that call a person over are told from things
     * that don't. And real names: a word that could be one is spotted, and he's only sure whose it is once he's heard
     * it enough.
     */
    @GameTest(template = "empty", batch = "voicelures")
    public static void voicesAreCutUpAndNamesLearned(GameTestHelper helper) {
        var L = com.faceless.voice.VoiceLures.class;
        com.faceless.voice.VoiceLures.forgetAll();
        java.util.UUID tim = java.util.UUID.randomUUID();
        int rate = com.faceless.voice.VoiceAudio.RATE;
        short[] said = new short[rate * 3];
        for (int i = 0; i < said.length; i++) said[i] = (short) ((i / rate + 1) * 1000); // (which second each sample is from)
        var words = java.util.List.of(new com.faceless.ai.AssemblyAI.Word("Come", 200, 600, 0.9f), new com.faceless.ai.AssemblyAI.Word("here,", 1100, 1500, 0.9f),
                new com.faceless.ai.AssemblyAI.Word("Sam!", 2200, 2700, 0.9f), new com.faceless.ai.AssemblyAI.Word("mumble", 2800, 2900, 0.2f));
        com.faceless.voice.VoiceLures.learnWords(tim, said, words);
        helper.assertTrue(com.faceless.voice.VoiceLures.wordsKnown(tim) == 3, "each clear word is kept: " + com.faceless.voice.VoiceLures.wordsKnown(tim));
        var r = net.minecraft.util.RandomSource.create(1);
        short[] made = null;
        for (int i = 0; i < 60 && made == null; i++) {
            short[] one = com.faceless.voice.VoiceLures.stitch(tim, "Sam", r);
            if (one != null && one.length > rate * 3 / 2) made = one; // (the three-word one)
        }
        helper.assertTrue(made != null, "he can make them say something they didn't");
        // "sam ... come ... here": the third second, then the first, then the second
        java.util.List<Integer> order = new java.util.ArrayList<>();
        for (int i = 1000; i < made.length; i++) { // (a steady stretch: the middle of a word, not where it fades in or out)
            if (made[i] != 0 && made[i] == made[i - 1000] && (order.isEmpty() || order.get(order.size() - 1) != made[i] / 1000)) order.add(made[i] / 1000);
        }
        helper.assertTrue(order.equals(java.util.List.of(3, 1, 2)), "in a new order, their name first: " + order);
        helper.assertTrue(com.faceless.voice.VoiceLures.stitch(java.util.UUID.randomUUID(), "Sam", r) == null, "not from someone he's never heard");
        helper.assertTrue(com.faceless.voice.VoiceLures.calling("Hey, come over here!") && !com.faceless.voice.VoiceLures.calling("I need more iron."),
                "he knows what calls a person over");
        short[] far = com.faceless.voice.VoiceAudio.far(said, 1);
        helper.assertTrue(far.length == said.length, "their voice at its own speed (it has to pass for them)");
        com.faceless.voice.VoiceLures.forgetAll();

        // names
        var users = java.util.List.of("xX_Shadow_Xx", "Blocky99");
        helper.assertTrue("Tim".equals(com.faceless.ai.Names.candidate("Hey Tim, come look at this.", users)), "a name said to someone");
        helper.assertTrue("Tim".equals(com.faceless.ai.Names.candidate("Tim, where are you?", users)), "or said first");
        helper.assertTrue(com.faceless.ai.Names.candidate("Where did you put the iron? I need it.", users) == null, "no name, nothing to ask about");
        helper.assertTrue(com.faceless.ai.Names.candidate("Go ask Blocky99 about it.", users) == null, "a username isn't a real name");
        com.faceless.ai.Names.forgetVotes();
        java.util.UUID a = java.util.UUID.randomUUID(), b = java.util.UUID.randomUUID();
        helper.assertTrue(!com.faceless.ai.Names.vote(a, "Tim", 2), "once isn't enough");
        helper.assertTrue(com.faceless.ai.Names.vote(a, "tim", 2), "twice, clearly, is");
        helper.assertTrue(!com.faceless.ai.Names.vote(a, "Sam", 1) && !com.faceless.ai.Names.vote(b, "Sam", 1) && !com.faceless.ai.Names.vote(a, "Sam", 1)
                && !com.faceless.ai.Names.vote(b, "Sam", 1) && !com.faceless.ai.Names.vote(a, "Sam", 1) && !com.faceless.ai.Names.vote(b, "Sam", 1),
                "said in a crowd, it could be either of them");
        helper.assertTrue(com.faceless.ai.Names.vote(a, "Sam", 2) && true, "until it's clearly one of them");
        com.faceless.ai.Names.forgetVotes();
        // and once learned, it's what he calls them
        ServerPlayer player = mock(helper);
        com.faceless.ai.Memories.keepRealName(player, "tim");
        helper.assertTrue("tim".equals(com.faceless.ai.Memories.calledBy(player)), "he uses it");
        player.getData(com.faceless.registry.ModAttachments.HAUNT).facts.clear();
        helper.succeed();
    }

    /**
     * An abandoned camp: on level ground it's a cold fire, a tent, a barrel with what they left, and it never replaces
     * anything that's there; on ground that isn't level, nothing. And the things that happen only in someone's head are
     * sent to them and nobody else.
     */
    @GameTest(template = "empty", batch = "camp", timeoutTicks = 400)
    public static void campsAndWhatIsntThere(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(-800, 0, -400);
        whenReady(helper, c, 10, () -> {
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-9, -1, -9), c.offset(9, 5, 9))) {
                level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            // grass growing where the bedroll might go: it must still be there after
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) level.setBlock(c.relative(d, 4), Blocks.SHORT_GRASS.defaultBlockState(), 2);
            var feature = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE)
                    .getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE,
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("faceless", "camp")));
            helper.assertTrue(feature.place(level, level.getChunkSource().getGenerator(), level.getRandom(), c), "a camp, on level ground");
            helper.assertTrue(level.getBlockState(c).is(Blocks.CAMPFIRE) && !level.getBlockState(c).getValue(net.minecraft.world.level.block.CampfireBlock.LIT),
                    "a fire, long cold");
            int wool = 0, barrels = 0, glass = 0;
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-8, 0, -8), c.offset(8, 3, 8))) {
                var st = level.getBlockState(q);
                if (st.is(net.minecraft.tags.BlockTags.WOOL)) wool++;
                if (st.is(Blocks.SHORT_GRASS)) glass++;
                if (st.is(Blocks.BARREL)) {
                    barrels++;
                    var barrel = (net.minecraft.world.level.block.entity.BarrelBlockEntity) level.getBlockEntity(q);
                    barrel.unpackLootTable(null);
                    boolean any = false;
                    for (int i = 0; i < barrel.getContainerSize(); i++) if (!barrel.getItem(i).isEmpty()) any = true;
                    helper.assertTrue(any, "what they left is in the barrel");
                }
            }
            helper.assertTrue(wool >= 8 && barrels == 1 && glass == 4, "a tent and a barrel, and nothing knocked down for them: " + wool + " " + barrels + " " + glass);
            // on a slope: no camp
            level.setBlock(c.offset(20, -1, 0), Blocks.DIRT.defaultBlockState(), 2);
            helper.assertTrue(!feature.place(level, level.getChunkSource().getGenerator(), level.getRandom(), c.offset(20, 0, 0)), "not where the ground isn't level");
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-9, -1, -9), c.offset(20, 5, 9))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ItemFrame.class, new net.minecraft.world.phys.AABB(c).inflate(10))) e.discard();

            // how often the mind goes: more often the worse he thinks of you
            var calm = new com.faceless.haunt.HauntData();
            var hated = new com.faceless.haunt.HauntData();
            hated.affection = -95;
            long a = 0, b = 0;
            var rr = net.minecraft.util.RandomSource.create(3);
            for (int i = 0; i < 200; i++) {
                a += com.faceless.haunt.Atmosphere.mindGapForTest(calm, 2, rr);
                b += com.faceless.haunt.Atmosphere.mindGapForTest(hated, 3, rr);
            }
            helper.assertTrue(b * 2 < a, "the worse it is, the more they see things: " + a + " vs " + b);
            // and the mood builds: nothing before it starts, more each stage, more the worse he thinks of them
            helper.assertTrue(com.faceless.haunt.Atmosphere.level(calm, 0) == 0, "nothing before the haunting starts");
            helper.assertTrue(com.faceless.haunt.Atmosphere.level(calm, 1) < com.faceless.haunt.Atmosphere.level(calm, 2)
                    && com.faceless.haunt.Atmosphere.level(calm, 2) < com.faceless.haunt.Atmosphere.level(calm, 3), "more each stage");
            helper.assertTrue(com.faceless.haunt.Atmosphere.level(hated, 2) > com.faceless.haunt.Atmosphere.level(calm, 2)
                    && com.faceless.haunt.Atmosphere.level(hated, 3) <= 100, "more for those he hates, and never past everything");
            helper.succeed();
        });
    }

    /**
     * People who aren't there: a stranger with a made-up name stands watching one player; nobody else is sent them; and
     * the names are the kind real people pick, never one that's taken.
     */
    @GameTest(template = "empty", batch = "strangers")
    public static void strangersWhoArentThere(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var r = net.minecraft.util.RandomSource.create(5);
        var seen = new java.util.HashSet<String>();
        for (int i = 0; i < 200; i++) {
            String name = com.faceless.haunt.Strangers.name(r, java.util.List.of("ShadowWolf", "PixelFox"));
            helper.assertTrue(name.matches("[A-Za-z0-9_]{3,16}"), "a name the game would allow: " + name);
            helper.assertTrue(!name.equalsIgnoreCase("ShadowWolf") && !name.equalsIgnoreCase("PixelFox"), "never one that's taken");
            seen.add(name);
        }
        helper.assertTrue(seen.size() > 120, "and hardly ever the same one twice: " + seen.size());
        ServerPlayer player = mock(helper);
        ServerPlayer other = mock(helper);
        BlockPos here = player.blockPosition();
        for (int dx = -36; dx <= 36; dx++) for (int dz = -36; dz <= 36; dz++) {
            if (level.getBlockState(here.offset(dx, -1, dz)).isAir()) level.setBlock(here.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2);
        }
        helper.assertTrue(com.faceless.haunt.Strangers.appear(player, true), "someone joins, for them");
        var them = level.getEntitiesOfClass(com.faceless.entity.DoppelgangerEntity.class, player.getBoundingBox().inflate(64), d -> d.isVictim(player));
        helper.assertTrue(them.size() == 1 && them.get(0).isStranger() && them.get(0).hasCustomName(), "standing out there, with a name");
        helper.assertTrue(them.get(0).skin() >= 0 && them.get(0).skin() < com.faceless.haunt.Strangers.SKINS, "in a skin of their own: " + them.get(0).skin());
        for (int i = 0; i < com.faceless.haunt.Strangers.SKINS; i++) {
            helper.assertTrue(FacelessGameTests.class.getResource(String.format("/assets/faceless/textures/entity/players/p%02d.png", i)) != null, "skin " + i + " is there");
        }
        helper.assertTrue(them.get(0).distanceTo(player) > 8, "a way off: " + them.get(0).distanceTo(player));
        helper.assertTrue(them.get(0).broadcastToPlayer(player) && !them.get(0).broadcastToPlayer(other), "and nobody else can see them");
        // they talk: like anyone at first, then not; and they answer you
        helper.assertTrue(com.faceless.haunt.Strangers.wrongness(20 * 10) == 0 && com.faceless.haunt.Strangers.wrongness(20 * 60) == 1
                && com.faceless.haunt.Strangers.wrongness(20 * 120) == 2, "the longer they stay, the less right they are");
        String early = com.faceless.haunt.Strangers.line(20 * 5, r), late = com.faceless.haunt.Strangers.line(20 * 140, r);
        helper.assertTrue(!early.isEmpty() && !late.isEmpty() && !early.equals(late), "something to say, early and late");
        helper.assertTrue(java.util.Set.of("hey", "hi", "yo", "oh hi. didn't see you").contains(com.faceless.haunt.Strangers.answer("hello there", 20 * 5, r)),
                "a greeting gets one back");
        helper.assertTrue(java.util.Set.of("i can't leave", "he won't let me", "i tried").contains(com.faceless.haunt.Strangers.answer("go away", 20 * 140, r)),
                "and late on, the answers are wrong");
        for (int i = 0; i < 3; i++) com.faceless.haunt.Strangers.everySecond(them.get(0), player);
        helper.assertTrue(com.faceless.haunt.Strangers.onChat(player, "hey " + them.get(0).getCustomName().getString() + " who are you"), "talk to them and they'll answer");
        helper.assertTrue(!com.faceless.haunt.Strangers.onChat(other, "hello"), "nobody else is talking to anyone");
        // some of them are found again: on one of his trees, a day on, with their name and their skin
        var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
        data.strangerName = "ToastWalker";
        data.strangerSkin = 7;
        long now = level.getServer().overworld().getGameTime();
        data.strangerBodyAt = now - 10;
        for (BlockPos q : BlockPos.betweenClosed(here.offset(-50, -1, -50), here.offset(50, -1, 50))) {
            if (level.getBlockState(q).isAir() || level.getBlockState(q).is(Blocks.STONE)) level.setBlock(q, Blocks.DIRT.defaultBlockState(), 2);
        }
        player.setYRot(0f);
        player.setYHeadRot(0f);
        for (int i = 0; i < 400 && data.strangerBodyAt != 0; i++) com.faceless.haunt.Strangers.found(player, data, now);
        helper.assertTrue(data.strangerBodyAt == 0, "there's room for his tree somewhere");
        boolean found = false;
        for (var body : level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, player.getBoundingBox().inflate(64))) {
            if (body.name().getString().contains("ToastWalker")) found = true;
            body.discard();
        }
        helper.assertTrue(found, "and that's who is on it");
        for (BlockPos q : BlockPos.betweenClosed(here.offset(-52, -1, -52), here.offset(52, 24, 52))) {
            if (!level.getBlockState(q).isAir()) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
        }
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ItemFrame.class, player.getBoundingBox().inflate(64))) e.discard();
        data.facts.clear();
        them.get(0).discard();
        for (int dx = -36; dx <= 36; dx++) for (int dz = -36; dz <= 36; dz++) {
            if (level.getBlockState(here.offset(dx, -1, dz)).is(Blocks.STONE)) level.setBlock(here.offset(dx, -1, dz), Blocks.AIR.defaultBlockState(), 2);
        }
        helper.succeed();
    }

    /**
     * He sets friends against each other: a few things really move from one player's chest to a chest at a friend's
     * home (nothing made, nothing lost), boot prints are left on the ground between (only in empty air), and he'll tell
     * the one who was robbed where to look, once.
     */
    @GameTest(template = "empty", batch = "framing", timeoutTicks = 400)
    public static void framingAFriend(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(400, 0, -800);
        whenReady(helper, c.offset(20, 0, 0), 30, () -> {
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-6, -1, -6), c.offset(46, 3, 6))) {
                level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            ServerPlayer victim = mock(helper), friend = mock(helper);
            BlockPos theirs = c.offset(40, 0, 0);
            victim.setRespawnPosition(net.minecraft.world.level.Level.OVERWORLD, c, 0f, true, false);
            friend.setRespawnPosition(net.minecraft.world.level.Level.OVERWORLD, theirs, 0f, true, false);
            victim.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 3.5, 0f, 0f);
            friend.moveTo(theirs.getX() + 0.5, theirs.getY(), theirs.getZ() + 3.5, 0f, 0f);
            level.setBlock(c.offset(2, 0, 0), Blocks.CHEST.defaultBlockState(), 3);
            level.setBlock(theirs.offset(-2, 0, 0), Blocks.BARREL.defaultBlockState(), 3);
            var mine = (net.minecraft.world.Container) level.getBlockEntity(c.offset(2, 0, 0));
            var friends = (net.minecraft.world.Container) level.getBlockEntity(theirs.offset(-2, 0, 0));
            mine.setItem(0, new ItemStack(Items.DIAMOND, 7));
            mine.setItem(5, new ItemStack(Items.IRON_INGOT, 20));
            mine.setItem(11, new ItemStack(Items.BREAD, 3));
            level.setBlock(c.offset(5, 0, 0), Blocks.TORCH.defaultBlockState(), 2); // (something standing in the way of the prints)
            String blamed = com.faceless.haunt.Framing.frame(victim, friend);
            helper.assertTrue(blamed != null, "it can be done");
            int left = 0, there = 0;
            for (int i = 0; i < mine.getContainerSize(); i++) left += mine.getItem(i).getCount();
            for (int i = 0; i < friends.getContainerSize(); i++) there += friends.getItem(i).getCount();
            helper.assertTrue(there > 0 && left + there == 30, "their things are in the friend's chest now, all of them accounted for: " + left + " + " + there);
            int prints = 0;
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-6, 0, -6), c.offset(46, 2, 6))) {
                if (level.getBlockState(q).is(com.faceless.registry.ModBlocks.FOOTPRINTS.get())) prints++;
            }
            helper.assertTrue(prints >= 6, "boot prints between them: " + prints);
            helper.assertTrue(level.getBlockState(c.offset(5, 0, 0)).is(Blocks.TORCH), "and nothing knocked over for them");
            var data = victim.getData(com.faceless.registry.ModAttachments.HAUNT);
            String told = com.faceless.haunt.Framing.hint(data, victim.getRandom());
            helper.assertTrue(told != null && told.contains(blamed.toLowerCase(java.util.Locale.ROOT)), "he says where to look: " + told);
            helper.assertTrue(com.faceless.haunt.Framing.hint(data, victim.getRandom()) == null, "once");
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-6, -1, -6), c.offset(46, 3, 6))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(c).inflate(60))) e.discard();
            helper.succeed();
        });
    }

    /**
     * A missing person's trail: a backpack of theirs (a real Sophisticated Backpacks one, with their things in it), boot
     * prints on the ground, and at the end of it one of his trees with them on it, by name.
     */
    @GameTest(template = "empty", batch = "trail", timeoutTicks = 300)
    public static void missingPersonsTrail(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(-400, 0, -1200);
        whenReady(helper, c.offset(0, 0, 30), 40, 200, () -> {
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-12, -1, -6), c.offset(12, -1, 70))) level.setBlock(q, Blocks.DIRT.defaultBlockState(), 2);
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-12, 0, -6), c.offset(12, 20, 70))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            // a backpack, set down and filled
            var things = java.util.List.of(new ItemStack(Items.BREAD, 3), new ItemStack(Items.TORCH, 5));
            helper.assertTrue(com.faceless.world.Backpacks.leave(level, c.offset(6, 0, 0), net.minecraft.core.Direction.NORTH, things), "a backpack can be left");
            helper.assertTrue(com.faceless.world.Backpacks.is(level.getBlockState(c.offset(6, 0, 0))), "a real one: " + level.getBlockState(c.offset(6, 0, 0)));
            helper.assertTrue(com.faceless.world.Backpacks.count(level, c.offset(6, 0, 0)) == 8, "with their things in it: "
                    + com.faceless.world.Backpacks.count(level, c.offset(6, 0, 0)));
            level.setBlock(c.offset(6, 0, 1), Blocks.STONE.defaultBlockState(), 2);
            helper.assertTrue(!com.faceless.world.Backpacks.leave(level, c.offset(6, 0, 1), net.minecraft.core.Direction.NORTH, things), "never where something already is");
            level.setBlock(c.offset(6, 0, 0), Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(c.offset(6, 0, 1), Blocks.AIR.defaultBlockState(), 3);
            // the whole trail
            ServerPlayer player = mock(helper);
            player.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f); // (facing +z)
            player.setYHeadRot(0f);
            String who = com.faceless.haunt.MissingTrail.lay(player, true);
            helper.assertTrue(who != null, "a trail is laid");
            int prints = 0, packs = 0;
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-12, 0, -6), c.offset(12, 2, 70))) {
                var st = level.getBlockState(q);
                if (st.is(com.faceless.registry.ModBlocks.FOOTPRINTS.get())) prints++;
                if (com.faceless.world.Backpacks.is(st)) {
                    packs++;
                    helper.assertTrue(com.faceless.world.Backpacks.count(level, q) > 0, "what they carried is in it");
                }
            }
            helper.assertTrue(prints >= 3 && packs == 1, "boot prints, and their backpack on the way: " + prints + ", " + packs);
            boolean found = false;
            for (var body : level.getEntitiesOfClass(com.faceless.entity.CorpseEntity.class, new net.minecraft.world.phys.AABB(c).inflate(90))) {
                if (body.name().getString().contains(who)) found = true;
                body.discard();
            }
            helper.assertTrue(found, "and at the end of it, " + who + ", on his tree");
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-14, -1, -8), c.offset(14, 22, 72))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(c).inflate(90),
                    e -> e instanceof net.minecraft.world.entity.decoration.ItemFrame || e instanceof net.minecraft.world.entity.item.ItemEntity)) e.discard();
            player.getData(com.faceless.registry.ModAttachments.HAUNT).facts.clear();
            helper.succeed();
        });
    }

    /**
     * Fighting back, a little. A shrine (a lit burner in a ring of salt, charms round it) is somewhere nothing of his
     * reaches while it burns, and it's the fire that pays. He can be bought off for a day, for more each time. He's at
     * people who keep together less. And a friend can walk in after someone he's taken, and get them both a door.
     */
    @GameTest(template = "empty", batch = "fightback", timeoutTicks = 300)
    public static void shrinesBargainsAndCompany(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(1200, 0, 400);
        // (the second half runs a few seconds after the first: counted here, tick by tick. A delayed step asked for from
        // inside another callback can bring the whole test server down.)
        final int[] since = {-1};
        final Runnable[] rest = {null};
        helper.onEachTick(() -> {
            if (since[0] >= 0 && ++since[0] == 70 && rest[0] != null) rest[0].run();
        });
        whenReady(helper, c, 12, 200, () -> {
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-8, -1, -8), c.offset(8, 4, 8))) {
                level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            var W = com.faceless.world.Wards.class;
            var charges = com.faceless.block.IncenseBurnerBlock.CHARGES;
            // ---- a shrine
            level.setBlock(c, com.faceless.registry.ModBlocks.INCENSE_BURNER.get().defaultBlockState().setValue(charges, 4), 3);
            helper.assertTrue(!com.faceless.world.Wards.sanctuary(level, c.offset(1, 0, 0)), "a burner alone is only a burner");
            for (int i = -3; i <= 3; i++) for (BlockPos q : new BlockPos[] {c.offset(i, 0, -3), c.offset(i, 0, 3), c.offset(-3, 0, i), c.offset(3, 0, i)}) {
                level.setBlock(q, com.faceless.registry.ModBlocks.SALT.get().defaultBlockState(), 3);
            }
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos post = c.relative(d, 5);
                level.setBlock(post, Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(post.above(), Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(post.above().relative(d.getOpposite()), com.faceless.registry.ModBlocks.WARD_CHARM.get().defaultBlockState()
                        .setValue(com.faceless.block.WallDecalBlock.FACING, d.getOpposite()), 3);
            }
            rest[0] = () -> { // (what he knows of a place is a few seconds old)
                helper.assertTrue(com.faceless.world.Wards.shrine(level, c), "a lit burner, a ring of salt, four charms: a shrine");
                helper.assertTrue(com.faceless.world.Wards.sanctuary(level, c.offset(2, 0, 1)), "inside it is safe");
                helper.assertTrue(!com.faceless.world.Wards.sanctuary(level, c.offset(7, 0, 0)), "outside it isn't");
                helper.assertTrue(com.faceless.world.Wards.turnAway(level, c.offset(1, 0, 0), true), "he's turned away");
                helper.assertTrue(level.getBlockState(c).getValue(charges) == 3, "and it costs the fire one measure, nothing else: " + level.getBlockState(c));
                int salt = 0;
                for (BlockPos q : BlockPos.betweenClosed(c.offset(-4, 0, -4), c.offset(4, 0, 4))) if (level.getBlockState(q).is(com.faceless.registry.ModBlocks.SALT.get())) salt++;
                helper.assertTrue(salt == 24, "the salt's untouched: " + salt);

                // ---- a bargain
                ServerPlayer player = mock(helper);
                var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
                long now = level.getServer().overworld().getGameTime();
                helper.assertTrue(com.faceless.haunt.Deals.ask(player, "nice weather today") == null, "only when they ask");
                String price = com.faceless.haunt.Deals.ask(player, "what do you want from me");
                helper.assertTrue(price != null && price.contains("2 bottles") && data.dealBlood == 2 && !data.dealBody, "he names his price: " + price);
                helper.assertTrue(com.faceless.haunt.Deals.onOffering(player, data, 1, now) && data.peaceUntil == 0, "half paid: nothing yet");
                helper.assertTrue(com.faceless.haunt.Deals.onOffering(player, data, 1, now) && data.peaceUntil > now, "paid: a day");
                helper.assertTrue(com.faceless.haunt.Dread.resting(data, now + 100) && !com.faceless.haunt.Dread.resting(data, data.peaceUntil + 1), "he leaves them be, for that long");
                helper.assertTrue(com.faceless.haunt.Deals.blood(1) > com.faceless.haunt.Deals.blood(0) && com.faceless.haunt.Deals.body(2) && !com.faceless.haunt.Deals.body(1),
                        "and it costs more each time: then a body too");
                data.peaceUntil = 0;
                data.dealsMade = 0;

                // ---- company
                helper.assertTrue(com.faceless.haunt.Company.factor(2, true) < com.faceless.haunt.Company.factor(1, true)
                        && com.faceless.haunt.Company.factor(1, true) < 1.0 && com.faceless.haunt.Company.factor(0, true) > 1.0
                        && com.faceless.haunt.Company.factor(0, false) == 1.0, "together he's at you less; alone when you needn't be, more");
                ServerPlayer friend = mock(helper);
                player.moveTo(c.getX() + 2.5, c.getY(), c.getZ() + 6.5, 0f, 0f); // (clear of the charm posts)
                friend.moveTo(c.getX() + 2.5, c.getY(), c.getZ() + 1.5, 0f, 0f); // (looking +z: at them)
                friend.setYHeadRot(0f);
                helper.assertTrue(com.faceless.haunt.Company.with(player) >= 1 && com.faceless.haunt.Company.watched(player), "a friend looking at you: he won't take you");
                friend.setYRot(180f);
                friend.setYHeadRot(180f);
                helper.assertTrue(!com.faceless.haunt.Company.watched(player), "looking away, they're no help");

                // the one who's fallen behind a group is the one he goes for
                ServerPlayer third = mock(helper);
                friend.moveTo(c.getX() + 2.5, c.getY(), c.getZ() + 1.5, 0f, 0f);
                third.moveTo(c.getX() + 4.5, c.getY(), c.getZ() + 1.5, 0f, 0f);
                player.moveTo(c.getX() + 2.5, c.getY(), c.getZ() + 30.5, 0f, 0f);
                helper.assertTrue(com.faceless.haunt.Company.straggler(player) && !com.faceless.haunt.Company.straggler(friend) && !com.faceless.haunt.Company.straggler(third),
                        "one of three has fallen behind");
                helper.assertTrue(com.faceless.haunt.Company.factor(player) == com.faceless.haunt.Company.STRAGGLER && com.faceless.haunt.Company.factor(friend) < 1.0,
                        "and he's at them far more than at the two who kept together");
                player.moveTo(c.getX() + 3.5, c.getY(), c.getZ() + 3.5, 0f, 0f);
                helper.assertTrue(!com.faceless.haunt.Company.straggler(player), "back with the others, nobody is");
                third.discard();
                level.getServer().getPlayerList().remove(third);

                // ---- going in after someone
                var theirs = friend.getData(com.faceless.registry.ModAttachments.HAUNT);
                if (com.faceless.haunt.DeadForest.enter(friend, theirs)) {
                    helper.assertTrue(com.faceless.haunt.Rescue.wayOpen(friend.getUUID()), "where they vanished, the way in stays open");
                    helper.assertTrue(com.faceless.haunt.Rescue.follow(player, friend) && data.forest.active, "and someone can go in after them");
                    helper.assertTrue(player.level() == friend.level() && player.distanceTo(friend) > 10, "they come out somewhere near, not beside them");
                    player.teleportTo((ServerLevel) friend.level(), friend.getX() + 1, friend.getY(), friend.getZ(), 0f, 0f);
                    com.faceless.haunt.Rescue.step(level.getServer());
                    helper.assertTrue(theirs.forest.exitOpen && data.forest.exitOpen && data.forest.exitX == theirs.forest.exitX && data.forest.exitZ == theirs.forest.exitZ,
                            "found: one door, for both of them");
                    com.faceless.haunt.DeadForest.finish(player, data, true);
                    com.faceless.haunt.DeadForest.finish(friend, theirs, true);
                }
                com.faceless.haunt.Rescue.forget();
                for (BlockPos q : BlockPos.betweenClosed(c.offset(-8, -1, -8), c.offset(8, 4, 8))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
                data.facts.clear();
                helper.succeed();
            };
            since[0] = 0;
        });
    }

    /**
     * Light you carry lights the way (real light, in empty air, gone again after you); he can put a carried flame out
     * (a torch is gone, a lantern goes dark until it's lit again) but not a flashlight; and what his proxies need is the
     * black, which only he gives, not blood.
     */
    @GameTest(template = "empty", batch = "light", timeoutTicks = 300)
    public static void carriedLightAndTheBlack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(1200, 0, -400);
        whenReady(helper, c, 10, 200, () -> {
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-6, -1, -6), c.offset(6, 4, 6))) {
                level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            var L = com.faceless.haunt.CarriedLight.class;
            helper.assertTrue(com.faceless.haunt.CarriedLight.glow(new ItemStack(Items.LANTERN)) > com.faceless.haunt.CarriedLight.glow(new ItemStack(Items.TORCH))
                    && com.faceless.haunt.CarriedLight.glow(new ItemStack(Items.TORCH)) > 0 && com.faceless.haunt.CarriedLight.glow(new ItemStack(Items.STICK)) == 0,
                    "a lantern's brighter than a torch; a stick isn't a light");
            ServerPlayer player = survivalPlayer(level, "Lit", c);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH, 3));
            final int[] t = {0};
            final boolean[] done = {false};
            eachTick(helper, () -> {
                if (done[0]) return;
                t[0]++;
                if (t[0] % 2 == 0) com.faceless.haunt.CarriedLight.tick(player); // (a test's player isn't ticked by the game)
                if (t[0] == 12) {
                    int lights = 0;
                    for (BlockPos q : BlockPos.betweenClosed(c.offset(-3, 0, -3), c.offset(3, 3, 3))) if (level.getBlockState(q).is(Blocks.LIGHT)) lights++;
                    helper.assertTrue(lights == 1, "the torch in their hand lights where they stand: " + lights);
                    // he puts it out: one torch gone
                    helper.assertTrue(com.faceless.haunt.CarriedLight.snuff(player) && player.getMainHandItem().getCount() == 2, "a torch he puts out is gone");
                    player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.LANTERN));
                    helper.assertTrue(com.faceless.haunt.CarriedLight.snuff(player), "and a lantern");
                    ItemStack lantern = player.getMainHandItem();
                    helper.assertTrue(lantern.is(Items.LANTERN) && com.faceless.haunt.CarriedLight.out(lantern) && com.faceless.haunt.CarriedLight.glow(lantern) == 0,
                            "goes dark, and gives no light");
                    helper.assertTrue(!com.faceless.haunt.CarriedLight.snuff(player), "there's nothing left to put out");
                } else if (t[0] == 30) {
                    int lights = 0;
                    for (BlockPos q : BlockPos.betweenClosed(c.offset(-3, 0, -3), c.offset(3, 3, 3))) if (level.getBlockState(q).is(Blocks.LIGHT)) lights++;
                    helper.assertTrue(lights == 0, "with the lantern out, the light's gone from the world too: " + lights);
                    com.faceless.haunt.CarriedLight.relight(player.getMainHandItem());
                    helper.assertTrue(com.faceless.haunt.CarriedLight.glow(player.getMainHandItem()) == 15, "lit again, it's a lantern again");
                    // a flashlight isn't a flame
                    ItemStack torch = new ItemStack(com.faceless.registry.ModItems.FLASHLIGHT.get());
                    com.faceless.item.FlashlightItem.setOn(torch, true);
                    player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, torch);
                    helper.assertTrue(!com.faceless.haunt.CarriedLight.snuff(player) && com.faceless.haunt.CarriedLight.carrying(player), "he can't put out a flashlight");
                } else if (t[0] == 40) {
                    int lights = 0;
                    for (BlockPos q : BlockPos.betweenClosed(c.offset(-6, 0, -6), c.offset(6, 4, 30))) if (level.getBlockState(q).is(Blocks.LIGHT)) lights++;
                    helper.assertTrue(lights >= 2, "and its beam reaches out ahead: " + lights);
                    player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    // ---- the black
                    var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
                    long now = level.getServer().overworld().getGameTime();
                    com.faceless.haunt.Proxy.become(player, data, now);
                    int dose = data.bloodDose;
                    com.faceless.death.BloodWork.drink(player);
                    helper.assertTrue(data.bloodDose == dose, "blood does nothing for them any more");
                    new ItemStack(com.faceless.registry.ModItems.BLACK_BOTTLE.get()).finishUsingItem(level, player);
                    helper.assertTrue(data.bloodDose == dose + 1, "the unknown substance is what they need now: " + data.bloodDose);
                    helper.assertTrue(com.faceless.haunt.Proxy.black(0) == 1 && com.faceless.haunt.Proxy.black(3) == 2 && com.faceless.haunt.Proxy.black(6) == 3,
                            "and he pays for work in it, more to those he trusts");
                    player.getInventory().clearContent();
                    player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(com.faceless.registry.ModItems.MASK.get()));
                    com.faceless.haunt.Proxy.assign(player, data, now, com.faceless.haunt.Proxy.Mission.MARK_TREES);
                    com.faceless.haunt.Proxy.adminComplete(player, data, now);
                    helper.assertTrue(player.getInventory().countItem(com.faceless.registry.ModItems.BLACK_BOTTLE.get()) == 1, "a job done: a bottle of it");
                    boolean recipe = false;
                    for (var holder : level.getServer().getRecipeManager().getRecipes()) {
                        if (holder.value().getResultItem(level.registryAccess()).is(com.faceless.registry.ModItems.BLACK_BOTTLE.get())) recipe = true;
                    }
                    helper.assertTrue(!recipe, "and there's no making it");
                } else if (t[0] == 52) {
                    int lights = 0;
                    for (BlockPos q : BlockPos.betweenClosed(c.offset(-6, 0, -6), c.offset(6, 4, 30))) if (level.getBlockState(q).is(Blocks.LIGHT)) lights++;
                    helper.assertTrue(lights == 0, "nothing left lit behind them: " + lights);
                    done[0] = true;
                    level.getServer().getPlayerList().remove(player);
                    for (BlockPos q : BlockPos.betweenClosed(c.offset(-6, -1, -6), c.offset(6, 4, 6))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
                    helper.succeed();
                }
            });
        });
    }

    /**
     * The service keys are kept like passwords: scrambled where they're stored, used by the mod, and never told to
     * anyone (the settings screen is only ever told whether each is set). And the settings can be changed by name, by
     * whoever runs the world and nobody else.
     */
    @GameTest(template = "empty", batch = "settings")
    public static void keysAreKeptLikePasswords(GameTestHelper helper) {
        var S = com.faceless.config.Secrets.class;
        helper.assertTrue(com.faceless.config.Secrets.roundTrips("gsk_test_0123456789abcdef"), "scrambled where it's kept, and read back whole");
        String had = com.faceless.config.Secrets.get(com.faceless.config.Secrets.OPENAI);
        com.faceless.config.Secrets.set(com.faceless.config.Secrets.OPENAI, "sk-test-SECRET-VALUE");
        helper.assertTrue("sk-test-SECRET-VALUE".equals(com.faceless.config.FacelessConfig.openaiKey()), "the mod can use it");
        var state = com.faceless.config.Settings.state("");
        helper.assertTrue(state.getCompound("keys").getBoolean("openai"), "the screen is told it's set");
        helper.assertTrue(!state.toString().contains("SECRET-VALUE"), "and never what it is");
        // in the world's own save, too, it isn't written plainly
        var saved = new net.minecraft.nbt.CompoundTag();
        helper.getLevel().getServer().overworld().getDataStorage().computeIfAbsent(
                new net.minecraft.world.level.saveddata.SavedData.Factory<>(() -> null, (t, p) -> null, null), "ambientwoods_keys")
                .save(saved, helper.getLevel().registryAccess());
        helper.assertTrue(saved.contains("openai") && !saved.toString().contains("SECRET-VALUE"), "not written plainly in the save: " + saved.getAllKeys());
        com.faceless.config.Secrets.set(com.faceless.config.Secrets.OPENAI, had);
        helper.assertTrue(had.isEmpty() == !com.faceless.config.Secrets.has(com.faceless.config.Secrets.OPENAI), "and it can be taken out again");

        // settings by name
        int was = com.faceless.config.FacelessConfig.RARITY.get();
        helper.assertTrue(com.faceless.config.Settings.set("eventSpacing", "7") && com.faceless.config.FacelessConfig.RARITY.get() == 7, "a number");
        helper.assertTrue(!com.faceless.config.Settings.set("eventSpacing", "99") && !com.faceless.config.Settings.set("eventSpacing", "lots"), "only a sensible one");
        helper.assertTrue(com.faceless.config.Settings.set("eventSpacing", String.valueOf(was)), "put back");
        boolean blood = com.faceless.config.FacelessConfig.BLOOD.get();
        helper.assertTrue(com.faceless.config.Settings.set("blood", String.valueOf(!blood)) && com.faceless.config.FacelessConfig.BLOOD.get() == !blood, "a switch");
        com.faceless.config.Settings.set("blood", String.valueOf(blood));
        helper.assertTrue(!com.faceless.config.Settings.set("groqApiKey", "x") && !com.faceless.config.Settings.set("nonsense", "true"), "nothing that isn't a setting");
        // someone who doesn't run the world is told there are none
        ServerPlayer nobody = survivalPlayer(helper.getLevel(), "Nobody", helper.absolutePos(new BlockPos(1, 1, 1)));
        var told = com.faceless.config.Settings.handle(nobody, "set:blood", "false");
        helper.assertTrue(told.getBoolean("denied") && !told.contains("opts") && com.faceless.config.FacelessConfig.BLOOD.get() == blood, "nobody else: nothing shown, nothing changed");
        helper.getLevel().getServer().getPlayerList().remove(nobody);
        helper.succeed();
    }

    /**
     * No cheating the dark: who can really see in it is the world's to say (a potion, yes; just being a player, no); and
     * what a player's game reports about itself is kept, and put in plain words for an operator.
     */
    @GameTest(template = "empty", batch = "antifullbright")
    public static void noSeeingInTheDarkUnearned(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper.getLevel(), "Peeker", helper.absolutePos(new BlockPos(1, 1, 1)));
        helper.assertTrue(!com.faceless.haunt.AntiFullbright.sees(player), "an ordinary player can't see in the dark");
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, 200));
        helper.assertTrue(com.faceless.haunt.AntiFullbright.sees(player), "with a real night-vision potion, they can");
        player.removeAllEffects();
        helper.assertTrue(!com.faceless.haunt.AntiFullbright.sees(player), "and not once it's worn off");
        var A = com.faceless.haunt.AntiFullbright.class;
        com.faceless.haunt.AntiFullbright.reported(player, com.faceless.haunt.AntiFullbright.BRIGHT);
        helper.assertTrue(com.faceless.haunt.AntiFullbright.flags(player) == 1, "what their game says of itself is kept");
        String told = com.faceless.haunt.AntiFullbright.describe(com.faceless.haunt.AntiFullbright.BRIGHT | com.faceless.haunt.AntiFullbright.SHADERS);
        helper.assertTrue(told.contains("brightness") && told.contains("shader"), "in plain words: " + told);
        helper.assertTrue(com.faceless.haunt.AntiFullbright.describe(0).isEmpty(), "nothing to say about an honest game");
        // and he comes for whoever tries it: not for a shader pack, and not once it's turned off
        helper.assertTrue(com.faceless.haunt.AntiFullbright.cheating(player), "drawing the dark as lit is cheating");
        com.faceless.haunt.AntiFullbright.reported(player, com.faceless.haunt.AntiFullbright.SHADERS);
        helper.assertTrue(!com.faceless.haunt.AntiFullbright.cheating(player), "a shader pack isn't");
        com.faceless.haunt.AntiFullbright.reported(player, com.faceless.haunt.AntiFullbright.BRIGHT);
        helper.assertTrue(com.faceless.haunt.AntiFullbright.take(player), "he's behind them");
        helper.assertTrue(!level0(helper).getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, player.getBoundingBox().inflate(8)).isEmpty(), "right behind them");
        for (var him : level0(helper).getEntitiesOfClass(com.faceless.entity.FacelessEntity.class, player.getBoundingBox().inflate(8))) him.discard();
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    /**
     * Where rain water stands: the ground has a figure for how wet it is, every column one for how wet it must be
     * before water lies on it. A hollow needs less than flat ground, earth more than stone, sand and the edge of a
     * drop never hold any. As the ground gets wetter a column gets a puddle, then a pool; a plant in the way is left
     * exactly as it is (the water is only noted under it); and as the ground dries it all goes again.
     */
    @GameTest(template = "empty", batch = "puddles", timeoutTicks = 300)
    public static void puddlesGatherAndDry(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(-1200, 0, 400);
        whenReady(helper, c, 12, 200, () -> {
            var puddle = com.faceless.registry.ModBlocks.PUDDLE.get();
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-9, -3, -9), c.offset(9, 6, 9))) {
                level.setBlock(q, q.getY() < c.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            int x = c.getX(), z = c.getZ();
            float flat = com.faceless.world.Ground.threshold(level, x, z);
            helper.assertTrue(!Float.isNaN(flat) && flat > 0f, "flat stone holds water, in time: " + flat);
            helper.assertTrue(Float.isNaN(com.faceless.world.Ground.threshold(level, x + 9, z)), "never at an edge, where it would run off");
            level.setBlock(c.offset(0, -1, 0), Blocks.SAND.defaultBlockState(), 2);
            helper.assertTrue(Float.isNaN(com.faceless.world.Ground.threshold(level, x, z)), "sand soaks it all up");
            level.setBlock(c.offset(0, -1, 0), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            float earth = com.faceless.world.Ground.threshold(level, x, z);
            helper.assertTrue(earth > flat, "earth soaks up more than stone: " + earth + " > " + flat);
            level.setBlock(c.offset(0, -1, 0), Blocks.STONE.defaultBlockState(), 2);
            // a hollow: the same spot, one block lower than everything round it
            float level4 = com.faceless.world.Ground.threshold(level, x + 4, z + 4);
            BlockPos hollow = c.offset(4, -1, 4);
            level.setBlock(hollow, Blocks.AIR.defaultBlockState(), 2);
            float needs = com.faceless.world.Ground.threshold(level, x + 4, z + 4);
            helper.assertTrue(needs <= level4 && needs < 0.5f, "a hollow fills long before level ground: " + needs + " against " + level4);

            // the ground gets wetter: nothing, then a puddle, then a pool (in the hollow, which any rain can fill)
            com.faceless.world.Puddles.setWetness(level, Math.max(0f, needs - 0.03f));
            helper.assertTrue(!com.faceless.world.Puddles.settle(level, x + 4, z + 4) && level.getBlockState(hollow).isAir(), "not wet enough yet: nothing");
            helper.assertTrue(com.faceless.world.Ground.open(level, hollow), "the hollow is open to the rain");
            {
                com.faceless.world.Puddles.setWetness(level, needs + com.faceless.world.Ground.PUDDLE + 0.02f);
                helper.assertTrue(com.faceless.world.Puddles.settle(level, x + 4, z + 4) && level.getBlockState(hollow).is(puddle), "wet enough: a puddle, in the hollow");
                helper.assertTrue(level.getBlockState(hollow).getValue(com.faceless.block.PuddleBlock.DEPTH) == 1, "only a puddle yet");
                helper.assertTrue(!com.faceless.world.Puddles.settle(level, x + 4, z + 4), "and nothing more to do there");
                com.faceless.world.Puddles.setWetness(level, needs + com.faceless.world.Ground.POOL + 0.03f);
                helper.assertTrue(com.faceless.world.Puddles.settle(level, x + 4, z + 4) && level.getBlockState(hollow).getValue(com.faceless.block.PuddleBlock.DEPTH) == 2, "wetter: a pool");
                com.faceless.world.Puddles.setWetness(level, 0f);
                helper.assertTrue(com.faceless.world.Puddles.settle(level, x + 4, z + 4) && level.getBlockState(hollow).isAir(), "dry ground: it goes");
            }
            com.faceless.world.Puddles.setWetness(level, com.faceless.world.Puddles.RAIN_MOST);
            helper.assertTrue(com.faceless.world.Puddles.gather(level, c, 1) && level.getBlockState(c).is(puddle), "a puddle, in empty air on solid ground");
            helper.assertTrue(!com.faceless.world.Puddles.gather(level, c, 1), "not on top of one that's there");
            // under a plant: the plant is left exactly as it is
            BlockPos grass = c.offset(1, 0, 0), flower = c.offset(0, 0, 2);
            level.setBlock(grass.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            level.setBlock(flower.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            level.setBlock(grass, Blocks.SHORT_GRASS.defaultBlockState(), 2);
            level.setBlock(flower, Blocks.POPPY.defaultBlockState(), 2);
            helper.assertTrue(com.faceless.world.Puddles.gather(level, grass, 1) && level.getBlockState(grass).is(Blocks.SHORT_GRASS)
                    && com.faceless.world.Puddles.wet(level, grass), "under grass, the grass left as it was");
            helper.assertTrue(com.faceless.world.Puddles.gather(level, flower, 2) && level.getBlockState(flower).is(Blocks.POPPY)
                    && com.faceless.world.Puddles.depth(level, flower) == 2, "and under a flower");
            // a pool joins up: each block knows which sides are water, under a plant or not
            helper.assertTrue((level.getBlockState(c).getValue(com.faceless.block.PuddleBlock.MASK) & 2) != 0, "the puddle knows there's water to its east, under the grass");
            // never into anything but empty air
            level.setBlock(c.offset(-2, 0, 0), Blocks.OAK_FENCE.defaultBlockState(), 2);
            helper.assertTrue(!com.faceless.world.Puddles.gather(level, c.offset(-2, 0, 0), 1) && level.getBlockState(c.offset(-2, 0, 0)).is(Blocks.OAK_FENCE),
                    "and never in place of anything else");

            // the ground dries: it all goes, and the plants are still there
            com.faceless.world.Puddles.setWetness(level, 0f);
            helper.assertTrue(com.faceless.world.Puddles.settle(level, x, z) && level.getBlockState(c).isAir(), "dry ground: the puddle goes");
            helper.assertTrue(com.faceless.world.Puddles.settle(level, grass.getX(), grass.getZ()) && !com.faceless.world.Puddles.wet(level, grass)
                    && level.getBlockState(grass).is(Blocks.SHORT_GRASS), "so does the water under the grass, and the grass is still there");
            com.faceless.world.Puddles.settle(level, flower.getX(), flower.getZ());
            helper.assertTrue(!com.faceless.world.Puddles.wet(level, flower) && level.getBlockState(flower).is(Blocks.POPPY), "and under the flower");
            // one far from anybody goes by itself, in its own time
            level.setBlock(c.offset(-4, 0, -4), puddle.defaultBlockState(), 2);
            var r = level.getRandom();
            for (int i = 0; i < 400 && level.getBlockState(c.offset(-4, 0, -4)).is(puddle); i++) level.getBlockState(c.offset(-4, 0, -4)).randomTick(level, c.offset(-4, 0, -4), r);
            helper.assertTrue(level.getBlockState(c.offset(-4, 0, -4)).isAir(), "a puddle on dry ground dries up");

            for (BlockPos q : BlockPos.betweenClosed(c.offset(-9, -3, -9), c.offset(9, 6, 9))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            helper.succeed();
        });
    }

    /** A thunderstorm's lightning is mostly somewhere else: now and then near enough to crack, mostly a long way off, never on top of you and never out of earshot. */
    @GameTest(template = "empty", batch = "puddles")
    public static void stormsStrikeFarOff(GameTestHelper helper) {
        var r = net.minecraft.util.RandomSource.create(7);
        int near = 0, far = 0, n = 4000;
        for (int i = 0; i < n; i++) {
            double d = com.faceless.world.Storms.howFar(r);
            helper.assertTrue(d >= 140 && d <= 2600 && d < com.faceless.world.Storms.REACH, "between a crack's distance and earshot: " + d);
            if (d < 320) near++;
            if (d >= 900) far++;
        }
        helper.assertTrue(near > n * 0.06 && near < n * 0.2, "now and then near: " + near);
        helper.assertTrue(far > n * 0.4, "mostly a long way off: " + far);
        helper.succeed();
    }

    /**
     * The dark romance: he fixes on the one who resists him most (never his proxy), it grows in steps, he grows jealous
     * of the people they spend time with (warned, then watched, then, once he's possessive, marked for death), his
     * gifts are marked as his, his proxies are handed the work, and enough refusals turn it into a hunt.
     */
    @GameTest(template = "empty", batch = "obsession", timeoutTicks = 200)
    public static void obsessionPicksGrowsAndBreaks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        long now = server.overworld().getGameTime();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1));
        com.faceless.haunt.Obsession.end(server);
        ServerPlayer fighter = survivalPlayer(level, "Fighter", c);
        ServerPlayer friend = survivalPlayer(level, "Friend", c.offset(2, 0, 0));
        ServerPlayer proxy = survivalPlayer(level, "Masked", c.offset(-2, 0, 0));
        try {
            com.faceless.haunt.HauntData fd = fighter.getData(com.faceless.registry.ModAttachments.HAUNT);
            fd.stageOverride = 3;
            fd.foughtHim = 4;
            fd.escapes = 2; // (resists hardest of anyone)
            friend.getData(com.faceless.registry.ModAttachments.HAUNT).stageOverride = 3;
            com.faceless.haunt.HauntData pd = proxy.getData(com.faceless.registry.ModAttachments.HAUNT);
            pd.stageOverride = 3;
            pd.foughtHim = 9;
            pd.proxy = true; // (fought harder still, but he never loves his own)
            helper.assertTrue(com.faceless.haunt.Obsession.resistance(fighter, fd) >= com.faceless.haunt.Obsession.RESISTS, "fighting him counts");
            com.faceless.haunt.Obsession.Record r = com.faceless.haunt.Obsession.get(server);
            r.nextChoice = 0;
            com.faceless.haunt.Obsession.pickNow(server);
            helper.assertTrue(fighter.getUUID().equals(r.beloved), "he fixes on the one who resists him hardest, not his proxy: " + r.name);
            helper.assertTrue(com.faceless.haunt.Obsession.isBeloved(fighter) && com.faceless.haunt.Obsession.spares(fighter), "and never harms them");
            helper.assertTrue(r.stage() == com.faceless.haunt.Obsession.NOTICED, "it starts with watching");
            // weeks of it: a step at a time
            com.faceless.haunt.Obsession.step(fighter);
            com.faceless.haunt.Obsession.step(fighter);
            helper.assertTrue(r.stage() == com.faceless.haunt.Obsession.JEALOUS, "jealous by the third step");
            // his gifts are his, and for them
            var gifts = com.faceless.haunt.Obsession.giftFor(fighter, r);
            helper.assertTrue(!gifts.isEmpty(), "a gift");
            for (var g : gifts) helper.assertTrue(fighter.getUUID().equals(com.faceless.haunt.Obsession.giftFor(g)), "marked as his, for them: " + g);
            // a friend who spends their time with them: warned, then watched; not to the death until he's possessive
            int step = com.faceless.haunt.Obsession.RIVAL_STEP;
            com.faceless.haunt.Obsession.jealous(fighter, r, friend, step, r.stage(), now);
            helper.assertTrue(r.rivals.get(friend.getUUID())[1] == 1, "first a warning");
            com.faceless.haunt.Obsession.jealous(fighter, r, friend, step * 2, r.stage(), now);
            helper.assertTrue(r.rivals.get(friend.getUUID())[1] == 2, "then they're watched, not killed (not yet)");
            helper.assertTrue(r.jobs.stream().anyMatch(j -> j.type().equals("STALK") && j.target().equals("Friend")), "a proxy is sent to watch them");
            com.faceless.haunt.Obsession.step(fighter);
            com.faceless.haunt.Obsession.jealous(fighter, r, friend, 1, r.stage(), now);
            helper.assertTrue(r.rivals.get(friend.getUUID())[1] == 3 && r.jobs.stream().anyMatch(j -> j.type().equals("KILL_PLAYER")),
                    "possessive: their death is ordered");
            // his proxy, with nothing to do, is handed his obsession's work
            pd.missionType = "";
            helper.assertTrue(com.faceless.haunt.Obsession.offerJob(proxy, pd, now), "the proxy gets one of his jobs");
            var m = com.faceless.haunt.Proxy.Mission.byName(pd.missionType);
            helper.assertTrue(m == com.faceless.haunt.Proxy.Mission.STALK || m == com.faceless.haunt.Proxy.Mission.KILL_PLAYER
                    || m == com.faceless.haunt.Proxy.Mission.DELIVER_GIFT, "one of his obsession's: " + pd.missionType);
            helper.assertTrue(com.faceless.haunt.Proxy.journalText(pd, now).contains(pd.missionTarget), "the journal says who");
            // never offered to the one it's about
            helper.assertTrue(!com.faceless.haunt.Proxy.available(true, 6).contains(com.faceless.haunt.Proxy.Mission.STALK),
                    "never handed out at random");
            // what's left at his tree tells him something
            var O = com.faceless.haunt.Obsession.class;
            helper.assertTrue(com.faceless.haunt.Obsession.feeling(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND)).name().equals("PLEASED"), "diamonds please him");
            helper.assertTrue(com.faceless.haunt.Obsession.feeling(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.POPPY)).name().equals("SOOTHED"), "flowers soothe him");
            helper.assertTrue(com.faceless.haunt.Obsession.feeling(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH)).name().equals("INSULTED"), "light insults him");
            helper.assertTrue(com.faceless.haunt.Obsession.feeling(new net.minecraft.world.item.ItemStack(com.faceless.registry.ModBlocks.SALT.get())).name().equals("INSULTED"), "so does salt");
            // enough refusals: it breaks, and he hunts them
            com.faceless.haunt.Obsession.refuse(fighter, com.faceless.haunt.Obsession.BREAKS);
            helper.assertTrue(r.beloved == null && !com.faceless.haunt.Obsession.isBeloved(fighter), "it breaks");
            helper.assertTrue(fd.affection == -100, "and his love is hate now: " + fd.affection);
        } finally {
            com.faceless.haunt.Obsession.end(server);
            for (ServerPlayer p : new ServerPlayer[] {fighter, friend, proxy}) server.getPlayerList().remove(p);
        }
        helper.succeed();
    }

    /**
     * A backstab from the hand on their shoulder to the body at his feet: the stabs before the end only draw blood,
     * so they're alive right up to the tick before the last one's twisted; that kills them; and when it's all over
     * (he's stood over them a while) neither of them is held in it any more.
     */
    @GameTest(template = "empty", batch = "backstabscene", timeoutTicks = 160)
    public static void backstabKillsOnTheLastTwist(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2));
        int kill = com.faceless.haunt.Backstab.KILL, length = com.faceless.haunt.Backstab.LENGTH;
        // (a pig, not a second player: someone who's only just arrived can't be hurt for a few seconds)
        var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
        helper.assertTrue(pig != null, "a pig");
        pig.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 0f, 0f);
        level.addFreshEntity(pig);
        ServerPlayer attacker = survivalPlayer(level, "Knifer", c.offset(0, 0, -1)); // right behind it
        attacker.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(com.faceless.registry.ModItems.KNIFE.get()));
        Runnable leave = () -> {
            level.getServer().getPlayerList().remove(attacker);
            if (!pig.isRemoved()) pig.discard();
        };
        String no = com.faceless.haunt.Backstab.start(attacker, pig, false);
        if (no != null || !com.faceless.haunt.Backstab.inScene(attacker) || !com.faceless.haunt.Backstab.inScene(pig)) {
            leave.run();
            helper.fail("it didn't start: " + no);
            return;
        }
        final int[] ticks = {0}, last = {-1};
        final boolean[] before = {false}, after = {false};
        helper.onEachTick(() -> {
            ticks[0]++;
            int t = com.faceless.haunt.Backstab.sceneTick(attacker); // (the scene's own clock, whenever in the tick we're asked)
            String wrong = null;
            if (t >= 0 && t < kill) {
                if (!pig.isAlive()) wrong = "dead at tick " + t + ": nothing kills before the twist at " + kill;
                if (t == kill - 1) before[0] = true;
            } else if (t >= kill) {
                if (!before[0]) wrong = "the tick before the kill went by unseen";
                else if (!pig.isDeadOrDying()) wrong = "still alive at tick " + t + ": the twist at " + kill + " kills";
                after[0] = true;
            } else if (!after[0]) {
                wrong = "it stopped at tick " + last[0] + ", before the kill at " + kill;
            } else if (last[0] != length - 1) {
                wrong = "it stopped at tick " + last[0] + ", not when it's over at " + length;
            } else if (com.faceless.haunt.Backstab.inScene(pig) || com.faceless.haunt.Backstab.inScene(attacker)) {
                wrong = "over, and one of them is still held in it";
            } else {
                leave.run();
                helper.succeed();
                return;
            }
            if (t >= 0) last[0] = t;
            if (wrong == null && ticks[0] > length + 10) wrong = "still going after " + ticks[0] + " ticks (it's " + length + " long)";
            if (wrong != null) {
                leave.run();
                helper.fail(wrong);
            }
        });
    }

    /**
     * Every body comes to rest (none creeps round on the spot for ever, hanging or lying), lies still from then on, and
     * still falls if what it's lying on goes.
     */
    @GameTest(template = "empty")
    public static void bodiesComeToRest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(0, 0, 0)).above(60);
        room(level, c, 8);
        var person = com.faceless.death.Ragdoll.Shape.PERSON;
        var r = net.minecraft.util.RandomSource.create(7);
        com.faceless.death.Ragdoll last = null;
        for (int i = 0; i < 80; i++) {
            boolean hang = i % 4 == 0;
            var rd = com.faceless.death.Ragdoll.standing(person, 0.6, 1.8, i * 37, c.getX() + 0.5, c.getY() + (hang ? 1 : 0), c.getZ() + 0.5, false);
            if (hang) {
                rd.rope(com.faceless.death.Ragdoll.HEAD, c.getX() + 0.5, c.getY() + 4, c.getZ() + 0.5);
                rd.push(0, 0.05, 0, 0.03);
            } else {
                rd.collapse(Math.cos(i * 1.3), Math.sin(i * 1.3), r);
                last = rd;
            }
            int t = 0;
            while (!rd.asleep() && t < 400) {
                rd.tick(level);
                t++;
            }
            helper.assertTrue(rd.asleep(), "body " + i + (hang ? " (hanging)" : "") + " comes to rest");
            for (int k = 0; k < 400; k++) helper.assertTrue(!rd.tick(level), "body " + i + " stays at rest");
        }
        double was = last.footprint()[1];
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-4, -1, -4), c.offset(4, -1, 4))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        for (int k = 0; k < 40; k++) last.tick(level);
        helper.assertTrue(!last.asleep() && last.footprint()[1] < was - 1, "the ground gone, it falls: " + (last.footprint()[1] - was));
        helper.succeed();
    }

    /**
     * Anyone can catch his sickness, slowly: near him, looking at him, with his pages on them. It brings a fever that water
     * cools and fire feeds. A tonic brewed from plants holds it back without curing it. Whoever he won't harm only ever
     * gets the first stage of it (his favorite here).
     */
    @GameTest(template = "empty", batch = "sickness", timeoutTicks = 500)
    public static void sicknessIsCaughtAndHeldBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(-1500, 0, 900);
        whenReady(helper, c, 10, 400, () -> {
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, -1, -10), c.offset(10, 5, 10))) {
                level.setBlock(q, q.getY() == c.getY() - 1 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
            ServerPlayer player = survivalPlayer(level, "Feverish", c);
            var data = player.getData(com.faceless.registry.ModAttachments.HAUNT);
            long now = level.getServer().overworld().getGameTime();
            // ---- catching it
            data.pagesCollected = 0;
            float away = com.faceless.haunt.Sickness.intake(player, data, 2);
            data.pagesCollected = 8;
            float pages = com.faceless.haunt.Sickness.intake(player, data, 2);
            helper.assertTrue(pages > away && com.faceless.haunt.Sickness.intake(player, data, 0) == 0f, "his pages carry it, and nobody catches it before he's noticed them");
            data.pagesCollected = 0;
            var him = com.faceless.registry.ModEntities.FACELESS.get().create(level);
            him.moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 8.5, 180f, 0f);
            him.init(player, 2);
            level.addFreshEntity(him);
            float near = com.faceless.haunt.Sickness.intake(player, data, 2);
            him.discard();
            helper.assertTrue(near >= away + 0.29f, "being near him's worse: " + near);
            data.exposure = 10f;
            com.faceless.haunt.Sickness.exposed(player, data, now, 2);
            helper.assertTrue(data.exposure < 10f && data.sickStage == 0, "away from him it wears off");
            data.exposure = 99.99f;
            data.pagesCollected = 8;
            com.faceless.haunt.Sickness.exposed(player, data, now, 2);
            helper.assertTrue(data.sickStage == 1 && !data.proxy && data.exposure == 40f && player.hasEffect(com.faceless.registry.ModEffects.SICKNESS), "enough of it, and they're sick: " + data.sickStage);
            var loaded = new com.faceless.haunt.HauntData();
            loaded.deserializeNBT(level.registryAccess(), data.serializeNBT(level.registryAccess()));
            helper.assertTrue(loaded.exposure == 40f && loaded.sickStage == 1, "and it's saved");
            // ---- the fever
            float one = com.faceless.haunt.Symptoms.heat(player, 1, false), three = com.faceless.haunt.Symptoms.heat(player, 3, false);
            helper.assertTrue(one > 0 && three > one && com.faceless.haunt.Symptoms.heat(player, 0, false) == 0f && com.faceless.haunt.Symptoms.heat(player, 3, true) < one,
                    "hotter the worse it is, and a tonic brings it down: " + one + ", " + three);
            level.setBlock(c.offset(2, 0, 0), Blocks.CAMPFIRE.defaultBlockState(), 2);
            helper.assertTrue(com.faceless.haunt.Symptoms.heat(player, 1, false) > one, "a fire makes it worse");
            level.setBlock(c.offset(2, 0, 0), Blocks.CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false), 2);
            helper.assertTrue(com.faceless.haunt.Symptoms.heat(player, 1, false) == one, "but not one that's out");
            float hunger = player.getFoodData().getExhaustionLevel();
            data.sickStage = 3;
            data.sickUntil = now + 10000;
            for (int i = 0; i < 30; i++) com.faceless.haunt.Sickness.tick(player, data, now);
            helper.assertTrue(data.fever > 55f && player.getFoodData().getExhaustionLevel() > hunger, "it climbs, and it makes them hungry: " + data.fever);
            com.faceless.haunt.Symptoms.badNight(player, data, now);
            helper.assertTrue(player.hasEffect(net.minecraft.world.effect.MobEffects.DIG_SLOWDOWN), "a night's sleep leaves them tired");
            // ---- the tonic
            helper.assertTrue(com.faceless.haunt.Symptoms.sleepsBadly(player, data, now), "that sick, sleep does no good");
            ItemStack left = new ItemStack(com.faceless.registry.ModItems.BITTER_TONIC.get()).finishUsingItem(level, player);
            helper.assertTrue(data.sickStage == 3 && data.sickCalmUntil == now + com.faceless.haunt.Sickness.TONIC && left.is(Items.GLASS_BOTTLE), "held back, not cured, and the bottle's left");
            helper.assertTrue(!com.faceless.haunt.Symptoms.sleepsBadly(player, data, now), "with a tonic in them they sleep through");
            player.removeEffect(net.minecraft.world.effect.MobEffects.DIG_SLOWDOWN);
            helper.assertTrue(!com.faceless.haunt.Symptoms.badNight(player, data, now) && !player.hasEffect(net.minecraft.world.effect.MobEffects.DIG_SLOWDOWN), "and wake up rested");
            for (int i = 0; i < 30; i++) com.faceless.haunt.Sickness.tick(player, data, now);
            helper.assertTrue(data.fever < 30f, "and the fever's down: " + data.fever);
            com.faceless.haunt.Sickness.cure(player, data);
            helper.assertTrue(data.fever == 0f && data.exposure == 0f && !player.hasEffect(com.faceless.registry.ModEffects.SICKNESS), "cured is cured");
            var ringing = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.get(com.faceless.Faceless.id("ear_ringing"));
            helper.assertTrue(ringing != null && FacelessGameTests.class.getResource("/assets/faceless/sounds/ear_ringing.ogg") != null, "their ears can ring");
            com.faceless.haunt.Symptoms.ring(player);
            // ---- how it's made
            ItemStack water = net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.WATER);
            ItemStack other = net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.HEALING);
            for (ItemStack bottle : List.of(water, other)) {
                var grid = net.minecraft.world.item.crafting.CraftingInput.of(2, 2, List.of(new ItemStack(Items.BROWN_MUSHROOM), bottle, new ItemStack(Items.POPPY), new ItemStack(Items.DANDELION)));
                var made = level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, level);
                helper.assertTrue(made.isPresent() == (bottle == water) && (made.isEmpty() || made.get().value().assemble(grid, level.registryAccess()).is(com.faceless.registry.ModItems.HERB_BOTTLE.get())),
                        "dandelion, a flower and a mushroom in water (and only water)");
            }
            var herbs = new net.minecraft.world.item.crafting.SingleRecipeInput(new ItemStack(com.faceless.registry.ModItems.HERB_BOTTLE.get()));
            for (var type : List.of(net.minecraft.world.item.crafting.RecipeType.CAMPFIRE_COOKING, net.minecraft.world.item.crafting.RecipeType.SMELTING, net.minecraft.world.item.crafting.RecipeType.SMOKING)) {
                var boiled = level.getRecipeManager().getRecipeFor(type, herbs, level);
                helper.assertTrue(boiled.isPresent() && boiled.get().value().getResultItem(level.registryAccess()).is(com.faceless.registry.ModItems.BITTER_TONIC.get()), "boiled, it's a tonic: " + type);
            }
            level.getServer().getPlayerList().remove(player);
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-10, -1, -10), c.offset(10, 5, 10))) level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            helper.succeed();
        });
    }

    /** Sick enough, they wake up standing outside, on safe ground, facing a tree; and never where there's no tree to face. Nothing in the world is changed. */
    @GameTest(template = "empty", batch = "sleepwalk", timeoutTicks = 500)
    public static void theyWakeUpFacingTheTrees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(1, 1, 1)).offset(1500, 0, 900);
        whenReady(helper, c, 40, 400, () -> {
            var ground = BlockPos.betweenClosed(c.offset(-26, -1, -26), c.offset(26, -1, 26));
            for (BlockPos q : ground) level.setBlock(q, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            ServerPlayer player = survivalPlayer(level, "Walker", c);
            helper.assertTrue(!com.faceless.haunt.Symptoms.sleepwalk(player) && player.blockPosition().equals(c), "no trees: they stay in bed");
            List<BlockPos> trees = List.of(c.offset(17, 0, 0), c.offset(-17, 0, 0), c.offset(0, 0, 17), c.offset(0, 0, -17));
            for (BlockPos t : trees) {
                for (int y = 0; y < 5; y++) level.setBlock(t.above(y), Blocks.OAK_LOG.defaultBlockState(), 2);
                level.setBlock(t.above(5), Blocks.OAK_LEAVES.defaultBlockState(), 2);
            }
            helper.assertTrue(com.faceless.haunt.Symptoms.sleepwalk(player), "with trees, they get up");
            double far = Math.sqrt(player.blockPosition().distSqr(c));
            BlockPos nearest = trees.stream().min(java.util.Comparator.comparingDouble(t -> t.distSqr(player.blockPosition()))).get();
            var to = net.minecraft.world.phys.Vec3.atBottomCenterOf(nearest).subtract(player.position()).multiply(1, 0, 1).normalize();
            helper.assertTrue(far >= 9 && player.getY() == c.getY() && level.getBlockState(player.blockPosition().below()).is(Blocks.GRASS_BLOCK), "standing outside: " + far);
            helper.assertTrue(player.getViewVector(1f).dot(to) > 0.98, "facing the tree");
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-26, -1, -26), c.offset(26, 6, 26))) {
                if (q.getY() == c.getY() - 1) helper.assertTrue(level.getBlockState(q).is(Blocks.GRASS_BLOCK), "the ground's as it was");
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            }
            level.getServer().getPlayerList().remove(player);
            helper.succeed();
        });
    }
}
