package com.forestotzka.yurufu.slabee.gametest.falling;

import com.forestotzka.yurufu.slabee.falling.FallingTransfer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Removing this test-only support supplies the one neighbor event under study. */
public class FallingSupportFixture implements ModInitializer {
    public static final Block SUPPORT = new Block(Block.Settings.create()) {
        @Override
        protected void onStateReplaced(BlockState old, World world, BlockPos pos, BlockState next, boolean moved) {
            super.onStateReplaced(old, world, pos, next, moved);
            if (world instanceof ServerWorld server && !next.isOf(this)) FallingTransfer.supportChanged(server, pos.up());
        }
    };

    @Override
    public void onInitialize() {
        Registry.register(Registries.BLOCK, Identifier.of("slabee-gametest", "falling_support"), SUPPORT);
    }
}
