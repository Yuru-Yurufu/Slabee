package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

import java.util.function.BiConsumer;

public final class ComponentParticles {
    private ComponentParticles() {}

    private static boolean emits(Block source) {
        return source == Blocks.CRYING_OBSIDIAN || source == Blocks.WET_SPONGE || source == Blocks.MYCELIUM
                || source instanceof LeavesBlock || source instanceof FallingBlock;
    }

    public static void display(BlockState state, World world, BlockPos pos, Random random) {
        var block = state.getBlock();
        if (block instanceof AbstractDoubleSlabBlock) {
            // 表示対象を含まないセルではスロットの参照を組み立てない。
            if (!(world.getBlockEntity(pos) instanceof AbstractDoubleSlabBlockEntity pair)
                    || !emits(ModBlockMap.toOriginal(pair.getPositiveSlabState().getBlock()))
                    && !emits(ModBlockMap.toOriginal(pair.getNegativeSlabState().getBlock()))) return;
        } else {
            if (!(block instanceof SlabBlock || block instanceof VerticalSlabBlock)) return;
            var source = ModBlockMap.toOriginal(block);
            if (!emits(source)) return;
            if (state.getOrEmpty(SlabBlock.TYPE).orElse(null) == SlabType.DOUBLE
                    || state.getOrEmpty(VerticalSlabBlock.IS_DOUBLE).orElse(false)) {
                source.randomDisplayTick(source.getStateWithProperties(state), world, pos, random);
                return;
            }
        }
        var cell = ComponentLookup.resolve(world, pos, state).orElse(null);
        if (cell == null) return;
        for (var half : cell.components()) {
            sample(half, world, random, (effect, point) -> world.addParticle(effect, point.x, point.y, point.z, 0, 0, 0));
        }
    }

    /** バニラの表示 tick 1回分。面積に合わせて候補点を切り取り、覆われた点は引き直さない。 */
    static void sample(ComponentRef half, World world, Random random, BiConsumer<ParticleEffect, Vec3d> sink) {
        Block source = half.sourceBlock();
        if (source == Blocks.WET_SPONGE || source == Blocks.CRYING_OBSIDIAN) {
            boolean wet = source == Blocks.WET_SPONGE;
            if (!wet && random.nextInt(5) != 0) return;
            var face = Direction.random(random);
            if (face != Direction.UP) {
                emitFromFace(half, world, face, random, wet ? ParticleTypes.DRIPPING_WATER : ParticleTypes.DRIPPING_OBSIDIAN_TEAR,
                        wet ? 0.05 : 0.1, wet ? 0.8 : 1, sink);
            }
        } else if (source == Blocks.MYCELIUM && random.nextInt(10) == 0) {
            emitFromFace(half, world, Direction.UP, random, ParticleTypes.MYCELIUM, 0.1, 1, sink);
        } else if (source instanceof LeavesBlock) {
            if (world.hasRain(half.pos().up()) && rainReachesLeaf(half, world) && random.nextInt(15) == 1) {
                emitFromFace(half, world, Direction.DOWN, random, ParticleTypes.DRIPPING_WATER, 0.05, 1, sink);
            }
            if (source == Blocks.CHERRY_LEAVES && random.nextInt(10) == 0) {
                emitFromFace(half, world, Direction.DOWN, random, ParticleTypes.CHERRY_LEAVES, 0.05, 1, sink);
            }
        } else if (source instanceof FallingBlock && random.nextInt(16) == 0
                && (!half.reachesCellFace(Direction.DOWN) || FallingBlock.canFallThrough(world.getBlockState(half.pos().down())))) {
            emitFromFace(half, world, Direction.DOWN, random, new BlockStateParticleEffect(ParticleTypes.FALLING_DUST,
                    source.getDefaultState()), 0.05, 1, sink);
        }
    }

    private static boolean rainReachesLeaf(ComponentRef half, World world) {
        if (half.isSingle() || half.side() != Direction.DOWN) return true;
        if (!(world.getBlockEntity(half.pos()) instanceof AbstractDoubleSlabBlockEntity pair)) return false;
        // 葉どうしは葉1ブロックと同じ。上の石などで覆われた葉には雨が届かない。
        var top = pair.getPositiveSlabState();
        return ModBlockMap.toOriginal(top.getBlock()) instanceof LeavesBlock || !top.blocksMovement();
    }

    private static void emitFromFace(ComponentRef half, World world, Direction face, Random random, ParticleEffect effect,
                             double offset, double sideHeight, BiConsumer<ParticleEffect, Vec3d> sink) {
        var box = half.localBox();
        var axis = face.getAxis();
        double plane = face.getDirection() == Direction.AxisDirection.POSITIVE ? box.getMax(axis) : box.getMin(axis);
        double u = random.nextDouble(), v = random.nextDouble();
        Vec3d local = switch (axis) {
            case X -> new Vec3d(plane, u * sideHeight, v);
            case Y -> new Vec3d(u, plane, v);
            case Z -> new Vec3d(u, v * sideHeight, plane);
        };
        if (!box.contains(local.offset(face, -1.0e-5))) return;
        var surface = local.add(Vec3d.of(half.pos()));
        var outside = surface.offset(face, 1.0e-5);
        var neighbor = BlockPos.ofFloored(outside);
        var shape = world.getBlockState(neighbor).getCollisionShape(world, neighbor);
        var point = outside.subtract(Vec3d.of(neighbor));
        for (var obstacle : shape.getBoundingBoxes()) {
            if (obstacle.contains(point)) return;
        }
        sink.accept(effect, surface.offset(face, offset));
    }
}
