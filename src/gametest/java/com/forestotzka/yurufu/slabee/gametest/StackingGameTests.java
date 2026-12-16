package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.block.AbstractDoubleSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.DoubleVerticalSlabBlockEntity;
import com.forestotzka.yurufu.slabee.block.ModBlocks;
import com.forestotzka.yurufu.slabee.block.VerticalSlabBlock;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.NoteBlock;
import net.minecraft.block.ObserverBlock;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.enums.SlabType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BlockStateComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.explosion.ExplosionBehavior;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.*;

/**
 * 異種ハーフの重ね置きと保存の回帰テスト。
 * 「今の動き」を記録するためのテストで、仕様の良し悪しは判断していない。
 */
public class StackingGameTests implements FabricGameTest {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void allVanillaMaterialsStackInTheirExpectedFormat(TestContext ctx) {
        var abs = ctx.getAbsolutePos(POS);
        int movable = 0, copper = 0;
        for (Block slab : Registries.BLOCK) {
            var id = Registries.BLOCK.getId(slab);
            if (!id.getNamespace().equals("minecraft") || !(slab instanceof SlabBlock)) continue;
            ctx.setBlockState(POS, slab);
            placeItemOn(ctx, slab, POS, Direction.UP, new Vec3d(.5, .5, .5));
            if (id.getPath().contains("copper")) {
                expectHalves(ctx, expectDouble(ctx, POS, ModBlocks.DOUBLE_SLAB_BLOCK), slab, slab);
                copper++;
            } else {
                expectState(ctx, POS, slab.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE));
                ctx.assertTrue(ctx.getWorld().getBlockEntity(abs) == null && !ctx.getBlockState(POS).isIn(BlockTags.ENDERMAN_HOLDABLE),
                        "BE と持ち去り " + id);
                movable++;
            }
        }
        ctx.assertTrue(movable == 52 && copper == 8, "1.21.1 の対象 " + movable + "/" + copper);
        for (Block slab : new Block[]{ModBlocks.GLASS_SLAB, ForeignSlabs.HORIZONTAL}) {
            var lower = slab.getDefaultState();
            if (slab == ForeignSlabs.HORIZONTAL) lower = lower.cycle(Properties.PERSISTENT);
            ctx.setBlockState(POS, lower);
            placeItemOn(ctx, slab, POS, Direction.UP, new Vec3d(.5, .5, .5));
            var pair = expectDouble(ctx, POS, ModBlocks.DOUBLE_SLAB_BLOCK);
            expectHalves(ctx, pair, slab, slab);
            if (slab == ForeignSlabs.HORIZONTAL) ctx.assertTrue(pair.getNegativeSlabState().get(Properties.PERSISTENT)
                    != pair.getPositiveSlabState().get(Properties.PERSISTENT), "別々の固有状態");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stackConsumesOneOnlyAfterCollisionCheck(TestContext ctx) {
        var player = ctx.createMockPlayer(GameMode.SURVIVAL);
        var pos = ctx.getAbsolutePos(POS);
        var stack = new ItemStack(Blocks.STONE_SLAB, 3);
        stack.set(DataComponentTypes.BLOCK_STATE, BlockStateComponent.DEFAULT.with(SlabBlock.TYPE, SlabType.BOTTOM)
                .with(SlabBlock.WATERLOGGED, true));
        player.setStackInHand(Hand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false);
        var click = new ItemUsageContext(player, Hand.MAIN_HAND, hit);
        var wet = Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.WATERLOGGED, true);
        ctx.setBlockState(POS, wet);
        var blocker = ctx.spawnEntity(EntityType.ARMOR_STAND, Vec3d.of(POS).add(.5, .5, .5));
        ctx.assertTrue(!stack.useOnBlock(click).isAccepted() && stack.getCount() == 3, "衝突時は消費しない");
        expectState(ctx, POS, wet);
        blocker.discard();
        ctx.assertTrue(stack.useOnBlock(click).isAccepted() && stack.getCount() == 2, "一枚消費");
        expectState(ctx, POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE));
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void sameMaterialLegacyPairLoadsAndRestacks(TestContext ctx) {
        placeDouble(ctx, POS, Blocks.OAK_SLAB, Blocks.OAK_SLAB);
        var legacy = expectDouble(ctx, POS, ModBlocks.DOUBLE_SLAB_BLOCK);
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var nbt = legacy.createNbtWithIdentifyingData(world.getRegistryManager());
        ctx.setBlockState(POS, Blocks.AIR);
        ctx.setBlockState(POS, ModBlocks.DOUBLE_SLAB_BLOCK);
        var loaded = expectDouble(ctx, POS, ModBlocks.DOUBLE_SLAB_BLOCK);
        loaded.read(nbt, world.getRegistryManager());
        ctx.createTimedTaskRunner().createAndAdd(() -> {
            ctx.assertTrue(!loaded.hasPendingRead(), "読み込みの確定");
            expectHalves(ctx, expectDouble(ctx, POS, ModBlocks.DOUBLE_SLAB_BLOCK), Blocks.OAK_SLAB, Blocks.OAK_SLAB);
        }).createAndAddReported(() -> {
            var player = ctx.createMockCreativeServerPlayerInWorld();
            player.setSneaking(true);
            HalfBreakGameTests.aimAt(player, Vec3d.ofCenter(pos).add(0, 2, 0), Vec3d.ofCenter(pos));
            player.interactionManager.tryBreakBlock(pos);
            expectState(ctx, POS, Blocks.OAK_SLAB.getDefaultState());
            player.setPosition(Vec3d.ofCenter(pos).add(0, 3, 0));
            placeItemOn(ctx, Blocks.OAK_SLAB, POS, Direction.UP, new Vec3d(.5, .5, .5));
            expectState(ctx, POS, Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE));
        }).completeIfSuccessful();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void noteSupportAndExplosionMatchLegacyPairs(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var blast = new ExplosionBehavior();
        for (var slab : new Block[]{Blocks.OAK_SLAB, Blocks.STONE_SLAB, Blocks.SANDSTONE_SLAB}) {
            placeDouble(ctx, POS, slab, slab);
            var legacy = ctx.getBlockState(POS);
            var resistance = blast.getBlastResistance(null, world, pos, legacy, legacy.getFluidState());
            var note = Blocks.NOTE_BLOCK.getDefaultState();
            world.setBlockState(pos.up(), note);
            var instrument = note.getStateForNeighborUpdate(Direction.DOWN, legacy, world, pos.up(), pos).get(NoteBlock.INSTRUMENT);
            var full = slab.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE);
            ctx.setBlockState(POS, full);
            ctx.assertTrue(world.getBlockState(pos.up()).get(NoteBlock.INSTRUMENT) == instrument
                    && blast.getBlastResistance(null, world, pos, full, full.getFluidState()).equals(resistance),
                    "音符と爆発耐性 " + slab);
            for (var cover : new Block[]{Blocks.STONE_PRESSURE_PLATE, Blocks.SNOW, Blocks.OAK_SAPLING}) {
                boolean supported = cover.getDefaultState().canPlaceAt(world, pos.up());
                placeDouble(ctx, POS, slab, slab);
                ctx.assertTrue(supported == cover.getDefaultState().canPlaceAt(world, pos.up()), "上面支持 " + cover);
                ctx.setBlockState(POS, full);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void observerDetectsStackingAndHalfRemoval(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = ctx.getAbsolutePos(POS);
        var observer = pos.west();
        world.setBlockState(pos, Blocks.STONE_SLAB.getDefaultState());
        world.setBlockState(observer, Blocks.OBSERVER.getDefaultState().with(ObserverBlock.FACING, Direction.EAST));
        ctx.createTimedTaskRunner().expectMinDurationAndRun(5, () -> {
            placeItemOn(ctx, Blocks.STONE_SLAB, POS, Direction.UP, new Vec3d(.5, .5, .5));
        }).createAndAdd(() -> ctx.assertTrue(world.getBlockState(observer).get(ObserverBlock.POWERED), "重ねた時のパルス"))
          .createAndAdd(() -> ctx.assertTrue(!world.getBlockState(observer).get(ObserverBlock.POWERED), "パルス終了"))
          .createAndAddReported(() -> {
              var player = ctx.createMockCreativeServerPlayerInWorld();
              player.setSneaking(true);
              HalfBreakGameTests.aimAt(player, Vec3d.ofCenter(pos).add(0, 2, 0), Vec3d.ofCenter(pos));
              player.interactionManager.tryBreakBlock(pos);
              expectState(ctx, POS, Blocks.STONE_SLAB.getDefaultState());
          }).createAndAdd(() -> ctx.assertTrue(world.getBlockState(observer).get(ObserverBlock.POWERED), "片側破壊のパルス"))
          .completeIfSuccessful();
    }

    /** 下付きの石ハーフの上面をクリックしてオークのハーフを置く → 上=オーク、下=石 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stackOnBottomSlab(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        placeItemOn(context, Blocks.OAK_SLAB, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));

        AbstractDoubleSlabBlockEntity entity = expectDouble(context, POS, ModBlocks.DOUBLE_SLAB_BLOCK);
        expectHalves(context, entity, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        context.complete();
    }

    /** 上付きの石ハーフの下面をクリックしてオークのハーフを置く → 上=石、下=オーク */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stackUnderTopSlab(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.TOP));
        placeItemOn(context, Blocks.OAK_SLAB, POS, Direction.DOWN, new Vec3d(0.5, 0.5, 0.5));

        AbstractDoubleSlabBlockEntity entity = expectDouble(context, POS, ModBlocks.DOUBLE_SLAB_BLOCK);
        expectHalves(context, entity, Blocks.STONE_SLAB, Blocks.OAK_SLAB);
        context.complete();
    }

