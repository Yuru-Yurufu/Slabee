package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.Slabee;
import com.mojang.serialization.MapCodec;
import net.minecraft.entity.Entity;
import net.minecraft.loot.condition.LootCondition;
import net.minecraft.loot.condition.LootConditionType;
import net.minecraft.loot.context.LootContext;
import net.minecraft.loot.context.LootContextParameter;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

import java.util.Set;

/** ソウルスピードの床条件。速度・粒子・耐久の抽選はバニラの効果を使う。 */
public enum SoulSurfaceCondition implements LootCondition {
    INSTANCE;

    private static final LootConditionType TYPE = new LootConditionType(MapCodec.unit(INSTANCE));

    public static void register() {
        Registry.register(Registries.LOOT_CONDITION_TYPE, Identifier.of(Slabee.MOD_ID, "on_soul_surface"), TYPE);
    }

    @Override
    public LootConditionType getType() {
        return TYPE;
    }

    @Override
    public Set<LootContextParameter<?>> getRequiredParameters() {
        return Set.of(LootContextParameters.THIS_ENTITY);
    }

    @Override
    public boolean test(LootContext context) {
        Entity entity = context.get(LootContextParameters.THIS_ENTITY);
        return entity != null && SupportContact.soul(entity);
    }
}
