package com.forestotzka.yurufu.slabee.component;

import com.forestotzka.yurufu.slabee.Slabee;
import com.forestotzka.yurufu.slabee.block.ModBlockMap;
import net.minecraft.block.Block;
import net.minecraft.block.Oxidizable;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.HoneycombItem;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.world.WorldEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class ComponentToolActions {
    private ComponentToolActions() {}

    private enum Effect {
        WAX(null, WorldEvents.BLOCK_WAXED),
        STRIP(SoundEvents.ITEM_AXE_STRIP, 0),
        SCRAPE(SoundEvents.ITEM_AXE_SCRAPE, WorldEvents.BLOCK_SCRAPED),
        UNWAX(SoundEvents.ITEM_AXE_WAX_OFF, WorldEvents.WAX_REMOVED);

        final SoundEvent sound;
        final int event;
        Effect(SoundEvent sound, int event) {
            this.sound = sound;
            this.event = event;
        }
    }

    private record Change(Block target, Effect effect) {}

    public static ActionResult wax(ItemUsageContext context) {
        return use(context, source -> new Change(HoneycombItem.UNWAXED_TO_WAXED_BLOCKS.get().get(source), Effect.WAX));
    }

    public static ActionResult axe(ItemUsageContext context, Map<Block, Block> strippedBlocks) {
        return use(context, source -> {
            Block stripped = strippedBlocks.get(source);
            if (stripped != null) return new Change(stripped, Effect.STRIP);
            var previous = Oxidizable.getDecreasedOxidationBlock(source);
            if (previous.isPresent()) return new Change(previous.get(), Effect.SCRAPE);
            return new Change(HoneycombItem.WAXED_TO_UNWAXED_BLOCKS.get().get(source), Effect.UNWAX);
        });
    }

    private static ActionResult use(ItemUsageContext context, Function<Block, Change> transition) {
        var world = context.getWorld();
        var pos = context.getBlockPos();
        var cell = ComponentLookup.resolve(world, pos).orElse(null);
        // バニラの単体（横の銅ハーフを含む）は元のアイテム処理へ渡す。
        if (cell == null || (!cell.isDouble() && !Registries.BLOCK.getId(cell.single().block()).getNamespace().equals(Slabee.MOD_ID))) {
            return ActionResult.PASS;
        }

        var player = context.getPlayer();
        boolean sneaking = player != null && player.isSneaking();
        var aimed = sneaking ? BreakTargeting.select(player, cell) : cell.selectByHit(context.getHitPos(), context.getSide());
        var replacements = new ArrayList<ComponentReplacement>(2);
        Effect feedback = null;
        var waxSources = new ArrayList<Block>(2);
        for (var ref : sneaking ? List.of(aimed) : cell.components()) {
            var source = ref.sourceBlock();
            if (source == null) continue;
            var change = transition.apply(source);
            Block target = change.target();
            Block half = ref.shape() == ComponentShape.HORIZONTAL
                    ? ModBlockMap.originalToSlab(target) : ModBlockMap.originalToVerticalSlab(target);
            if (half == null) continue;
            replacements.add(new ComponentReplacement(ref, target));
            // 混在時はクリックした側の演出を優先する。対象外なら実際に変わる側の演出。
            if (feedback == null || ref.equals(aimed)) feedback = change.effect();
            if (change.effect() == Effect.WAX || change.effect() == Effect.UNWAX) waxSources.add(source);
        }
        if (feedback == null) return ActionResult.PASS;
        if (!(world instanceof ServerWorld server)) return ActionResult.SUCCESS;
        var stack = context.getStack();
        if (!ComponentMutations.replaceComponents(server, pos, replacements, MutationCause.itemUse(player, stack)).changed()) {
            return ActionResult.PASS;
        }
        WaxAdvancement.record(context, server, waxSources, feedback == Effect.WAX);
        if (feedback == Effect.WAX) stack.decrementUnlessCreative(1, player);
        else if (player != null) stack.damage(1, player, LivingEntity.getSlotForHand(context.getHand()));
        if (feedback.sound != null) server.playSound(null, pos, feedback.sound, SoundCategory.BLOCKS, 1, 1);
        if (feedback.event != 0) server.syncWorldEvent(null, feedback.event, pos, 0);
        return ActionResult.CONSUME;
    }
}
