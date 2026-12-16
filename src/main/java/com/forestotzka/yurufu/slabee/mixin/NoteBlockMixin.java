package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.component.VanillaDoubleSlabs;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.BlockState;
import net.minecraft.block.NoteBlock;
import net.minecraft.block.enums.NoteBlockInstrument;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NoteBlock.class)
abstract class NoteBlockMixin {
    @WrapOperation(method = "getStateWithInstrument", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/block/BlockState;getInstrument()Lnet/minecraft/block/enums/NoteBlockInstrument;"))
    private NoteBlockInstrument instrumentBelow(BlockState floor, Operation<NoteBlockInstrument> original) {
        return original.call(VanillaDoubleSlabs.contains(floor) ? ModBlocks.DOUBLE_SLAB_BLOCK.getDefaultState() : floor);
    }
}
