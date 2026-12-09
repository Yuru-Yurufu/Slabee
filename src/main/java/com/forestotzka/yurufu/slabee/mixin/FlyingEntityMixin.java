package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.SupportContact;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.FlyingEntity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FlyingEntity.class)
public abstract class FlyingEntityMixin extends Entity {
    public FlyingEntityMixin(EntityType<? extends FlyingEntity> type, World world) {
        super(type, world);
    }

    @ModifyExpressionValue(
            method = "travel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/block/Block;getSlipperiness()F"
            )
    )
    private float wrapSlipperiness(float original) {
        return SupportContact.friction(this, original);
    }
}
