package com.faceless;

import com.faceless.ai.FallbackReplies;
import com.faceless.haunt.Correspondence;
import com.faceless.haunt.Romance;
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
