package com.forestotzka.yurufu.slabee.gametest.mixin;

import com.forestotzka.yurufu.slabee.gametest.ReplacementProbe;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
abstract class ReplacementServerWorldMixin {
    @Inject(method = "playSound", at = @At("HEAD"))
    private void onSound(PlayerEntity player, double x, double y, double z, RegistryEntry<SoundEvent> sound, SoundCategory category,
                         float volume, float pitch, long seed, CallbackInfo ci) {
        var probe = ReplacementProbe.at((ServerWorld)(Object)this, BlockPos.ofFloored(x, y, z));
        if (probe == null) return;
        if (sound.value() == SoundEvents.ITEM_AXE_STRIP || sound.value() == SoundEvents.ITEM_AXE_SCRAPE
                || sound.value() == SoundEvents.ITEM_AXE_WAX_OFF) probe.axeSounds++;
        if (sound.value() == SoundEvents.ITEM_HOE_TILL) probe.tillSounds++;
        if (sound.value() == SoundEvents.ITEM_SHOVEL_FLATTEN) probe.flattenSounds++;
        if (sound.value() == SoundEvents.BLOCK_SPONGE_ABSORB) probe.absorbSounds++;
        if (sound.value() == SoundEvents.BLOCK_WET_SPONGE_DRIES) probe.drySounds++;
    }

    @Inject(method = "spawnParticles(Lnet/minecraft/particle/ParticleEffect;DDDIDDDD)I", at = @At("HEAD"))
    private void onParticles(net.minecraft.particle.ParticleEffect effect, double x, double y, double z, int count,
                             double dx, double dy, double dz, double speed,
                             org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Integer> cir) {
        var probe = ReplacementProbe.at((ServerWorld)(Object)this, BlockPos.ofFloored(x, y, z));
        if (probe != null && effect == net.minecraft.particle.ParticleTypes.SOUL) probe.soulParticles++;
    }

    @Inject(method = "syncWorldEvent", at = @At("HEAD"))
    private void onWorldEvent(PlayerEntity player, int event, BlockPos pos, int data, CallbackInfo ci) {
        var probe = ReplacementProbe.at((ServerWorld)(Object)this, pos);
        if (probe == null) return;
        if (event == WorldEvents.BLOCK_WAXED) probe.waxEvents++;
        if (event == WorldEvents.WAX_REMOVED) probe.unwaxEvents++;
        if (event == WorldEvents.BLOCK_SCRAPED) probe.scrapeEvents++;
        if (event == WorldEvents.WET_SPONGE_DRIES_OUT) probe.dryEffects++;
        if (event == 1505) probe.boneMealEffects++;
    }

    @Inject(method = "updateListeners", at = @At("HEAD"))
    private void onListeners(BlockPos pos, BlockState oldState, BlockState state, int flags, CallbackInfo ci) {
        var probe = ReplacementProbe.at((ServerWorld)(Object)this, pos);
        if (probe != null) probe.observeListener();
    }

    @Inject(method = "updateNeighborsAlways", at = @At("HEAD"))
    private void onNeighbors(BlockPos pos, Block block, CallbackInfo ci) {
        var probe = ReplacementProbe.at((ServerWorld)(Object)this, pos);
        if (probe != null) probe.observeNeighbor();
    }
}
