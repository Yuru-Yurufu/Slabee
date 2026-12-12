package com.forestotzka.yurufu.slabee.a1.mixin;

import com.forestotzka.yurufu.slabee.a1.ColumnContact;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Entity.class)
abstract class EntityContact implements ColumnContact.Swimmer {
    @Unique private ColumnContact a1Contact;

    public ColumnContact a1$contact() {
        if (a1Contact == null) a1Contact = new ColumnContact();
        return a1Contact;
    }
}
