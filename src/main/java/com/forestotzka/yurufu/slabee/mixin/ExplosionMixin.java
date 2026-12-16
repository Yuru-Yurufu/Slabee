package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlock;
import com.forestotzka.yurufu.slabee.component.DoubleSlabBlast;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.world.explosion.ExplosionBehavior;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;

@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Shadow @Final private ExplosionBehavior behavior;
    @Shadow @Final private World world;
    @Shadow @Final private Explosion.DestructionType destructionType;
    @Unique private Map<BlockPos, DoubleSlabBlast> slabee$doubles;
    @Unique private Set<BlockPos> slabee$retained;

    @ModifyExpressionValue(method = "collectBlocksAndDamageEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/explosion/ExplosionBehavior;getBlastResistance(Lnet/minecraft/world/explosion/Explosion;Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;Lnet/minecraft/fluid/FluidState;)Ljava/util/Optional;"))
    private Optional<Float> slabee$resistance(Optional<Float> outer, @Local BlockState state, @Local BlockPos pos,
                                              @Local FluidState fluid, @Local(ordinal = 0) float incoming) {
        if (!(state.getBlock() instanceof AbstractDoubleSlabBlock) || !(world instanceof ServerWorld)
                || destructionType == Explosion.DestructionType.TRIGGER_BLOCK) return outer;
        if (slabee$doubles == null) slabee$doubles = new HashMap<>();
        var cell = slabee$doubles.get(pos);
        if (cell == null) {
            cell = new DoubleSlabBlast(world, pos, state, (Explosion)(Object)this, behavior);
            slabee$doubles.put(pos.toImmutable(), cell);
        }
        return cell.sample(world, fluid, (Explosion)(Object)this, behavior, outer, incoming);
    }

    @ModifyExpressionValue(method = "collectBlocksAndDamageEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/explosion/ExplosionBehavior;canDestroyBlock(Lnet/minecraft/world/explosion/Explosion;Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/BlockState;F)Z"))
    private boolean slabee$hit(boolean allowed, @Local BlockState state, @Local BlockPos pos) {
        if (!allowed || slabee$doubles == null || !(state.getBlock() instanceof AbstractDoubleSlabBlock)) return allowed;
        var cell = slabee$doubles.get(pos);
        return cell == null || cell.hit(behavior, (Explosion)(Object)this, world);
    }

    @WrapWithCondition(method = "affectWorld", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;onExploded(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/world/explosion/Explosion;Ljava/util/function/BiConsumer;)V"))
    private boolean slabee$destroy(BlockState state, World world, BlockPos pos, Explosion explosion,
                                BiConsumer<ItemStack, BlockPos> drop) {
        var cell = slabee$doubles == null ? null : slabee$doubles.get(pos);
        if (cell == null) return true;
        if (!cell.apply((ServerWorld)world, explosion, drop)) {
            if (slabee$retained == null) slabee$retained = new HashSet<>();
            slabee$retained.add(pos);
        }
        return false;
    }

    @Inject(method = "affectWorld", at = @At("RETURN"))
    private void slabee$finish(boolean particles, CallbackInfo ci) {
        // The explosion packet replays whole-cell removal; survivors use the normal block update.
        if (slabee$retained != null) {
            ((Explosion)(Object)this).getAffectedBlocks().removeIf(slabee$retained::contains);
            slabee$retained = null;
        }
        slabee$doubles = null;
    }
}
