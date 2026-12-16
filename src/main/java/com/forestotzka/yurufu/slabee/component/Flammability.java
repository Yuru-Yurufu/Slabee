package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.Slabee;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FireBlock;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

public final class Flammability {
    private static final Map<Block, Block> SINGLE_SOURCES = new IdentityHashMap<>();

    private Flammability() {}

    public static void register() {
        var fire = (FireBlock) Blocks.FIRE;
        var registry = FlammableBlockRegistry.getDefaultInstance();
        for (Block slab : Registries.BLOCK) {
            if (!Registries.BLOCK.getId(slab).getNamespace().equals(Slabee.MOD_ID)) continue;
            Block source = ModBlockMap.toOriginal(slab);
            if (source == null || source == slab) continue;
            var rates = registry.get(source);
            fire.registerFlammableBlock(slab, rates.getBurnChance(), rates.getSpreadChance());
            SINGLE_SOURCES.put(slab, source);
        }
    }

    /** 元の表が登録後に変わっても単体とダブルで同じ値を使う。 */
    public static Block singleSource(Block block) {
        return SINGLE_SOURCES.get(block);
    }

    /** face は対象セルから火へ向かう外面。単体はバニラと同じくどの方向でも届く。 */
    public static List<ComponentRef> contacted(BlockView world, BlockPos pos, BlockState state, Direction face) {
        var cell = ComponentLookup.resolveHalves(world, pos, state).orElse(null);
        if (cell == null) return List.of();
        if (!cell.isDouble() || cell.axis() != face.getAxis()) return cell.components();
        var positive = cell.components().getFirst();
        return List.of(positive.reachesCellFace(face) ? positive : cell.components().getLast());
    }

    private static Block material(ComponentRef half) {
        Block source = half.sourceBlock();
        return source == null ? half.block() : source;
    }

    /** 素材自体の値。単体の水没判定はバニラの FireBlock が行う。 */
    public static FlammableBlockRegistry.Entry rates(ComponentRef half) {
        return FlammableBlockRegistry.getDefaultInstance().get(material(half));
    }

    /** 空きセルへの延焼にはバニラと同じく接触先の最大値を使う。 */
    public static int burnChance(BlockView world, BlockPos pos, BlockState state, Direction face) {
        if (VanillaDoubleSlabs.contains(state)) {
            return FlammableBlockRegistry.getDefaultInstance().get(ModBlockMap.toOriginal(state.getBlock())).getBurnChance();
        }
        int chance = 0;
        for (var half : contacted(world, pos, state, face)) {
            chance = Math.max(chance, rates(half).getBurnChance());
        }
        return chance;
    }

    public static boolean lavaCanIgnite(BlockView world, BlockPos pos, BlockState state, Direction face) {
        if (VanillaDoubleSlabs.contains(state)) return ModBlockMap.toOriginal(state.getBlock()).getDefaultState().isBurnable();
        for (var half : contacted(world, pos, state, face)) {
            if (material(half).getDefaultState().isBurnable()) return true;
        }
        return false;
    }
}
