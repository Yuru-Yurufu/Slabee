package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.minecraft.block.*;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

/** 足裏と同じ高さにあり、面積が重なる衝突面だけを集計する。 */
public record SupportContact(float friction, float velocity, boolean magma, boolean soul) {
    private static final SupportContact EMPTY = new SupportContact(Blocks.AIR.getSlipperiness(), 1, false, false);
    private static final double EPSILON = 1e-6;

    public static boolean componentFloor(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof SlabBlock) return state.get(SlabBlock.TYPE) != SlabType.DOUBLE;
        if (block instanceof VerticalSlabBlock) return !state.get(VerticalSlabBlock.IS_DOUBLE);
        return block instanceof AbstractDoubleSlabBlock;
    }

    private static SupportContact at(Entity entity, BlockPos pos, BlockState state) {
        World world = entity.getWorld();
        var cell = ComponentLookup.resolve(world, pos, state);
        if (cell.isEmpty()) return EMPTY;
        Box feet = entity.getBoundingBox().offset(-pos.getX(), -pos.getY(), -pos.getZ());
        double tolerance = entity instanceof BoatEntity ? .001 : EPSILON;
        ShapeContext context = ShapeContext.of(entity);
        float friction = 0;
        float velocity = 1;
        boolean magma = false;
        boolean soul = false;
        boolean found = false;
        for (var half : cell.get().components()) {
            if (!SoilSurface.exposed(half)) continue;
            var shape = half.state().getCollisionShape(world, pos, context);
            for (Box box : shape.getBoundingBoxes()) {
                if (Math.abs(box.maxY - feet.minY) > tolerance || box.minX >= feet.maxX || box.maxX <= feet.minX
                        || box.minZ >= feet.maxZ || box.maxZ <= feet.minZ) continue;
                friction = found ? Math.max(friction, half.block().getSlipperiness()) : half.block().getSlipperiness();
                velocity = found ? Math.min(velocity, half.block().getVelocityMultiplier()) : half.block().getVelocityMultiplier();
                magma |= half.sourceBlock() == Blocks.MAGMA_BLOCK;
                soul |= half.state().isIn(BlockTags.SOUL_SPEED_BLOCKS);
                found = true;
                break;
            }
        }
        return found ? new SupportContact(friction, velocity, magma, soul) : EMPTY;
    }

    public static float friction(Entity entity, BlockPos pos, BlockState state, float vanilla) {
        return componentFloor(state) ? at(entity, pos, state).friction : vanilla;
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

    public static void stepOnMagma(World world, BlockPos pos, BlockState state, Entity entity) {
        if (entity instanceof LivingEntity && !entity.bypassesSteppingEffects()
                && (!componentFloor(state) || at(entity, pos, state).magma)) {
            entity.damage(world.getDamageSources().hotFloor(), 1.0F);
        }
    }
}
