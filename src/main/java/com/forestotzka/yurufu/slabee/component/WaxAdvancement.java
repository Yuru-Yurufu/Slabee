package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.mixin.LootContextPredicateAccessor;
import net.minecraft.advancement.criterion.Criteria;
import net.minecraft.advancement.criterion.ItemCriterion;
import net.minecraft.block.Block;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.loot.condition.LocationCheckLootCondition;
import net.minecraft.predicate.BlockPredicate;
import net.minecraft.predicate.entity.LocationPredicate;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/** ロウの進捗が調べる操作位置の素材だけを、実際に変えたハーフから渡す。 */
public record WaxAdvancement(BlockPredicate predicate, ServerWorld world, BlockPos pos, List<Block> sources) {
    private static final ThreadLocal<WaxAdvancement> ACTIVE = new ThreadLocal<>();

    public static List<Block> sourcesFor(BlockPredicate predicate, ServerWorld world, BlockPos pos) {
        var check = ACTIVE.get();
        return check != null && check.predicate == predicate && check.world == world && check.pos.equals(pos)
                ? check.sources : List.of();
    }

    public interface Context {
        void slabee$setWaxCheck(WaxAdvancement check);
        WaxAdvancement slabee$getWaxCheck();
    }

    static void record(ItemUsageContext context, ServerWorld world, List<Block> sources, boolean waxing) {
        if (sources.isEmpty()) return;
        var predicate = predicate(world, waxing ? "wax_on" : "wax_off");
        if (predicate != null) {
            ((Context) context).slabee$setWaxCheck(new WaxAdvancement(predicate, world, context.getBlockPos(), List.copyOf(sources)));
        }
    }

    public void run(Runnable trigger) {
        var previous = ACTIVE.get();
        try {
            ACTIVE.set(this);
            trigger.run();
        } finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }

    private static BlockPredicate predicate(ServerWorld world, String name) {
        var entry = world.getServer().getAdvancementLoader().get(Identifier.ofVanilla("husbandry/" + name));
        if (entry == null) return null;
        var criterion = entry.value().criteria().get(name);
        if (criterion == null || criterion.trigger() != Criteria.ITEM_USED_ON_BLOCK
                || !(criterion.conditions() instanceof ItemCriterion.Conditions conditions) || conditions.location().isEmpty()) return null;
        var location = (LootContextPredicateAccessor) conditions.location().get();
        for (var condition : location.slabee$getConditions()) {
            if (condition instanceof LocationCheckLootCondition check && BlockPos.ORIGIN.equals(check.offset())) {
                var block = check.predicate().flatMap(LocationPredicate::block);
                if (block.isPresent()) return block.get();
            }
        }
        return null;
    }
}
