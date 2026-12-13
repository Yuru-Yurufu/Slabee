package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.WaxAdvancement;
import net.minecraft.item.ItemUsageContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemUsageContext.class)
abstract class ItemUsageContextMixin implements WaxAdvancement.Context {
    @Unique private WaxAdvancement waxCheck;

    public void slabee$setWaxCheck(WaxAdvancement check) { waxCheck = check; }

    public WaxAdvancement slabee$getWaxCheck() { return waxCheck; }
}
