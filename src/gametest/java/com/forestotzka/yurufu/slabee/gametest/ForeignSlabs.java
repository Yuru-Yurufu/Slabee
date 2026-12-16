package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.fabricmc.api.ModInitializer;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;

/** 対応表に登録しない他 MOD のハーフ。横は固有状態と周囲から決まる状態の両方を持つ。 */
public final class ForeignSlabs implements ModInitializer {
    static final Block HORIZONTAL = new SlabBlock(AbstractBlock.Settings.create()) {
        @Override
        protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
            super.appendProperties(builder);
            builder.add(Properties.PERSISTENT, Properties.DISTANCE_1_7);
        }
    };
    static final Block REACTIVE = new SlabBlock(AbstractBlock.Settings.create()) {
        @Override
        public boolean shouldDropItemsOnExplosion(Explosion explosion) {
            return false;
        }

        @Override
        public void onDestroyedByExplosion(World world, BlockPos pos, Explosion explosion) {
            Blocks.TNT.onDestroyedByExplosion(world, pos, explosion);
        }
    };
    /** {@code minecraft:slabs} タグに入れないハーフ */
    static final Block UNTAGGED = new SlabBlock(AbstractBlock.Settings.create());
    static final Block DRY = new SlabBlock(AbstractBlock.Settings.create()) {
        @Override
        public boolean canFillWithFluid(net.minecraft.entity.player.PlayerEntity player, net.minecraft.world.BlockView world,
                                        net.minecraft.util.math.BlockPos pos, BlockState state, net.minecraft.fluid.Fluid fluid) {
            return false;
        }
    };
    // ソウルサンドと同じ高さで、減速率の違う縦ハーフ。
    static final Block SLOW_VERTICAL = new com.forestotzka.yurufu.slabee.block.SoulSandVerticalSlabBlock(
            AbstractBlock.Settings.create().velocityMultiplier(.8F));
    static final Block VERTICAL = new VerticalSlabBlock(AbstractBlock.Settings.create());

    @Override
    public void onInitialize() {
        register("foreign_slab", HORIZONTAL);
        register("reactive_slab", REACTIVE);
        register("untagged_slab", UNTAGGED);
        register("dry_slab", DRY);
        register("slow_vertical_slab", SLOW_VERTICAL);
        register("foreign_vertical_slab", VERTICAL);
    }

    private static void register(String path, Block block) {
        Identifier id = Identifier.of("slabee-gametest", path);
        Registry.register(Registries.BLOCK, id, block);
        Registry.register(Registries.ITEM, id, new BlockItem(block, new Item.Settings()));
    }
}
