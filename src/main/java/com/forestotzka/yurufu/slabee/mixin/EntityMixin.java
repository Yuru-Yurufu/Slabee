package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.SlabeeUtils;
import com.forestotzka.yurufu.slabee.block.*;
import com.forestotzka.yurufu.slabee.component.FireComponents;
import com.forestotzka.yurufu.slabee.component.LoweredBlocks;
import com.forestotzka.yurufu.slabee.component.SupportContact;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.Objects;
import java.util.Random;
import java.util.stream.Stream;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @Shadow
    public abstract void playSound(SoundEvent sound, float volume, float pitch);

    @Shadow private World world;

    @Shadow
    public abstract World getWorld();

    @Shadow
    public abstract double getY();

    @Unique
    private final Random random = new Random();

    @Unique private boolean slabee$shiftedFireContact;

    @Inject(method = "move", at = @At("HEAD"))
    private void resetFireContact(CallbackInfo ci) {
        slabee$shiftedFireContact = false;
    }

    @WrapOperation(method = "checkBlockCollision", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;onEntityCollision(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/entity/Entity;)V"))
    private void loweredContact(BlockState state, World world, BlockPos pos, Entity entity, Operation<Void> contact) {
        if (state.isAir()) {
            contact.call(state, world, pos, entity);
            return;
        }
        boolean lowered = LoweredBlocks.loweredContact(world, pos, state);
        if (lowered && LoweredBlocks.fire(state)) slabee$shiftedFireContact = true;
        if (!lowered || entity.getBoundingBox().minY + 1e-7 < pos.getY() + 1 - LoweredBlocks.DROP) {
            contact.call(state, world, pos, entity);
        }
        if (!LoweredBlocks.mayContainContactAbove(state)) return;
        double top = entity.getBoundingBox().maxY - 1e-7;
        // 上のセルにも入った場合は、そのセルの通常の走査で一度だけ呼ばれる。
        if (top < pos.getY() + 1 - LoweredBlocks.DROP || top >= pos.getY() + 1) return;
        BlockPos above = pos.up();
        BlockState upper = world.getBlockState(above);
        if (LoweredBlocks.loweredContact(world, above, upper)) {
            contact.call(upper, world, above, entity);
            if (LoweredBlocks.fire(upper)) slabee$shiftedFireContact = true;
        }
    }

    // 移動後の消火判定も同じ高さにする。通常のセルではバニラの走査をそのまま使う。
    @WrapOperation(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getStatesInBoxIfLoaded(Lnet/minecraft/util/math/Box;)Ljava/util/stream/Stream;"))
    private Stream<BlockState> shiftedFireStates(World world, Box box, Operation<Stream<BlockState>> original) {
        if (!slabee$shiftedFireContact) return original.call(world, box);
        if (!world.isRegionLoaded(BlockPos.ofFloored(box.minX, box.minY, box.minZ),
                BlockPos.ofFloored(box.maxX, box.maxY, box.maxZ))) return Stream.empty();
        return BlockPos.stream(box).map(pos -> {
            BlockState state = world.getBlockState(pos);
            if (LoweredBlocks.fire(state) && LoweredBlocks.lowered(world, pos, state) && box.minY >= pos.getY() + 1 - LoweredBlocks.DROP) {
                return Blocks.AIR.getDefaultState();
            }
            if (FireComponents.bottomSlab(state) && box.maxY >= pos.getY() + 1 - LoweredBlocks.DROP) {
                BlockState above = world.getBlockState(pos.up());
                if (LoweredBlocks.fire(above)) return above;
            }
            return state;
        });
    }

    @ModifyReturnValue(method = "getVelocityMultiplier", at = @At("RETURN"))
    private float supportVelocity(float vanilla) {
        return SupportContact.velocity((Entity)(Object)this, vanilla);
    }

    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void playStepSound(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (state.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)) {
            DoubleSlabBlockEntity entity = (DoubleSlabBlockEntity) world.getBlockEntity(pos);
            BlockSoundGroup blockSoundGroup = Objects.requireNonNull(entity).getPositiveSlabState().getSoundGroup();

            playSound(blockSoundGroup, ci);
        } else if (state.isOf(ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK)) {
            DoubleVerticalSlabBlockEntity entity = (DoubleVerticalSlabBlockEntity) world.getBlockEntity(pos);
            BlockState playState;

            if (random.nextBoolean()) {
                playState = Objects.requireNonNull(entity).getPositiveSlabState();
            } else {
                playState = Objects.requireNonNull(entity).getNegativeSlabState();
            }
            BlockSoundGroup blockSoundGroup = playState.getSoundGroup();

            playSound(blockSoundGroup, ci);
        }
    }

    @Unique
    private void playSound(BlockSoundGroup blockSoundGroup, CallbackInfo ci) {
        this.playSound(blockSoundGroup.getStepSound(), blockSoundGroup.getVolume() * 0.15F, blockSoundGroup.getPitch());
        ci.cancel();
    }

    @Inject(
            method = "spawnSprintingParticles",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/World;addParticle(Lnet/minecraft/particle/ParticleEffect;DDDDDD)V"
            ),
            cancellable = true,
            locals = LocalCapture.CAPTURE_FAILSOFT
    )
    private void spawnSprintingParticles(CallbackInfo ci, BlockPos blockPos, BlockState blockState, Vec3d vec3d, BlockPos blockPos2, double d, double e) {
        if (SlabeeUtils.isDoubleSlab(blockState)) {
            BlockState particleState;

            if (blockState.isOf(ModBlocks.DOUBLE_SLAB_BLOCK)) {
                DoubleSlabBlockEntity entity = (DoubleSlabBlockEntity) world.getBlockEntity(blockPos);
                particleState = Objects.requireNonNull(entity).getPositiveSlabState();
            } else {
                DoubleVerticalSlabBlockEntity entity = (DoubleVerticalSlabBlockEntity) world.getBlockEntity(blockPos);
                if (random.nextBoolean()) {
                    particleState = Objects.requireNonNull(entity).getPositiveSlabState();
                } else {
                    particleState = Objects.requireNonNull(entity).getNegativeSlabState();
                }
            }

            this.getWorld().addParticle(new BlockStateParticleEffect(ParticleTypes.BLOCK, particleState), d, this.getY() + 0.1, e, vec3d.x * -4.0, 1.5, vec3d.z * -4.0);
            ci.cancel();
        }
    }
}
