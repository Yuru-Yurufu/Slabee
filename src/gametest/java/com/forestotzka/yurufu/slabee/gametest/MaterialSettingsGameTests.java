package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.Set;

public class MaterialSettingsGameTests implements FabricGameTest {
    // バニラ自身が元素材と異なる硬さを持たせている横ハーフ。
    private static final Set<Block> VANILLA_STRENGTH = Set.of(Blocks.STONE_SLAB, Blocks.SANDSTONE_SLAB,
            Blocks.CUT_SANDSTONE_SLAB, Blocks.STONE_BRICK_SLAB, Blocks.QUARTZ_SLAB, Blocks.RED_SANDSTONE_SLAB,
            Blocks.CUT_RED_SANDSTONE_SLAB, Blocks.PURPUR_SLAB, Blocks.BLACKSTONE_SLAB, Blocks.POLISHED_BLACKSTONE_BRICK_SLAB);

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void mappedSettings(TestContext ctx) {
        int sources = 0;
        var pos = ctx.getAbsolutePos(BlockPos.ORIGIN);
        var world = ctx.getWorld();
        var fire = FlammableBlockRegistry.getDefaultInstance();
        for (Block source : Registries.BLOCK) {
            if (ModBlockMap.originalToSlab(source) == null) continue;
            sources++;
            var a = source.getDefaultState();
            for (Block half : List.of(ModBlockMap.originalToSlab(source), ModBlockMap.originalToVerticalSlab(source))) {
                var b = half.getDefaultState();
                var id = Registries.BLOCK.getId(half);
                ctx.assertTrue(a.getLuminance() == b.getLuminance(), "光量 " + id);
                ctx.assertTrue(source.getSlipperiness() == half.getSlipperiness(), "滑り " + id);
                if (!VANILLA_STRENGTH.contains(half)) {
                    ctx.assertTrue(a.getHardness(world, pos) == b.getHardness(world, pos), "硬さ " + id);
                    ctx.assertTrue(source.getBlastResistance() == half.getBlastResistance(), "爆破耐性 " + id);
                }
                ctx.assertTrue(a.getSoundGroup() == b.getSoundGroup(), "音 " + id);
                ctx.assertTrue(b.isToolRequired() == (a.isToolRequired() || source == Blocks.REINFORCED_DEEPSLATE), "適正道具 " + id);
                ctx.assertTrue(a.isBurnable() == b.isBurnable(), "溶岩着火 " + id);
                ctx.assertTrue(fire.get(source).getSpreadChance() == fire.get(half).getSpreadChance()
                        && fire.get(source).getBurnChance() == fire.get(half).getBurnChance(), "燃えやすさ " + id);
                ctx.assertTrue(b.isOpaque() == (a.isOpaque() && source != Blocks.DIRT_PATH && source != Blocks.FARMLAND), "遮蔽 " + id);
                for (var tag : List.of(BlockTags.PICKAXE_MINEABLE, BlockTags.HOE_MINEABLE, BlockTags.SHOVEL_MINEABLE,
                        BlockTags.AXE_MINEABLE, BlockTags.NEEDS_STONE_TOOL, BlockTags.NEEDS_IRON_TOOL, BlockTags.NEEDS_DIAMOND_TOOL,
                        BlockTags.INCORRECT_FOR_WOODEN_TOOL, BlockTags.INCORRECT_FOR_GOLD_TOOL, BlockTags.INCORRECT_FOR_STONE_TOOL,
                        BlockTags.INCORRECT_FOR_IRON_TOOL, BlockTags.INCORRECT_FOR_DIAMOND_TOOL, BlockTags.INCORRECT_FOR_NETHERITE_TOOL,
                        BlockTags.WOOL, BlockTags.SOUL_SPEED_BLOCKS, BlockTags.GUARDED_BY_PIGLINS)) {
                    ctx.assertTrue(a.isIn(tag) == b.isIn(tag), tag.id() + " " + id);
                }
            }
        }
        ctx.assertTrue(sources == 266, "素材数 " + sources);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void tintedAndClearGlassKeepDistinctSkylightRules(TestContext ctx) {
        var pos = ctx.getAbsolutePos(BlockPos.ORIGIN);
        for (Block source : List.of(Blocks.GLASS, Blocks.TINTED_GLASS)) {
            boolean clear = source == Blocks.GLASS;
            for (var half : List.of(ModBlockMap.originalToSlab(source), ModBlockMap.originalToVerticalSlab(source))) {
                var state = half.getDefaultState();
                ctx.assertTrue(state.isTransparent(ctx.getWorld(), pos) == clear, "天光 " + half);
                ctx.assertTrue(state.getOpacity(ctx.getWorld(), pos) == (clear ? 0 : 1), "半マスの遮光 " + half);
            }
        }
        ctx.complete();
    }
}
