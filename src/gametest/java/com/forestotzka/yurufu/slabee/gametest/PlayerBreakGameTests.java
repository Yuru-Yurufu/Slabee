package com.forestotzka.yurufu.slabee.gametest;

import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.stat.Stats;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

/**
 * プレイヤーがダブルハーフを壊したときの、プレイヤー側の結果（beta.4 Stage 4b）。
 * ドロップ・統計・道具の耐久値・満腹度を、バニラのブロックの破壊と同じ規則で出す。
 */
public class PlayerBreakGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);
    /** 上の面の中心を見る位置（目）と点 */
    private static final Vec3d EYE_ABOVE = new Vec3d(0.5, 2.6, -0.8);
    private static final Vec3d TOP_FACE = new Vec3d(1.5, 2.0, 1.5);

    /** サバイバルでスニーク破壊 → 見ている側のドロップ1つ、統計1、道具の耐久値1、満腹度が減る */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void survivalSneakBreakCostsLikeVanilla(TestContext context) {
        placeDouble(context, POS, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        ServerPlayerEntity player = survivalPlayer(context, new ItemStack(Items.IRON_PICKAXE));
        player.setSneaking(true);
        HalfBreakGameTests.aim(context, player, EYE_ABOVE, TOP_FACE);
        float exhaustion = player.getHungerManager().getExhaustion();

        player.interactionManager.tryBreakBlock(context.getAbsolutePos(POS));

        expectState(context, POS, Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        expect(context, itemCount(context, Items.STONE_SLAB) == 1, "石のハーフが1つ出る", itemCount(context, Items.STONE_SLAB));
        expect(context, itemCount(context, Items.OAK_SLAB) == 0, "残った側は出ない", itemCount(context, Items.OAK_SLAB));
        expect(context, mined(player, Blocks.STONE_SLAB) == 1, "石のハーフの統計が1", mined(player, Blocks.STONE_SLAB));
        expect(context, player.getMainHandStack().getDamage() == 1, "ピッケルの耐久値が1減る", player.getMainHandStack().getDamage());
        expect(context, player.getHungerManager().getExhaustion() > exhaustion, "満腹度が減る", player.getHungerManager().getExhaustion());
        context.complete();
    }

    /** 素手で石とオークのダブルハーフを壊す → オークだけ出る。石は適正な道具がないので出ず、統計も数えない */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void bareHandDropsOnlyHarvestableHalf(TestContext context) {
        placeDouble(context, POS, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        ServerPlayerEntity player = survivalPlayer(context, ItemStack.EMPTY);

        player.interactionManager.tryBreakBlock(context.getAbsolutePos(POS));

        context.expectBlock(Blocks.AIR, POS);
        expect(context, itemCount(context, Items.STONE_SLAB) == 0, "石のハーフは出ない", itemCount(context, Items.STONE_SLAB));
        expect(context, itemCount(context, Items.OAK_SLAB) == 1, "オークのハーフが1つ出る", itemCount(context, Items.OAK_SLAB));
        expect(context, mined(player, Blocks.STONE_SLAB) == 0, "石のハーフの統計は0", mined(player, Blocks.STONE_SLAB));
        expect(context, mined(player, Blocks.OAK_SLAB) == 1, "オークのハーフの統計が1", mined(player, Blocks.OAK_SLAB));
        context.complete();
    }

    /** 同じ素材のダブルハーフを丸ごと壊す → ハーフが2つ出て、道具の耐久値は1回の破壊として1だけ減る */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void fullBreakDropsBothAndCostsOnce(TestContext context) {
        placeDouble(context, POS, Blocks.STONE_SLAB, Blocks.STONE_SLAB);
        ServerPlayerEntity player = survivalPlayer(context, new ItemStack(Items.IRON_PICKAXE));

        player.interactionManager.tryBreakBlock(context.getAbsolutePos(POS));

        context.expectBlock(Blocks.AIR, POS);
        expect(context, itemCount(context, Items.STONE_SLAB) == 2, "石のハーフが2つ出る", itemCount(context, Items.STONE_SLAB));
        expect(context, mined(player, Blocks.STONE_SLAB) == 2, "石のハーフの統計が2", mined(player, Blocks.STONE_SLAB));
        expect(context, player.getMainHandStack().getDamage() == 1, "ピッケルの耐久値は1だけ減る", player.getMainHandStack().getDamage());
        context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void naturalDoubleBreakMatchesLegacyMiningAndLoot(TestContext ctx) {
        var slab = Blocks.STONE_SLAB;
        var full = slab.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE);
        var pos = ctx.getAbsolutePos(POS);
        var world = ctx.getWorld();
        var pick = new ItemStack(Items.IRON_PICKAXE);
        var player = survivalPlayer(ctx, pick);
        for (var tool : new ItemStack[]{ItemStack.EMPTY, pick}) {
            player.setStackInHand(Hand.MAIN_HAND, tool);
            for (boolean sneak : new boolean[]{true, false}) {
                player.setSneaking(sneak);
                placeDouble(ctx, POS, slab, slab);
                float old = ctx.getBlockState(POS).calcBlockBreakingDelta(player, world, pos);
                ctx.setBlockState(POS, full);
                ctx.assertTrue(full.calcBlockBreakingDelta(player, world, pos) == old, "適正・不適正道具の採掘時間");
            }
            player.interactionManager.tryBreakBlock(pos);
            ctx.expectBlock(Blocks.AIR, POS);
            int count = tool.isEmpty() ? 0 : 2;
            ctx.assertTrue(itemCount(ctx, Items.STONE_SLAB) == count && mined(player, slab) == count, "両側のドロップと統計");
        }
        ctx.assertTrue(pick.getDamage() == 1, "通常破壊の道具消耗は一回");
        ctx.complete();
    }

    /** クリエイティブで壊す → ドロップなし、道具の耐久値も減らない */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void creativeBreakDropsNothing(TestContext context) {
        placeDouble(context, POS, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
        player.setStackInHand(Hand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));

        player.interactionManager.tryBreakBlock(context.getAbsolutePos(POS));

        context.expectBlock(Blocks.AIR, POS);
        expect(context, itemCount(context, null) == 0, "何も出ない", itemCount(context, null));
        expect(context, player.getMainHandStack().getDamage() == 0, "耐久値は減らない", player.getMainHandStack().getDamage());
        context.complete();
    }

    /**
     * サバイバルのプレイヤーを接続する。{@code createMockCreativeServerPlayerInWorld} のプレイヤーは
     * ゲームモードを変えても {@code isCreative()} が常に true なので、同じ手順で上書きのないプレイヤーを作る。
     */
    static ServerPlayerEntity survivalPlayer(TestContext context, ItemStack tool) {
        ClientConnection connection = new ClientConnection(NetworkSide.SERVERBOUND);
        new EmbeddedChannel(connection);
        var player = connectPlayer(context, connection, "test-survival-player");
        player.changeGameMode(GameMode.SURVIVAL);
        context.assertTrue(!player.isCreative(), "サバイバルのプレイヤーを作れなかった");
        player.setStackInHand(Hand.MAIN_HAND, tool);
        return player;
    }

    private static int mined(ServerPlayerEntity player, Block block) {
        return player.getStatHandler().getStat(Stats.MINED, block);
    }

    /** {@code POS} のセルの周りに出たアイテムの数。{@code item} が null ならすべて */
    private static int itemCount(TestContext context, Item item) {
        Box box = new Box(context.getAbsolutePos(POS)).expand(0.5);
        return context.getWorld().getEntitiesByClass(ItemEntity.class, box, e -> item == null || e.getStack().isOf(item))
                .stream().mapToInt(e -> e.getStack().getCount()).sum();
    }

    private static void expect(TestContext context, boolean condition, String what, Object actual) {
        context.assertTrue(condition, what + "：実際=" + actual);
    }
}
