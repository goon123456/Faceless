package com.faceless;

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
