package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.component.SupportContact;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.block.BlockState;
import net.minecraft.enchantment.EnchantmentEffectContext;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.Objects;
import java.util.Optional;
import java.util.Random;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin extends Entity {

    public LivingEntityMixin(EntityType<? extends LivingEntity> entityType, World world) {
        super(entityType, world);
    }

    @Shadow
    private Optional<BlockPos> climbingPos;

    @Unique
    private final Random random = new Random();

    @Unique
    private World world;

    @Inject(
            method = "fall",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/world/ServerWorld;spawnParticles(Lnet/minecraft/particle/ParticleEffect;DDDIDDDD)I"
            ),
            cancellable = true,
            locals = LocalCapture.CAPTURE_FAILSOFT
    )
    private void fall(double heightDifference, boolean onGround, BlockState state, BlockPos landedPosition, CallbackInfo ci, ServerWorld serverWorld, double d, double e, double f, double g, BlockPos blockPos, float k, double l, int m) {
        if (SlabeeUtils.isDoubleSlab(state)) {
            LivingEntity entity = (LivingEntity) (Object) this;
            world = entity.getWorld();
            BlockState particleState;

            if (state.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)) {
                particleState = getTopSlabState(landedPosition);
            } else {
                particleState = getRandomVerticalSlabState(landedPosition);
            }

            ((ServerWorld) world).spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, particleState), e, f, g, m, 0.0, 0.0, 0.0, 0.15000000596046448);

            super.fall(heightDifference, onGround, particleState, landedPosition);
            if (onGround) {
                this.climbingPos = Optional.empty();
            }

            ci.cancel();
        }

    }

    @Unique
    private BlockState getTopSlabState(BlockPos pos) {
        DoubleSlabBlockEntity entity = (DoubleSlabBlockEntity) world.getBlockEntity(pos);
        return Objects.requireNonNull(entity).getPositiveSlabState();
    }

    @Unique
    private BlockState getRandomVerticalSlabState(BlockPos pos) {
        DoubleVerticalSlabBlockEntity entity = (DoubleVerticalSlabBlockEntity) world.getBlockEntity(pos);
        if (random.nextBoolean()) {
            return Objects.requireNonNull(entity).getPositiveSlabState();
        } else {
            return Objects.requireNonNull(entity).getNegativeSlabState();
        }
    }

    @Unique private boolean checkedSoulFloor;
    @Unique private boolean wasSlabFloor;
    @Unique private boolean wasSoulFloor;

    // 同じブロック座標で接触面を渡ったときだけ、靴のソウルスピードを再評価する。
    @ModifyExpressionValue(method = "baseTick", at = @At(value = "INVOKE",
            remap = false, target = "Lcom/google/common/base/Objects;equal(Ljava/lang/Object;Ljava/lang/Object;)Z"))
    private boolean updateSoulFloor(boolean samePosition) {
        LivingEntity living = (LivingEntity)(Object)this;
        var boots = living.getEquippedStack(EquipmentSlot.FEET);
        if (!boots.hasEnchantments()) {
            checkedSoulFloor = false;
            return samePosition;
        }
        ServerWorld server = (ServerWorld)getWorld();
        var enchantment = server.getRegistryManager().get(RegistryKeys.ENCHANTMENT).entryOf(Enchantments.SOUL_SPEED);
        int level = EnchantmentHelper.getLevel(enchantment, boots);
        if (level == 0) {
            checkedSoulFloor = false;
            return samePosition;
        }
        boolean slab = SupportContact.componentFloor(server.getBlockState(getSteppingPos()));
        boolean soul = SupportContact.soul(living);
        if (samePosition && checkedSoulFloor && (slab || wasSlabFloor) && wasSoulFloor != soul) {
            enchantment.value().applyLocationBasedEffects(server, level, new EnchantmentEffectContext(boots, EquipmentSlot.FEET, living), living);
        }
        checkedSoulFloor = true;
        wasSlabFloor = slab;
        wasSoulFloor = soul;
        return samePosition;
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
