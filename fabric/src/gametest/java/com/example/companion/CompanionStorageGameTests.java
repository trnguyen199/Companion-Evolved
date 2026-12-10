package com.example.companion;

import com.example.companion.entity.*;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;

public final class CompanionStorageGameTests implements FabricGameTest {
    @GameTest(templateName = EMPTY_STRUCTURE)
    public void receiptsSurviveReloadAndForeignItemsRequireExactPermission(TestContext context) {
        BlockPos base = new BlockPos(12100, 160, 12100);
        ServerWorld world = context.getWorld();
        floor(world, base, 6);
        PlayerEntity owner = owner(context, base);
        CompanionEntity npc = npc(world, base, owner);
        BlockPos chestPos = chest(world, base.east(2));
        Inventory chest = npc.getInventoryAt(chestPos);
        chest.setStack(0, new ItemStack(Items.OAK_LOG, 20));
        chest.setStack(1, new ItemStack(Items.DIAMOND, 5));
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 6));
        context.assertEquals(npc.storage().deposit(chestPos), 6, "Deposit only actual pack quantities");
        NbtCompound saved = new NbtCompound();
        npc.writeCustomDataToNbt(saved);
        CompanionEntity loaded = ModEntities.COMPANION.create(world);
        loaded.setPosition(base.toBottomCenterPos());
        loaded.readCustomDataFromNbt(saved);
        loaded.setOwner(owner);
        context.assertEquals(loaded.storage().ownedCount(chestPos, new ItemStack(Items.OAK_LOG)), 6,
                "The exact deposit receipt must survive a save/reload");
        context.assertEquals(loaded.storage().withdraw(chestPos, stack -> stack.isOf(Items.OAK_LOG), 10), 6,
                "Only six own logs may be taken without asking");
        context.assertEquals(count(chest, Items.OAK_LOG), 20, "All twenty player logs stay in the chest");
        context.assertEquals(loaded.storage().withdraw(chestPos, stack -> stack.isOf(Items.OAK_LOG), 4), 0,
                "Foreign logs may not be taken before approval");
        CompanionRequest question = loaded.getPendingRequest();
        context.assertTrue(question != null && question.item() == Items.OAK_LOG && question.amount() == 4,
                "Permission must name the item and exact missing amount");
        context.assertTrue(loaded.answerRequest(question.id(), 0), "The owner can approve that request");
        context.assertEquals(loaded.storage().withdraw(chestPos, stack -> stack.isOf(Items.OAK_LOG), 100), 4,
                "An approval for four logs cannot authorize the whole chest");
        loaded.recordGathered(new ItemStack(Items.DIAMOND));
        context.assertEquals(loaded.storage().withdraw(chestPos, stack -> stack.isOf(Items.DIAMOND), 3), 0,
                "Having gathered diamonds elsewhere never grants access to player diamonds");
        CompanionRequest diamonds = loaded.getPendingRequest();
        context.assertTrue(diamonds != null && diamonds.item() == Items.DIAMOND,
                "A different item needs its own request");
        loaded.answerRequest(diamonds.id(), 1);
        context.assertEquals(loaded.storage().withdraw(chestPos, stack -> stack.isOf(Items.DIAMOND), 3), 0,
                "Denying permission must leave the diamonds alone");
        context.assertEquals(count(chest, Items.DIAMOND), 5, "Denied items are unchanged");
        npc.discard(); owner.discard(); loaded.discard(); context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void externalRemovalShrinksCreditsAndFullChestDoesNotDuplicateItems(TestContext context) {
        BlockPos base = new BlockPos(12200, 160, 12200);
        ServerWorld world = context.getWorld();
        floor(world, base, 6);
        PlayerEntity owner = owner(context, base);
        CompanionEntity npc = npc(world, base, owner);
        BlockPos pos = chest(world, base.east(2));
        Inventory chest = npc.getInventoryAt(pos);
        for (int i = 0; i < chest.size(); i++) { chest.setStack(i, new ItemStack(Items.COBBLESTONE, 64)); }
        chest.setStack(0, new ItemStack(Items.OAK_LOG, 60));
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 10));
        context.assertEquals(npc.storage().deposit(pos), 4, "Only the four free spaces may be used");
        context.assertEquals(count(npc.getCompanionInventory(), Items.OAK_LOG), 6,
                "Unstored items must remain in the NPC pack");
        context.assertEquals(npc.storage().ownedCount(pos, new ItemStack(Items.OAK_LOG)), 4,
                "Credit covers only successfully inserted items");
        chest.removeStack(0, 10);
        context.assertEquals(npc.storage().ownedCount(pos, new ItemStack(Items.OAK_LOG)), 0,
                "Outside removals must consume NPC credit before touching the player's reserve");
        context.assertEquals(npc.storage().withdraw(pos, stack -> stack.isOf(Items.OAK_LOG), 4), 0,
                "The remaining player logs require approval");
        context.assertEquals(count(chest, Items.OAK_LOG) + count(npc.getCompanionInventory(), Items.OAK_LOG), 60,
                "No items may be duplicated or lost by a partial deposit");
        npc.discard(); owner.discard(); context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE)
    public void doubleChestUsesOneReceiptForBothHalves(TestContext context) {
        BlockPos base = new BlockPos(12300, 160, 12300);
        ServerWorld world = context.getWorld();
        floor(world, base, 8);
        PlayerEntity owner = owner(context, base);
        CompanionEntity npc = npc(world, base.east(), owner);
        var left = Blocks.CHEST.getDefaultState().with(ChestBlock.FACING, Direction.NORTH)
                .with(ChestBlock.CHEST_TYPE, ChestType.LEFT);
        BlockPos a = base.east(2);
        BlockPos b = a.offset(ChestBlock.getFacing(left));
        world.setBlockState(a, left, Block.NOTIFY_ALL);
        world.setBlockState(b, left.with(ChestBlock.CHEST_TYPE, ChestType.RIGHT), Block.NOTIFY_ALL);
        // Restore the pair after neighbour updates during the first placement.
        world.setBlockState(a, left, Block.NOTIFY_ALL);
        Inventory chest = npc.getInventoryAt(a);
        context.assertEquals(chest.size(), 54, "Both chest halves form one inventory");
        chest.setStack(0, new ItemStack(Items.OAK_LOG, 20));
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 6));
        npc.storage().deposit(a);
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 6));
        npc.storage().deposit(b);
        context.assertEquals(npc.storage().ownedCount(a, new ItemStack(Items.OAK_LOG)), 12,
                "Deposits through either half must share one credit");
        context.assertEquals(npc.storage().withdraw(b, stack -> stack.isOf(Items.OAK_LOG), 12), 12,
                "Both receipts can be withdrawn through either half");
        context.assertEquals(count(chest, Items.OAK_LOG), 20, "Player stock remains protected");
        npc.discard(); owner.discard(); context.complete();
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 350)
    public void depositCommandSelectsNearestToPlayerEachTimeAndWalksThere(TestContext context) {
        BlockPos base = new BlockPos(12400, 160, 12400);
        ServerWorld world = context.getWorld();
        floor(world, base, 18);
        PlayerEntity owner = owner(context, base.west(5));
        CompanionEntity npc = npc(world, base.east(8), owner);
        BlockPos nearOwner = chest(world, base.west(4));
        BlockPos nearNpc = chest(world, base.east(10));
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 9));
        npc.addToInventory(new ItemStack(Items.RAW_IRON, 7));
        context.assertTrue(npc.storage().orderDeposit(owner), "A deposit order should find the player's chest");
        context.assertEquals(npc.storage().depositTarget(), nearOwner,
                "The first target must be nearest the player, even when NPC stands by another chest");
        owner.setPosition(base.east(9).toBottomCenterPos());
        context.assertTrue(npc.storage().orderDeposit(owner), "A second order must re-evaluate player position");
        context.assertEquals(npc.storage().depositTarget(), nearNpc,
                "The second command must select the newly nearest chest");
        context.waitAndRun(200, () -> {
            context.assertEquals(count(npc.getInventoryAt(nearNpc), Items.OAK_LOG), 9, "Logs must reach the selected chest");
            context.assertEquals(count(npc.getInventoryAt(nearNpc), Items.RAW_IRON), 7, "Ore must also be stored");
            context.assertEquals(count(npc.getInventoryAt(nearOwner), Items.OAK_LOG), 0, "No stale target may receive items");
            context.assertEquals(npc.getTask(), CompanionTask.NONE, "The deposit task must finish");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 350)
    public void missingToolRestocksFromRememberedDepositsWithoutAsking(TestContext context) {
        BlockPos base = new BlockPos(12500, 160, 12500);
        ServerWorld world = context.getWorld();
        floor(world, base, 10);
        PlayerEntity owner = owner(context, base.west(3));
        CompanionEntity npc = npc(world, base, owner);
        BlockPos pos = chest(world, base.east(2));
        npc.addToInventory(new ItemStack(Items.OAK_LOG, 8));
        npc.storage().deposit(pos);
        npc.setMode(CompanionMode.WOODCUT);
        context.waitAndRun(230, () -> {
            context.assertTrue(npc.getToolTier(ToolKind.AXE) >= 0,
                    "Missing axe materials must be retrieved from the remembered chest and crafted");
            context.assertTrue(count(npc.getInventoryAt(pos), Items.OAK_LOG) < 8,
                    "Restocking must really remove deposited items from the chest");
            context.assertTrue(!npc.hasPendingRequest(), "Own deposited materials do not require approval");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 300)
    public void minerFindsVisibleVeinButDoesNotSeeThroughStone(TestContext context) {
        BlockPos base = new BlockPos(12600, 160, 12600);
        ServerWorld world = context.getWorld();
        floor(world, base, 12);
        PlayerEntity owner = owner(context, base.west(5));
        CompanionEntity npc = npc(world, base, owner);
        BlockPos hidden = base.east(5);
        for (BlockPos pos : BlockPos.iterate(hidden.add(-1, -1, -1), hidden.add(1, 1, 1))) {
            world.setBlockState(pos, Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        }
        world.setBlockState(hidden, Blocks.IRON_ORE.getDefaultState(), Block.NOTIFY_ALL);
        BlockPos visible = base.west(2);
        BlockPos diagonal = visible.add(-1, 1, 1);
        world.setBlockState(visible, Blocks.IRON_ORE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(diagonal, Blocks.IRON_ORE.getDefaultState(), Block.NOTIFY_ALL);
        context.assertTrue(npc.canSeeWorkBlock(visible), "Exposed ore is visible");
        context.assertFalse(npc.canSeeWorkBlock(hidden), "A stone shell must occlude buried ore");
        npc.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        npc.setMode(CompanionMode.MINE_IRON);
        context.waitAndRun(160, () -> {
            context.assertTrue(world.getBlockState(visible).isAir() && world.getBlockState(diagonal).isAir(),
                    "The exposed vein, including a diagonal connected ore, must be completed");
            context.assertTrue(world.getBlockState(hidden).isOf(Blocks.IRON_ORE),
                    "Buried ore with no visible seed must not be harvested through its shell");
            context.assertTrue(count(npc.getCompanionInventory(), Items.RAW_IRON) >= 2,
                    "Vein drops must be collected");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    @GameTest(templateName = EMPTY_STRUCTURE, tickLimit = 260)
    public void blockedMinerBreaksForwardObstacleAfterFiveSeconds(TestContext context) {
        BlockPos base = new BlockPos(12700, 160, 12700);
        ServerWorld world = context.getWorld();
        floor(world, base, 8);
        for (BlockPos pos : BlockPos.iterate(base.add(-8, -3, -8), base.add(8, -1, 8))) {
            world.setBlockState(pos, Blocks.BEDROCK.getDefaultState(), Block.NOTIFY_ALL);
        }
        for (Direction direction : new Direction[]{Direction.NORTH, Direction.WEST, Direction.EAST}) {
            world.setBlockState(base.offset(direction), Blocks.BEDROCK.getDefaultState(), Block.NOTIFY_ALL);
            world.setBlockState(base.offset(direction).up(), Blocks.BEDROCK.getDefaultState(), Block.NOTIFY_ALL);
        }
        world.setBlockState(base.up(2), Blocks.BEDROCK.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(base.south(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        world.setBlockState(base.south().up(), Blocks.STONE.getDefaultState(), Block.NOTIFY_ALL);
        PlayerEntity owner = owner(context, base.west(4));
        CompanionEntity npc = npc(world, base, owner);
        npc.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
        npc.setMode(CompanionMode.MINE_STONE);
        context.waitAndRun(180, () -> {
            context.assertTrue(world.getBlockState(base.south().up()).isAir(),
                    "After 100 idle ticks the miner must start breaking the safe forward obstruction");
            context.assertTrue(world.getBlockState(base.down()).isOf(Blocks.BEDROCK),
                    "Recovery must preserve the floor and unbreakable blocks");
            context.assertTrue(count(npc.getCompanionInventory(), Items.COBBLESTONE) > 0,
                    "Recovery breaks must use the tool and collect real drops");
            npc.discard(); owner.discard(); context.complete();
        });
    }

    private static void floor(ServerWorld world, BlockPos base, int radius) {
        for (int x = (base.getX() - radius - 2) >> 4; x <= (base.getX() + radius + 2) >> 4; x++) {
            for (int z = (base.getZ() - radius - 2) >> 4; z <= (base.getZ() + radius + 2) >> 4; z++) {
                world.getChunk(x, z);
                world.setChunkForced(x, z, true);
            }
        }
        for (BlockPos pos : BlockPos.iterate(base.add(-radius, -1, -radius), base.add(radius, 4, radius))) {
            world.setBlockState(pos, pos.getY() < base.getY() ? Blocks.STONE.getDefaultState()
                    : Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        }
    }

    private static PlayerEntity owner(TestContext context, BlockPos pos) {
        PlayerEntity owner = context.createMockPlayer(GameMode.SURVIVAL);
        owner.setPosition(pos.toBottomCenterPos());
        context.getWorld().spawnEntity(owner);
        return owner;
    }

    private static CompanionEntity npc(ServerWorld world, BlockPos pos, PlayerEntity owner) {
        CompanionEntity npc = ModEntities.COMPANION.create(world);
        npc.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        npc.setOwner(owner);
        world.spawnEntity(npc);
        return npc;
    }

    private static BlockPos chest(ServerWorld world, BlockPos pos) {
        world.setBlockState(pos, Blocks.CHEST.getDefaultState(), Block.NOTIFY_ALL);
        return pos;
    }

    private static int count(Inventory inventory, net.minecraft.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (inventory.getStack(slot).isOf(item)) { count += inventory.getStack(slot).getCount(); }
        }
        return count;
    }
}
