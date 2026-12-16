package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.BlockState;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.WitherSkullEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.explosion.EntityExplosionBehavior;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.world.explosion.ExplosionBehavior;

import java.util.Optional;
import java.util.function.BiConsumer;

/** One snapshot per double visited by this explosion. All rays contribute to the same two hits. */
public final class DoubleSlabBlast {
    private static final Optional<Float> IMPASSABLE = Optional.of(Float.POSITIVE_INFINITY);

    private final ComponentContainer cell;
    private final boolean cacheResistance;
    private Optional<Float> weaker;
    private float positiveCost;
    private float negativeCost;
    private float positiveRemaining;
    private float negativeRemaining;
    private boolean positiveHit;
    private boolean negativeHit;

    public DoubleSlabBlast(BlockView world, BlockPos pos, BlockState state, Explosion explosion, ExplosionBehavior behavior) {
        cell = ComponentLookup.resolve(world, pos, state).orElse(null);
        // Custom behaviors and entities can vary resistance between samples.
        cacheResistance = behavior.getClass() == ExplosionBehavior.class
                || behavior.getClass() == EntityExplosionBehavior.class && explosion.getEntity() != null
                && explosion.getEntity().getClass() == TntEntity.class;
    }

    public Optional<Float> sample(BlockView world, FluidState fluid, Explosion explosion, ExplosionBehavior behavior,
                                  Optional<Float> outer, float incoming) {
        // An undecoded pair cannot safely be split or looted.
        if (cell == null) return IMPASSABLE;
        if (weaker == null || !cacheResistance) {
            var positive = resistance(world, cell.components().getFirst(), fluid, explosion, behavior);
            var negative = resistance(world, cell.components().getLast(), fluid, explosion, behavior);
            positiveCost = cost(positive);
            negativeCost = cost(negative);
            weaker = positiveCost <= negativeCost ? positive : negative;
        }
        // A protection applied to the actual world block is a floor for both halves.
        float outerCost = cost(outer);
        positiveRemaining = incoming - Math.max(outerCost, positiveCost);
        negativeRemaining = incoming - Math.max(outerCost, negativeCost);
        return outerCost > Math.min(positiveCost, negativeCost) ? outer : weaker;
    }

    private static Optional<Float> resistance(BlockView world, ComponentRef half, FluidState fluid,
                                              Explosion explosion, ExplosionBehavior behavior) {
        if (half.state().getHardness(world, half.pos()) < 0) return IMPASSABLE;
        BlockState state = half.state();
        // A charged skull tests the wither_immune tag before capping the resistance.
        if (explosion.getEntity() instanceof WitherSkullEntity && behavior.getClass() == EntityExplosionBehavior.class) {
            var source = half.sourceBlock();
            if (source != null && source.getDefaultState().isIn(BlockTags.WITHER_IMMUNE)) state = source.getDefaultState();
        }
        return behavior.getBlastResistance(explosion, world, half.pos(), state, fluid);
    }

    private static float cost(Optional<Float> resistance) {
        return resistance.isPresent() ? (resistance.get() + 0.3F) * 0.3F : 0;
    }

    public boolean hit(ExplosionBehavior behavior, Explosion explosion, BlockView world) {
        if (cell == null) return false;
        positiveHit = positiveHit || positiveRemaining > 0 && behavior.canDestroyBlock(explosion, world, cell.pos(),
                cell.components().getFirst().state(), positiveRemaining);
        negativeHit = negativeHit || negativeRemaining > 0 && behavior.canDestroyBlock(explosion, world, cell.pos(),
                cell.components().getLast().state(), negativeRemaining);
        return positiveHit || negativeHit;
    }

    /** Returns true when the client can replay destruction of the entire cell. */
    public boolean apply(ServerWorld world, Explosion explosion, BiConsumer<ItemStack, BlockPos> drop) {
        if (cell == null) return false;
        var current = ComponentLookup.resolve(world, cell.pos()).orElse(null);
        if (current == null || current.kind() != cell.kind() || current.axis() != cell.axis()) return false;
        var positive = current.components().getFirst();
        var negative = current.components().getLast();
        boolean first = positiveHit && positive.block() == cell.components().getFirst().block();
        boolean second = negativeHit && negative.block() == cell.components().getLast().block();
        if (!first && !second) return false;

        var cause = MutationCause.natural();
        var result = first && second ? ComponentMutations.removeAll(world, cell.pos(), cause)
                : ComponentMutations.removeComponent(world, first ? positive : negative, cause);
        for (var removed : result.removed()) {
            afterExplosion(world, explosion, removed, drop);
        }
        return result.changed() && world.isAir(cell.pos());
    }

    private static void afterExplosion(ServerWorld world, Explosion explosion, ComponentRef half,
                                       BiConsumer<ItemStack, BlockPos> drop) {
        BlockPos pos = half.pos();
        if (half.block().shouldDropItemsOnExplosion(explosion)) {
            var loot = new LootContextParameterSet.Builder(world)
                    .add(LootContextParameters.ORIGIN, Vec3d.ofCenter(pos))
                    .add(LootContextParameters.TOOL, ItemStack.EMPTY)
                    .addOptional(LootContextParameters.THIS_ENTITY, explosion.getEntity());
            if (explosion.getDestructionType() == Explosion.DestructionType.DESTROY_WITH_DECAY) {
                loot.add(LootContextParameters.EXPLOSION_RADIUS, explosion.getPower());
            }
            half.state().onStacksDropped(world, pos, ItemStack.EMPTY, explosion.getCausingEntity() instanceof PlayerEntity);
            half.state().getDroppedStacks(loot).forEach(stack -> drop.accept(stack, pos));
        }
        half.block().onDestroyedByExplosion(world, pos, explosion);
    }
}
