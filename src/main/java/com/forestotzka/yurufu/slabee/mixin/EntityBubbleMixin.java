package com.forestotzka.yurufu.slabee.mixin;

import com.forestotzka.yurufu.slabee.component.BubbleContact;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Entity.class)
abstract class EntityBubbleMixin implements BubbleContact.Swimmer {
    @Unique private BubbleContact slabee$bubbleContact;

    @Override
    public BubbleContact slabee$contact(boolean create) {
        if (create && slabee$bubbleContact == null) slabee$bubbleContact = new BubbleContact();
        return slabee$bubbleContact;
    }
}
