package com.forestotzka.yurufu.slabee.mixin;

import net.minecraft.world.RaycastContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RaycastContext.class)
public interface RaycastContextAccessor {
    @Accessor("shapeType") RaycastContext.ShapeType slabee$shapeType();
    @Accessor("fluid") RaycastContext.FluidHandling slabee$fluid();
}
