package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.SupportContact;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.entity.vehicle.VehicleEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BoatEntity.class)
public abstract class BoatEntityMixin extends VehicleEntity {
    public BoatEntityMixin(EntityType<?> entityType, World world) {
        super(entityType, world);
    }

    @ModifyExpressionValue(
            method = "getNearbySlipperiness",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/block/Block;getSlipperiness()F"
            )
    )
    private float wrapSlipperiness(float original, @Local BlockPos.Mutable pos, @Local BlockState state,
                                   @Local(index = 11) LocalIntRef count) {
        // バニラは触れたブロックごとに摩擦を足し、直後に個数を1増やす。触れたComponentの数だけ数える。
        int[] touched = new int[1];
        float friction = SupportContact.boatFriction(this, pos, state, original, touched);
        count.set(count.get() + touched[0] - 1);
        return friction;
    }
}
