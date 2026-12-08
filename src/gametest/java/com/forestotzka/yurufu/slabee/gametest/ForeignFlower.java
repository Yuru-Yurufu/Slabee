package com.forestotzka.yurufu.slabee.gametest;

import net.fabricmc.api.ModInitializer;
import net.minecraft.block.*;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;

/** 花タグだけで登録し、状態によって衝突が変わる他 MOD の花。 */
public class ForeignFlower implements ModInitializer {
    static final Block FLOWER = new FlowerBlock(StatusEffects.SATURATION, 1, AbstractBlock.Settings.create().dynamicBounds()) {
        @Override
        protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
            builder.add(Properties.LIT);
        }

        @Override
        protected VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
            return state.get(Properties.LIT) ? VoxelShapes.fullCube() : VoxelShapes.empty();
        }
    };

    @Override
    public void onInitialize() {
        Registry.register(Registries.BLOCK, Identifier.of("slabee-gametest", "foreign_flower"), FLOWER);
    }
}