    /** Slabeeが追加したハーフ（ガラス）を石ハーフに重ねる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stackModSlabOnVanillaSlab(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        placeItemOn(context, ModBlocks.GLASS_SLAB, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));

        AbstractDoubleSlabBlockEntity entity = expectDouble(context, POS, ModBlocks.DOUBLE_SLAB_BLOCK);
        expectHalves(context, entity, ModBlocks.GLASS_SLAB, Blocks.STONE_SLAB);
        context.complete();
    }

    /** 東向きの石の縦ハーフの西面をクリックしてオークの縦ハーフを置く → X軸、東(positive)=石、西(negative)=オーク */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stackVerticalSlabsOnXAxis(TestContext context) {
        context.setBlockState(POS, ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.EAST));
        placeItemOn(context, ModBlocks.OAK_VERTICAL_SLAB, POS, Direction.WEST, new Vec3d(0.5, 0.5, 0.5));

        AbstractDoubleSlabBlockEntity entity = expectDouble(context, POS, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK);
        expectHalves(context, entity, ModBlocks.STONE_VERTICAL_SLAB, ModBlocks.OAK_VERTICAL_SLAB);
        context.assertTrue(((DoubleVerticalSlabBlockEntity) entity).isX(), "X軸のはず");
        context.complete();
    }

    /** 北向きの石の縦ハーフの南面をクリックしてオークの縦ハーフを置く → Z軸、南(positive)=オーク、北(negative)=石 */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void stackVerticalSlabsOnZAxis(TestContext context) {
        context.setBlockState(POS, ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.NORTH));
        placeItemOn(context, ModBlocks.OAK_VERTICAL_SLAB, POS, Direction.SOUTH, new Vec3d(0.5, 0.5, 0.5));

        AbstractDoubleSlabBlockEntity entity = expectDouble(context, POS, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK);
        expectHalves(context, entity, ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB);
        context.assertTrue(!((DoubleVerticalSlabBlockEntity) entity).isX(), "Z軸のはず");
        context.complete();
    }

    /** ダブルハーフの中身が、保存（NBT）→読み込みで変わらない */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void doubleSlabSurvivesNbtRoundTrip(TestContext context) {
        context.setBlockState(POS, Blocks.STONE_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        placeItemOn(context, Blocks.OAK_SLAB, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));
        AbstractDoubleSlabBlockEntity original = expectDouble(context, POS, ModBlocks.DOUBLE_SLAB_BLOCK);

        RegistryWrapper.WrapperLookup registries = context.getWorld().getRegistryManager();
        NbtCompound nbt = original.createNbtWithIdentifyingData(registries);
        BlockState state = context.getBlockState(POS);
        BlockEntity copy = BlockEntity.createFromNbt(context.getAbsolutePos(POS), state, nbt, registries);

        if (!(copy instanceof AbstractDoubleSlabBlockEntity restored)) {
            throw new GameTestException("NBTから復元できなかった: " + nbt);
        }
        expectHalves(context, restored, Blocks.OAK_SLAB, Blocks.STONE_SLAB);
        context.complete();
    }

    /** 縦のダブルハーフも、保存→読み込みで軸と中身が変わらない */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void doubleVerticalSlabSurvivesNbtRoundTrip(TestContext context) {
        context.setBlockState(POS, ModBlocks.STONE_VERTICAL_SLAB.getDefaultState().with(VerticalSlabBlock.FACING, Direction.NORTH));
        placeItemOn(context, ModBlocks.OAK_VERTICAL_SLAB, POS, Direction.SOUTH, new Vec3d(0.5, 0.5, 0.5));
        AbstractDoubleSlabBlockEntity original = expectDouble(context, POS, ModBlocks.DOUBLE_VERTICAL_SLAB_BLOCK);

        RegistryWrapper.WrapperLookup registries = context.getWorld().getRegistryManager();
        NbtCompound nbt = original.createNbtWithIdentifyingData(registries);
        BlockEntity copy = BlockEntity.createFromNbt(context.getAbsolutePos(POS), context.getBlockState(POS), nbt, registries);

        if (!(copy instanceof DoubleVerticalSlabBlockEntity restored)) {
            throw new GameTestException("NBTから復元できなかった: " + nbt);
        }
        expectHalves(context, restored, ModBlocks.OAK_VERTICAL_SLAB, ModBlocks.STONE_VERTICAL_SLAB);
        context.assertTrue(!restored.isX(), "Z軸のはず");
        context.complete();
    }

    /** タグのないハーフに別のハーフを使っても、元のハーフは消えず、隣のセルに置かれる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void untaggedSlabIsNotReplaced(TestContext context) {
        BlockState untagged = ForeignSlabs.UNTAGGED.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
        context.setBlockState(POS, untagged);

        placeItemOn(context, Blocks.OAK_SLAB, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));

        expectState(context, POS, untagged);
        expectState(context, POS.up(), Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));
        context.complete();
    }

    /** 隣のブロックの側面から、タグのないハーフのセルに置こうとしても、元のハーフは消えない */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void untaggedSlabIsNotReplacedFromNeighbor(TestContext context) {
        BlockState untagged = ForeignSlabs.UNTAGGED.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
        context.setBlockState(POS, untagged);
        context.setBlockState(POS.west(), Blocks.STONE);

        placeItemOn(context, Blocks.OAK_SLAB, POS.west(), Direction.EAST, new Vec3d(1.0, 0.75, 0.5));

        expectState(context, POS, untagged);
        context.complete();
    }

    /** タグのないハーフを、タグのあるハーフに重ねることもできない */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void untaggedSlabDoesNotStackOnTagged(TestContext context) {
        BlockState oak = Blocks.OAK_SLAB.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM);
        context.setBlockState(POS, oak);

        placeItemOn(context, ForeignSlabs.UNTAGGED, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));

        expectState(context, POS, oak);
        context.expectBlock(ForeignSlabs.UNTAGGED, POS.up());
        context.complete();
    }

    /** タグのないハーフどうしは、Slabee がないときと同じように、そのブロック自身のダブルになる */
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void untaggedSlabDoublesLikeVanilla(TestContext context) {
        context.setBlockState(POS, ForeignSlabs.UNTAGGED.getDefaultState().with(SlabBlock.TYPE, SlabType.BOTTOM));

        placeItemOn(context, ForeignSlabs.UNTAGGED, POS, Direction.UP, new Vec3d(0.5, 0.5, 0.5));

        expectState(context, POS, ForeignSlabs.UNTAGGED.getDefaultState().with(SlabBlock.TYPE, SlabType.DOUBLE));
        context.complete();
    }
}
