package com.forestotzka.yurufu.slabee.component;

import net.minecraft.block.BlockState;
import net.minecraft.entity.mob.PiglinBrain;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.stat.Stats;
import net.minecraft.util.math.BlockPos;

import java.util.List;
import java.util.Optional;

/**
 * プレイヤーがダブルハーフを壊す処理（beta.4 Stage 4）。バニラの {@code tryBreakBlock} の
 * {@code onBreak}・ブロックの削除・{@code postMine}・{@code afterBreak} に当たる部分を、ハーフ単位で行う。
 *
 * <ul>
 *   <li>スニーク中は、{@link BreakTargeting} で選んだハーフだけを取り除く。それ以外はセルのハーフをすべて取り除く</li>
 *   <li>ピグリン：取り除くハーフに守られたブロック（金のブロックなど）があれば怒らせる（クリエイティブでも）</li>
 *   <li>サバイバル：ドロップと統計は、適正な道具で掘れたハーフ（{@link MutationCause#dropsLootFor}）ごと。
 *       道具の耐久値と満腹度は、1回の破壊につき1回（バニラのダブルハーフと同じ）</li>
 * </ul>
 */
public final class PlayerBreaks {
    /** バニラの {@code Block.afterBreak} と同じ満腹度 */
    private static final float BREAK_EXHAUSTION = 0.005F;

    private PlayerBreaks() {}

    public static MutationResult breakAsPlayer(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
        Optional<ComponentContainer> found = ComponentLookup.resolveHalves(world, pos, world.getBlockState(pos));
        if (found.isEmpty()) {
            return MutationResult.noChange(MutationCause.playerBreak(player, ItemStack.EMPTY), world.getBlockState(pos));
        }
        ComponentContainer container = found.get();
        List<ComponentRef> targets = player.isSneaking()
                ? List.of(BreakTargeting.select(player, container))
                : container.components();

        if (targets.stream().anyMatch(ref -> ref.state().isIn(BlockTags.GUARDED_BY_PIGLINS))) {
            PiglinBrain.onGuardedBlockInteracted(player, false);
        }

        ItemStack mainHand = player.getMainHandStack();
        // ドロップは、耐久値が減る前の道具で決める（バニラと同じ。最後の一回で壊れた道具でもエンチャントが効く）
        MutationCause cause = MutationCause.playerBreak(player, mainHand.copy());
        MutationResult result = player.isSneaking()
                ? ComponentMutations.removeComponent(world, targets.getFirst(), cause)
                : ComponentMutations.removeAll(world, pos, cause);
        if (!result.changed() || cause.kind() != MutationCause.Kind.SURVIVAL_BREAK) {
            return result;
        }

        BlockState hardest = result.removed().getFirst().state();
        boolean harvestedAny = false;
        for (ComponentRef ref : result.removed()) {
            BlockState state = ref.state();
            if (state.getHardness(world, pos) > hardest.getHardness(world, pos)) {
                hardest = state;
            }
            if (cause.dropsLootFor(state)) {
                player.incrementStat(Stats.MINED.getOrCreateStat(ref.block()));
                harvestedAny = true;
            }
        }
        mainHand.postMine(world, hardest, pos, player);
        if (harvestedAny) {
            player.addExhaustion(BREAK_EXHAUSTION);
        }
        return result;
    }
}
