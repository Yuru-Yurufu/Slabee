package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;
import net.minecraft.world.event.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.function.UnaryOperator;

public final class FarmlandComponents {
    private FarmlandComponents() {}

    public static boolean farmland(BlockState state) {
        return state.isOf(ModBlocks.FARMLAND_SLAB) || state.isOf(ModBlocks.FARMLAND_VERTICAL_SLAB);
    }

    private enum Water { WET, DRY, UNKNOWN }

    private static Water water(ServerWorld world, BlockPos pos) {
        if (world.hasRain(pos.up())) return Water.WET;
        int x = pos.getX(), z = pos.getZ(), y = pos.getY();
        boolean complete = true;
        for (int cx = (x - 4) >> 4; cx <= (x + 4) >> 4; cx++) {
            for (int cz = (z - 4) >> 4; cz <= (z + 4) >> 4; cz++) {
                // getWorldChunk on the manager only returns an already-loaded FULL chunk.
                var chunk = world.getChunkManager().getWorldChunk(cx, cz);
                if (chunk == null) {
                    complete = false;
                    continue;
                }
                int left = cx << 4, north = cz << 4;
                for (var sample : BlockPos.iterate(Math.max(x - 4, left), y, Math.max(z - 4, north),
                        Math.min(x + 4, left + 15), y + 1, Math.min(z + 4, north + 15))) {
                    if (chunk.getFluidState(sample).isIn(FluidTags.WATER)) return Water.WET;
                }
            }
        }
        return complete ? Water.DRY : Water.UNKNOWN;
    }

    public static void randomTick(ServerWorld world, BlockPos pos, BlockState state) {
        // Also catch covered beds from worlds saved before farmland had scheduled updates.
        scheduleCoverCheck(world, pos, state);
        Water water = water(world, pos);
        if (water == Water.UNKNOWN) return;
        boolean crop = world.getBlockState(pos.up()).isIn(BlockTags.MAINTAINS_FARMLAND)
                && supportsCrop(world, pos, state);
        update(world, pos, state, half -> {
            int moisture = half.get(FarmlandBlock.MOISTURE);
            if (water == Water.WET) return half.with(FarmlandBlock.MOISTURE, FarmlandBlock.MAX_MOISTURE);
            if (moisture > 0) return half.with(FarmlandBlock.MOISTURE, moisture - 1);
            return crop ? half : dirt(half);
        }, null);
    }

    private static boolean supportsCrop(ServerWorld world, BlockPos pos, BlockState state) {
        if (state.isOf(ModBlocks.FARMLAND_VERTICAL_SLAB)) return state.get(VerticalSlabBlock.IS_DOUBLE);
        if (state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK)) {
            return ComponentLookup.resolve(world, pos, state)
                    .map(cell -> cell.components().stream().allMatch(ref -> farmland(ref.state()))).orElse(false);
        }
        return true;
    }

    public static void scheduleCoverCheck(ServerWorld world, BlockPos pos, BlockState state) {
        if (world.getBlockState(pos.up()).isAir()) return;
        if (farmland(state)) {
            if (SoilSurface.farmlandCovered(world, pos, state)) world.scheduleBlockTick(pos, state.getBlock(), 1);
        } else if (ComponentLookup.resolve(world, pos, state).stream().flatMap(cell -> cell.components().stream())
                .anyMatch(ref -> farmland(ref.state()) && SoilSurface.farmlandCovered(world, pos, ref.state()))) {
            // Independent of bubble, coral, path and falling-block deadlines in this Double.
            world.scheduleBlockTick(pos, ModBlocks.FARMLAND_SLAB, 1);
        }
    }

    public static void checkCover(ServerWorld world, BlockPos pos, BlockState state) {
        update(world, pos, state, half -> SoilSurface.farmlandCovered(world, pos, half) ? dirt(half) : half, null);
    }

    public static void land(ServerWorld world, BlockPos pos, BlockState state, Entity entity, float distance) {
        if (!(entity instanceof LivingEntity) || (!(entity instanceof PlayerEntity) && !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))
                || entity.getWidth() * entity.getWidth() * entity.getHeight() <= .512F
                || world.random.nextFloat() >= distance - .5F) return;
        if (nativeDouble(state)) {
            update(world, pos, state, FarmlandComponents::dirt, entity);
            return;
        }
        var contact = SupportContact.supportingHalf(entity, pos, state);
        if (contact != null && farmland(contact.state())) {
            update(world, pos, state, half -> half == contact.state() ? dirt(half) : half, entity);
        }
    }

    private static boolean nativeDouble(BlockState state) {
        return (state.isOf(ModBlocks.FARMLAND_SLAB) && state.get(SlabBlock.TYPE) == SlabType.DOUBLE)
                || (state.isOf(ModBlocks.FARMLAND_VERTICAL_SLAB) && state.get(VerticalSlabBlock.IS_DOUBLE));
    }

    private static BlockState dirt(BlockState half) {
        Block block = half.isOf(ModBlocks.FARMLAND_SLAB) ? ModBlocks.DIRT_SLAB : ModBlocks.DIRT_VERTICAL_SLAB;
        return block.getStateWithProperties(half);
    }

    private static void update(ServerWorld world, BlockPos pos, BlockState state, UnaryOperator<BlockState> transition,
                               @Nullable Entity entity) {
        // Command-created native doubles have no component container and hold one moisture value.
        if (nativeDouble(state)) {
            var next = transition.apply(state);
            if (next == state) return;
            boolean reverted = next.getBlock() != state.getBlock();
            if (world.setBlockState(pos, next, reverted ? Block.NOTIFY_ALL : Block.FORCE_STATE | Block.NOTIFY_LISTENERS) && reverted) {
                Block.pushEntitiesUpBeforeBlockChange(state, next, world, pos);
                world.emitGameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Emitter.of(entity, next));
            }
            return;
        }
        var cell = ComponentLookup.resolve(world, pos, state);
        if (cell.isEmpty()) return;
        var changes = new ArrayList<ComponentReplacement>(2);
        for (var ref : cell.get().components()) {
            if (!farmland(ref.state())) continue;
            BlockState next = transition.apply(ref.state());
            if (next != ref.state()) changes.add(new ComponentReplacement(ref, next));
        }
        if (changes.isEmpty()) return;
        var cause = new MutationCause(MutationCause.Kind.NATURAL, entity, ItemStack.EMPTY);
        var result = ComponentMutations.replaceComponents(world, pos, changes, cause);
        for (var ref : result.replaced()) {
            if (!farmland(ref.state())) {
                var previous = cell.get().get(ref.location()).orElseThrow();
                Block.pushEntitiesUpBeforeBlockChange(previous.state(), ref.state(), world, pos);
            }
        }
    }
}
