package com.forestotzka.yurufu.slabee.gametest;

import com.forestotzka.yurufu.slabee.component.ComponentLookup;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.block.Waterloggable;
import net.minecraft.block.enums.BlockFace;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.projectile.WindChargeEntity;
import net.minecraft.entity.projectile.WitherSkullEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.loot.context.LootContextParameterSet;
import net.minecraft.loot.context.LootContextParameters;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import net.minecraft.world.explosion.ExplosionBehavior;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.half;
import static com.forestotzka.yurufu.slabee.gametest.SlabeeTestUtil.pair;

public class ExplosionGameTests implements FabricGameTest {
    private static BlockPos pos(TestContext ctx) {
        return ctx.getAbsolutePos(new BlockPos(1, 8, 1));
    }

    private static Explosion blast(ServerWorld world, BlockPos pos, World.ExplosionSourceType type) {
        return world.createExplosion(null, null, null, Vec3d.ofCenter(pos), 4, false, type);
    }

    private static List<ItemStack> takeDrops(ServerWorld world, BlockPos pos) {
        return world.getEntitiesByClass(ItemEntity.class, new Box(pos), item -> true).stream().map(item -> {
            var stack = item.getStack().copy();
            item.discard();
            return stack;
        }).toList();
    }

    private static void checkDrops(TestContext ctx, BlockPos pos, Block... expected) {
        var drops = takeDrops(ctx.getWorld(), pos);
        var remaining = new ArrayList<>(Arrays.stream(expected).map(Block::asItem).toList());
        for (var stack : drops) {
            for (int i = 0; i < stack.getCount(); i++) {
                ctx.assertTrue(remaining.remove(stack.getItem()), "Unexpected drop " + stack);
            }
        }
        ctx.assertTrue(remaining.isEmpty(), "Missing drops " + remaining);
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void mixedPairsKeepAllSixOrientations(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        for (var side : Direction.values()) {
            var strong = half(Blocks.OBSIDIAN, side);
            var weak = half(Blocks.OAK_PLANKS, side.getOpposite());
            pair(world, pos, side, strong, weak);
            var explosion = blast(world, pos, World.ExplosionSourceType.TNT);
            ctx.assertTrue(world.getBlockState(pos) == strong && world.getBlockEntity(pos) == null, "Survivor " + side);
            ctx.assertTrue(!explosion.getAffectedBlocks().contains(pos), "Client must keep the single");
            checkDrops(ctx, pos, weak.getBlock());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void weakerHalfDeterminesShielding(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        for (var side : List.of(Direction.UP, Direction.WEST)) {
            for (var partner : List.of(Blocks.OBSIDIAN, Blocks.OAK_PLANKS)) {
                pair(world, pos, side, half(Blocks.OBSIDIAN, side), half(partner, side.getOpposite()));
                var before = ComponentLookup.resolve(world, pos).orElseThrow();
                world.setBlockState(pos.east(), Blocks.GLASS.getDefaultState());
                blast(world, pos, World.ExplosionSourceType.TNT);
                if (partner == Blocks.OBSIDIAN) {
                    ctx.assertTrue(ComponentLookup.resolve(world, pos).orElseThrow().equals(before), "Both obsidian halves survive");
                    ctx.assertTrue(world.getBlockState(pos.east()).isOf(Blocks.GLASS), "Obsidian shields glass");
                    checkDrops(ctx, pos);
                } else {
                    ctx.assertTrue(world.isAir(pos.east()), "Blast reaches glass through wood");
                    checkDrops(ctx, pos, half(partner, side.getOpposite()).getBlock());
                }
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void weakPairsDropBothExactlyOnce(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        for (var side : List.of(Direction.DOWN, Direction.NORTH)) {
            var first = half(Blocks.OAK_PLANKS, side);
            var second = half(Blocks.BIRCH_PLANKS, side.getOpposite());
            pair(world, pos, side, first, second);
            var explosion = blast(world, pos, World.ExplosionSourceType.TNT);
            ctx.assertTrue(world.isAir(pos) && explosion.getAffectedBlocks().contains(pos), "Whole cell destroyed");
            checkDrops(ctx, pos, first.getBlock(), second.getBlock());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void singleAndVanillaDoubleUseWholeBlockLoot(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        for (var type : List.of(SlabType.TOP, SlabType.DOUBLE)) {
            world.setBlockState(pos, Blocks.OAK_SLAB.getDefaultState().with(Properties.SLAB_TYPE, type));
            var explosion = blast(world, pos, World.ExplosionSourceType.TNT);
            ctx.assertTrue(world.isAir(pos) && explosion.getAffectedBlocks().contains(pos), "Whole oak slab block " + type);
            if (type == SlabType.DOUBLE) checkDrops(ctx, pos, Blocks.OAK_SLAB, Blocks.OAK_SLAB);
            else checkDrops(ctx, pos, Blocks.OAK_SLAB);
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void tntDropDecayMatchesSingleLoot(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var weak = half(Blocks.OAK_PLANKS, Direction.UP);
        var sequence = world.getOrCreateRandom(weak.getBlock().getLootTableKey().getValue());
        var rule = world.getGameRules().get(GameRules.TNT_EXPLOSION_DROP_DECAY);
        boolean previous = rule.get();
        boolean lost = false, kept = false;
        try {
            rule.set(true, world.getServer());
            for (int seed = 0; seed < 24; seed++) {
                pair(world, pos, Direction.UP, weak, half(Blocks.OBSIDIAN, Direction.DOWN));
                sequence.setSeed(seed);
                var loot = new LootContextParameterSet.Builder(world).add(LootContextParameters.ORIGIN, Vec3d.ofCenter(pos))
                        .add(LootContextParameters.TOOL, ItemStack.EMPTY).add(LootContextParameters.EXPLOSION_RADIUS, 4F);
                boolean survives = weak.getDroppedStacks(loot).stream().anyMatch(stack -> !stack.isEmpty());
                sequence.setSeed(seed);
                blast(world, pos, World.ExplosionSourceType.TNT);
                checkDrops(ctx, pos, survives ? new Block[]{weak.getBlock()} : new Block[]{});
                kept |= survives;
                lost |= !survives;
            }
            ctx.assertTrue(kept && lost, "Both decay outcomes");
        } finally {
            rule.set(previous, world.getServer());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void windAndDisabledMobGriefingPreservePair(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        pair(world, pos, Direction.UP, half(Blocks.DIRT, Direction.UP), half(Blocks.OAK_PLANKS, Direction.DOWN));
        var before = ComponentLookup.resolve(world, pos).orElseThrow();
        var rule = world.getGameRules().get(GameRules.DO_MOB_GRIEFING);
        boolean previous = rule.get();
        try {
            rule.set(false, world.getServer());
            blast(world, pos, World.ExplosionSourceType.MOB);
            ctx.assertTrue(ComponentLookup.resolve(world, pos).orElseThrow().equals(before), "mobGriefing=false");
        } finally {
            rule.set(previous, world.getServer());
        }
        world.setBlockState(pos.east().down(), Blocks.STONE.getDefaultState());
        world.setBlockState(pos.east(), Blocks.LEVER.getDefaultState().with(Properties.BLOCK_FACE, BlockFace.FLOOR));
        new WindChargeEntity(EntityType.WIND_CHARGE, world) {
            void burst() { createExplosion(Vec3d.ofCenter(pos.east())); }
        }.burst();
        ctx.assertTrue(world.getBlockState(pos.east()).get(Properties.POWERED), "Wind charge toggles lever");
        ctx.assertTrue(ComponentLookup.resolve(world, pos).orElseThrow().equals(before), "Wind charge preserves halves");
        checkDrops(ctx, pos);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void chargedSkullRespectsMaterialImmunity(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var skull = new WitherSkullEntity(EntityType.WITHER_SKULL, world);
        for (var material : List.of(Blocks.BEDROCK, Blocks.REINFORCED_DEEPSLATE, Blocks.OBSIDIAN)) {
            for (boolean charged : List.of(false, true)) {
                var strong = half(material, Direction.SOUTH);
                pair(world, pos, Direction.SOUTH, strong, half(Blocks.DIRT, Direction.NORTH));
                skull.setCharged(charged);
                world.createExplosion(skull, null, null, Vec3d.ofCenter(pos), 1, false, World.ExplosionSourceType.MOB);
                ctx.assertTrue(charged && material == Blocks.OBSIDIAN ? world.isAir(pos) : world.getBlockState(pos) == strong,
                        "Skull charged=" + charged + " against " + material);
                takeDrops(world, pos);
            }
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void underwaterBlastAndWaterFlowAfterPartialBreak(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var strong = half(Blocks.OBSIDIAN, Direction.WEST);
        pair(world, pos, Direction.WEST, strong, half(Blocks.DIRT, Direction.EAST));
        var before = ComponentLookup.resolve(world, pos).orElseThrow();
        world.setBlockState(pos.up(), Blocks.WATER.getDefaultState());
        blast(world, pos.up(), World.ExplosionSourceType.TNT);
        ctx.assertTrue(ComponentLookup.resolve(world, pos).orElseThrow().equals(before), "Water absorbs blast at source");
        world.createExplosion(null, null, null, Vec3d.ofCenter(pos), 4, true, World.ExplosionSourceType.TNT);
        ctx.assertTrue(world.getBlockState(pos) == strong, "Fire leaves dry survivor in place");
        var control = pos.east(3);
        world.setBlockState(control, strong);
        world.setBlockState(control.up(), Blocks.WATER.getDefaultState());
        ctx.runAtTick(20, () -> {
            ctx.assertTrue(world.getBlockState(pos) == world.getBlockState(control), "Flow matches a dry single");
            var block = (Waterloggable) strong.getBlock();
            if (!world.getBlockState(control).get(Properties.WATERLOGGED)) {
                ctx.assertTrue(block.tryFillWithFluid(world, pos, strong, Fluids.WATER.getStill(false)), "Accepts source water");
            }
            ctx.assertTrue(world.getBlockState(pos) == strong.with(Properties.WATERLOGGED, true), "Waterlogged single");
            ctx.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void customBehaviorCanProtectHalfOrContainer(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var first = half(Blocks.OAK_PLANKS, Direction.UP);
        var second = half(Blocks.BIRCH_PLANKS, Direction.DOWN);
        for (boolean protectCell : List.of(true, false)) {
            pair(world, pos, Direction.UP, first, second);
            var outer = world.getBlockState(pos);
            var behavior = new ExplosionBehavior() {
                @Override
                public boolean canDestroyBlock(Explosion explosion, BlockView view, BlockPos at, BlockState state, float power) {
                    return state != first && !(state == outer && protectCell);
                }
            };
            world.createExplosion(null, null, behavior, Vec3d.ofCenter(pos), 4, false, World.ExplosionSourceType.TNT);
            ctx.assertTrue(world.getBlockState(pos) == (protectCell ? outer : first), "Custom destruction veto");
            checkDrops(ctx, pos, protectCell ? new Block[]{} : new Block[]{second.getBlock()});
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void reactiveForeignHalfPrimesOnce(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var obsidian = half(Blocks.OBSIDIAN, Direction.DOWN);
        world.setBlockState(pos, obsidian);
        SlabeeTestUtil.placeItemOn(ctx, ForeignSlabs.REACTIVE, new BlockPos(1, 8, 1), Direction.UP, new Vec3d(.5, .5, .5));
        ctx.assertTrue(ComponentLookup.resolve(world, pos).orElseThrow().isDouble(), "Tagged foreign slab stacks");
        blast(world, pos, World.ExplosionSourceType.TNT);
        ctx.assertTrue(world.getBlockState(pos) == obsidian, "Priming preserves obsidian");
        var primed = world.getEntitiesByClass(TntEntity.class, new Box(pos), entity -> true);
        ctx.assertTrue(primed.size() == 1, "Exactly one primed TNT");
        primed.getFirst().discard();
        checkDrops(ctx, pos);
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void anchorBlastKeepsObsidian(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var strong = half(Blocks.OBSIDIAN, Direction.NORTH);
        pair(world, pos, Direction.NORTH, strong, half(Blocks.OAK_PLANKS, Direction.SOUTH));
        var anchor = new BlockPos(1, 8, 2);
        ctx.setBlockState(anchor, Blocks.RESPAWN_ANCHOR.getDefaultState().with(RespawnAnchorBlock.CHARGES, 1));
        ctx.useBlock(anchor);
        ctx.assertTrue(!ctx.getBlockState(anchor).isOf(Blocks.RESPAWN_ANCHOR), "Charged anchor exploded");
        ctx.assertTrue(world.getBlockState(pos) == strong, "Anchor blast leaves obsidian");
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void removalNotifiesSupportAndRejectsStaleHit(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var strong = half(Blocks.OBSIDIAN, Direction.DOWN);
        var weak = half(Blocks.OAK_PLANKS, Direction.UP);
        for (boolean replace : List.of(false, true)) {
            pair(world, pos, Direction.DOWN, strong, weak);
            world.setBlockState(pos.up(), Blocks.TORCH.getDefaultState());
            var explosion = new Explosion(world, null, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 4, false,
                    Explosion.DestructionType.DESTROY);
            explosion.collectBlocksAndDamageEntities();
            // Exclude the torch from the blast so only a neighbor update can detach it.
            explosion.getAffectedBlocks().removeIf(at -> !at.equals(pos));
            if (replace) world.setBlockState(pos, Blocks.BEDROCK.getDefaultState());
            explosion.affectWorld(false);
            ctx.assertTrue(world.getBlockState(pos) == (replace ? Blocks.BEDROCK.getDefaultState() : strong), "Current cell");
            ctx.assertTrue(world.getBlockState(pos.up()).isOf(replace ? Blocks.TORCH : Blocks.AIR), "Torch support");
            if (replace) checkDrops(ctx, pos);
            else checkDrops(ctx, pos, weak.getBlock());
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void customResistanceAppliesToHalvesAndWholeCell(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var first = half(Blocks.OAK_PLANKS, Direction.UP);
        var second = half(Blocks.BIRCH_PLANKS, Direction.DOWN);
        for (boolean protectCell : List.of(true, false)) {
            pair(world, pos, Direction.UP, first, second);
            var outer = world.getBlockState(pos);
            var protectedState = protectCell ? outer : first;
            var behavior = new ExplosionBehavior() {
                @Override
                public Optional<Float> getBlastResistance(Explosion explosion, BlockView view, BlockPos at,
                                                         BlockState state, FluidState fluid) {
                    if (state == protectedState) return Optional.of(1200F);
                    return super.getBlastResistance(explosion, view, at, state, fluid);
                }
            };
            world.createExplosion(null, null, behavior, Vec3d.ofCenter(pos), 4, false, World.ExplosionSourceType.TNT);
            ctx.assertTrue(world.getBlockState(pos) == protectedState, "Custom resistance");
        }
        ctx.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void primedTntAndWitherBlastSplitPairs(TestContext ctx) {
        var world = ctx.getWorld();
        var pos = pos(ctx);
        var strong = half(Blocks.OBSIDIAN, Direction.EAST);
        var weak = half(Blocks.OAK_PLANKS, Direction.WEST);
        pair(world, pos, Direction.EAST, strong, weak);
        var tnt = new TntEntity(world, pos.getX() + .5, pos.getY(), pos.getZ() + .5, null);
        tnt.setFuse(1);
        world.spawnEntity(tnt);
        tnt.tick();
        ctx.assertTrue(tnt.isRemoved() && world.getBlockState(pos) == strong, "Ignited TNT exploded");
        checkDrops(ctx, pos, weak.getBlock());
        pair(world, pos, Direction.EAST, strong, weak);
        var wither = EntityType.WITHER.create(world);
        world.createExplosion(wither, null, null, Vec3d.ofCenter(pos), 7, false, World.ExplosionSourceType.MOB);
        ctx.assertTrue(world.getBlockState(pos) == strong, "Wither spawn blast");
        ctx.complete();
    }
}
