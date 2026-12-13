package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import com.forestotzka.yurufu.slabee.block.DoubleSlabRenderData;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

/** 足裏と同じ高さにあり、面積が重なる衝突面を持つComponentから、床の効果を決める。 */
public record SupportContact(float friction, float velocity, boolean magma, boolean soul) {
    private static final SupportContact EMPTY = new SupportContact(Blocks.AIR.getSlipperiness(), 1, false, false);
    private static final double EPSILON = 1e-6;

    public static boolean componentFloor(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof SlabBlock) return state.get(SlabBlock.TYPE) != SlabType.DOUBLE;
        if (block instanceof VerticalSlabBlock) return !state.get(VerticalSlabBlock.IS_DOUBLE);
        return block instanceof AbstractDoubleSlabBlock;
    }

    /** 足裏に触れるComponentのうち、Entityの中心に最も近い1つ。バニラの`findSupportingBlockPos`と同じ選び方。 */
    private static SupportContact at(Entity entity, BlockPos pos, BlockState state) {
        Touch best = closest(entity, pos, state);
        return best == null ? EMPTY : best.contact;
    }

    static ComponentRef supportingHalf(Entity entity, BlockPos pos, BlockState state) {
        Touch best = closest(entity, pos, state);
        return best == null ? null : best.half;
    }

    private static Touch closest(Entity entity, BlockPos pos, BlockState state) {
        double x = entity.getX() - pos.getX(), z = entity.getZ() - pos.getZ();
        Touch best = null;
        double bestDistance = Double.POSITIVE_INFINITY, bestX = 0, bestZ = 0;
        for (Touch touch : touches(entity, pos, state)) {
            double d = (touch.x - x) * (touch.x - x) + (touch.z - z) * (touch.z - z);
            // 同じ距離ならバニラのBlockPos.compareToと同じく、Zが大きい側、次にXが大きい側。
            if (d < bestDistance || d == bestDistance && (touch.z > bestZ || touch.z == bestZ && touch.x > bestX)) {
                best = touch;
                bestDistance = d;
                bestX = touch.x;
                bestZ = touch.z;
            }
        }
        return best;
    }

    private record Touch(ComponentRef half, SupportContact contact, double x, double z) {}

    private static java.util.List<Touch> touches(Entity entity, BlockPos pos, BlockState state) {
        World world = entity.getWorld();
        var cell = ComponentLookup.resolve(world, pos, state);
        if (cell.isEmpty()) return java.util.List.of();
        Box feet = entity.getBoundingBox().offset(-pos.getX(), -pos.getY(), -pos.getZ());
        double tolerance = entity instanceof BoatEntity ? .001 : EPSILON;
        ShapeContext context = ShapeContext.of(entity);
        var touches = new java.util.ArrayList<Touch>(2);
        for (var half : cell.get().components()) {
            if (!SoilSurface.exposed(half)) continue;
            var shape = half.state().getCollisionShape(world, pos, context);
            for (Box box : shape.getBoundingBoxes()) {
                if (Math.abs(box.maxY - feet.minY) > tolerance || box.minX >= feet.maxX || box.maxX <= feet.minX
                        || box.minZ >= feet.maxZ || box.maxZ <= feet.minZ) continue;
                var bounds = shape.getBoundingBox();
                var contact = new SupportContact(half.block().getSlipperiness(), half.block().getVelocityMultiplier(),
                        half.sourceBlock() == Blocks.MAGMA_BLOCK, half.state().isIn(BlockTags.SOUL_SPEED_BLOCKS));
                touches.add(new Touch(half, contact, (bounds.minX + bounds.maxX) / 2, (bounds.minZ + bounds.maxZ) / 2));
                break;
            }
        }
        return touches;
    }

    /**
     * ボートの平均摩擦用。バニラはボートの下に触れるブロックごとに摩擦を足して数で割るので、
     * 触れているComponentもそれぞれ1つのブロックとして数える。戻り値は摩擦の合計で、{@code count}に個数を返す。
     */
    public static float boatFriction(Entity entity, BlockPos pos, BlockState state, float vanilla, int[] count) {
        count[0] = 1;
        if (!componentFloor(state)) return vanilla;
        var touches = touches(entity, pos, state);
        if (touches.isEmpty()) return EMPTY.friction;
        float sum = 0;
        for (Touch touch : touches) sum += touch.contact.friction;
        count[0] = touches.size();
        return sum;
    }

    public static float friction(Entity entity, float vanilla) {
        BlockPos pos = entity.getSteppingPos();
        var world = entity.getWorld();
        BlockState support = world.getBlockState(pos);
        if (componentFloor(support)) return at(entity, pos, support).friction;
        if (vanilla != EMPTY.friction && componentFloor(world.getBlockState(entity.getVelocityAffectingPos()))) {
            return support.getBlock().getSlipperiness();
        }
        return vanilla;
    }

    public static float velocity(Entity entity, float vanilla) {
        var world = entity.getWorld();
        BlockPos pos = entity.getSteppingPos();
        BlockState state = world.getBlockState(pos);
        BlockState inside = world.getBlockState(entity.getBlockPos());
        if (inside.isOf(Blocks.WATER) || inside.isOf(Blocks.BUBBLE_COLUMN)) return vanilla;
        if (inside.getBlock().getVelocityMultiplier() != 1 && !componentFloor(inside)) return vanilla;
        if (componentFloor(state)) return at(entity, pos, state).velocity;
        // 足元の空間に張り出したり、足から離れたりしたハーフは床に含めない。
        if (vanilla != 1 && (componentFloor(inside) || componentFloor(world.getBlockState(entity.getVelocityAffectingPos())))) {
            return state.getBlock().getVelocityMultiplier();
        }
        return vanilla;
    }

    public static boolean soul(Entity entity) {
        BlockPos pos = entity.getSteppingPos();
        BlockState state = entity.getWorld().getBlockState(pos);
        if (componentFloor(state)) return at(entity, pos, state).soul;
        BlockState sampled = entity.getWorld().getBlockState(entity.getVelocityAffectingPos());
        return !componentFloor(sampled) && sampled.isIn(BlockTags.SOUL_SPEED_BLOCKS);
    }

    public static boolean landedOnHay(Entity entity, BlockPos pos, BlockState state) {
        if (state.isOf(ModBlocks.HAY_SLAB)
                || state.isOf(ModBlocks.HAY_VERTICAL_SLAB)) return true;
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock)
                || !(entity.getWorld().getBlockEntityRenderData(pos) instanceof DoubleSlabRenderData data)
                || !(data.positive().isOf(ModBlocks.HAY_SLAB)
                || data.positive().isOf(ModBlocks.HAY_VERTICAL_SLAB)
                || data.negative().isOf(ModBlocks.HAY_VERTICAL_SLAB))) return false;
        var contact = supportingHalf(entity, pos, state);
        return contact != null && contact.sourceBlock() == Blocks.HAY_BLOCK;
    }

    public static void stepOnMagma(World world, BlockPos pos, BlockState state, Entity entity) {
        if (entity instanceof LivingEntity && !entity.bypassesSteppingEffects()
                && (!componentFloor(state) || at(entity, pos, state).magma)) {
            entity.damage(world.getDamageSources().hotFloor(), 1.0F);
        }
    }
}
