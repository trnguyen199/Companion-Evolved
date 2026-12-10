package com.example.companion.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.ToolItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Persistent, quantity-based receipts. Gathering an item type never grants chest access. */
public final class CompanionStorage {
    private static final int MAX_CHESTS = 32;
    private final CompanionEntity companion;
    private final List<ChestMemory> memories = new ArrayList<>();
    @Nullable private BlockPos depositTarget;
    @Nullable private Need need;

    public record Need(Predicate<ItemStack> matches, int amount) { }

    private static final class Receipt {
        final ItemStack sample;
        int owned;
        int observed;
        Receipt(ItemStack sample, int owned, int observed) {
            this.sample = sample.copyWithCount(1);
            this.owned = owned;
            this.observed = observed;
        }
    }

    private static final class ChestMemory {
        final String dimension;
        final BlockPos pos;
        final List<Receipt> receipts = new ArrayList<>();
        ChestMemory(String dimension, BlockPos pos) {
            this.dimension = dimension;
            this.pos = pos.toImmutable();
        }
    }

    public CompanionStorage(CompanionEntity companion) { this.companion = companion; }

    private String dimension() { return companion.getWorld().getRegistryKey().getValue().toString(); }

    public static boolean isContainer(BlockState state) {
        return state.isOf(Blocks.CHEST) || state.isOf(Blocks.TRAPPED_CHEST) || state.isOf(Blocks.BARREL);
    }

    public BlockPos canonical(BlockPos pos) {
        BlockState state = companion.getWorld().getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.offset(ChestBlock.getFacing(state));
            if (companion.getWorld().getBlockState(other).isOf(state.getBlock())
                    && other.asLong() < pos.asLong()) {
                return other.toImmutable();
            }
        }
        return pos.toImmutable();
    }

    private ChestMemory memory(BlockPos pos) {
        BlockPos key = canonical(pos);
        for (ChestMemory memory : memories) {
            if (memory.dimension.equals(dimension()) && memory.pos.equals(key)) { return memory; }
        }
        ChestMemory added = new ChestMemory(dimension(), key);
        memories.add(added);
        if (memories.size() > MAX_CHESTS) { memories.remove(0); }
        return added;
    }

    private static int count(Inventory chest, ItemStack sample) {
        int count = 0;
        for (int slot = 0; slot < chest.size(); slot++) {
            ItemStack stack = chest.getStack(slot);
            if (ItemStack.areItemsAndComponentsEqual(stack, sample)) { count += stack.getCount(); }
        }
        return count;
    }

    private static Receipt receipt(ChestMemory memory, Inventory chest, ItemStack sample) {
        for (Receipt receipt : memory.receipts) {
            if (ItemStack.areItemsAndComponentsEqual(receipt.sample, sample)) {
                int now = count(chest, sample);
                // External removals consume our credit first. External additions
                // never create credit, including stacks of a type we once gathered.
                receipt.owned = Math.max(0, receipt.owned - Math.max(0, receipt.observed - now));
                receipt.observed = now;
                return receipt;
            }
        }
        Receipt added = new Receipt(sample, 0, count(chest, sample));
        memory.receipts.add(added);
        return added;
    }

    /** Resolve the chest relative to the player once, at each explicit command. */
    public boolean orderDeposit(PlayerEntity owner) {
        BlockPos origin = owner.getBlockPos();
        BlockPos nearest = null;
        double best = 32.0 * 32.0;
        for (BlockPos pos : BlockPos.iterate(origin.add(-32, -8, -32), origin.add(32, 8, 32))) {
            if (!companion.getWorld().isChunkLoaded(pos) || !isContainer(companion.getWorld().getBlockState(pos))) {
                continue;
            }
            double distance = Vec3d.ofCenter(pos).squaredDistanceTo(owner.getPos());
            if (distance < best && companion.getInventoryAt(pos) != null) {
                best = distance;
                nearest = pos.toImmutable();
            }
        }
        if (nearest == null) {
            nearest = craftAndPlaceChest(owner);
            if (nearest == null) {
                CompanionDialogue.say(companion,
                        "Quanh đây không có rương và tôi không đủ gỗ (cần 8 ván gỗ / 2 khúc gỗ) để đóng rương mới. Bạn có gỗ hoặc rương cho tôi không?",
                        "There is no chest nearby and I do not have enough wood (8 planks / 2 logs) to craft a chest. Do you have wood or a chest for me?");
                return false;
            }
            depositTarget = memory(nearest).pos;
            need = null;
            companion.cancelWorkMotion();
            companion.setTask(CompanionTask.STORE_RESOURCES);
            CompanionDialogue.say(companion,
                    "Quanh đây không có rương nên tôi đã tự chế và đặt một chiếc rương mới để cất đồ.",
                    "There was no chest nearby, so I crafted and placed a new chest to store resources.");
            return true;
        }
        if (!companion.withinWorkArea(nearest)) {
            CompanionDialogue.say(companion, "Your nearest chest is outside my 100-block Auto area.");
            return false;
        }
        depositTarget = memory(nearest).pos;
        need = null;
        companion.cancelWorkMotion();
        companion.setTask(CompanionTask.STORE_RESOURCES);
        CompanionDialogue.say(companion, "I will store resources in the chest nearest you and remember it.");
        return true;
    }

    @Nullable
    private BlockPos craftAndPlaceChest(PlayerEntity owner) {
        boolean hasChestItem = !companion.takeItem(Items.CHEST, 1).isEmpty();
        if (!hasChestItem) {
            if (!companion.ensurePlanks(8)) {
                return null;
            }
            companion.removeMatching(stack -> stack.isIn(ItemTags.PLANKS), 8);
        }
        BlockPos[] anchors = {companion.getBlockPos(), owner.getBlockPos()};
        for (BlockPos anchor : anchors) {
            for (int r = 1; r <= 4; r++) {
                for (BlockPos pos : BlockPos.iterate(anchor.add(-r, -1, -r), anchor.add(r, 1, r))) {
                    if (pos.equals(companion.getBlockPos()) || pos.equals(owner.getBlockPos())
                            || !companion.withinWorkArea(pos)) {
                        continue;
                    }
                    if (!companion.getWorld().getBlockState(pos).isAir()
                            || !companion.getWorld().getBlockState(pos.up()).isAir()
                            || !companion.getWorld().getBlockState(pos.down())
                                    .isSolidBlock(companion.getWorld(), pos.down())) {
                        continue;
                    }
                    companion.getWorld().setBlockState(pos, Blocks.CHEST.getDefaultState(),
                            net.minecraft.block.Block.NOTIFY_ALL);
                    companion.swingHand(net.minecraft.util.Hand.MAIN_HAND);
                    return pos.toImmutable();
                }
            }
        }
        companion.storeItem(new ItemStack(Items.CHEST));
        return null;
    }

    @Nullable public BlockPos depositTarget() {
        return companion.getTask() == CompanionTask.STORE_RESOURCES ? depositTarget : null;
    }

    public void finishDeposit() {
        depositTarget = null;
        if (companion.getTask() == CompanionTask.STORE_RESOURCES) { companion.clearTask(); }
    }

    public void cancelNeed() { need = null; depositTarget = null; }
    @Nullable public Need need() { return need; }
    public void finishNeed() { need = null; }

    public void request(Predicate<ItemStack> matches, int amount) {
        if (need == null && !memories.isEmpty() && depositTarget() == null) {
            need = new Need(matches, Math.max(1, amount));
        }
    }

    public void requestTool(ToolKind kind, int tier) {
        Predicate<ItemStack> tool = stack -> CompanionEntity.toolTier(stack, kind) >= tier;
        if (findSupply(new Need(tool, 1)) != null) {
            request(tool, 1);
            return;
        }
        int wood = companion.countMatching(stack -> stack.isIn(ItemTags.PLANKS))
                + 4 * companion.countMatching(stack -> stack.isIn(ItemTags.LOGS));
        int woodNeeded = (companion.countMatching(stack -> stack.isOf(Items.STICK)) < 2 ? 2 : 0)
                + (tier == 0 ? 3 : 0);
        if (wood < woodNeeded) {
            request(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS), 3);
        } else if (tier >= 1) {
            request(stack -> tier == 1
                    ? stack.isOf(Items.COBBLESTONE) || stack.isOf(Items.COBBLED_DEEPSLATE) || stack.isOf(Items.BLACKSTONE)
                    : tier == 2 ? stack.isOf(Items.IRON_INGOT) || stack.isOf(Items.RAW_IRON)
                    : stack.isOf(Items.DIAMOND), 3);
        }
    }

    @Nullable public BlockPos findSupply(Need wanted) {
        BlockPos best = null;
        double distance = CompanionGroupOrders.MAX_DISTANCE * CompanionGroupOrders.MAX_DISTANCE;
        for (ChestMemory memory : memories) {
            if (!companion.withinWorkArea(memory.pos) || !memory.dimension.equals(dimension()) || !companion.getWorld().isChunkLoaded(memory.pos)
                    || companion.isChestDenied(memory.pos)) { continue; }
            Inventory chest = companion.getInventoryAt(memory.pos);
            if (chest == null || !isContainer(companion.getWorld().getBlockState(memory.pos))) { continue; }
            boolean found = false;
            for (int slot = 0; slot < chest.size(); slot++) {
                if (!chest.getStack(slot).isEmpty() && wanted.matches.test(chest.getStack(slot))) { found = true; break; }
            }
            double next = companion.squaredDistanceTo(Vec3d.ofCenter(memory.pos));
            if (found && next < distance) { distance = next; best = memory.pos; }
        }
        return best;
    }

    /** Deposit resources, retaining equipment and up to eight food items. */
    public int deposit(BlockPos pos) { return deposit(pos, false); }
    public int depositExcessBlocks(BlockPos pos) { return deposit(pos, true); }

    private int deposit(BlockPos pos, boolean excessOnly) {
        if (companion.squaredDistanceTo(Vec3d.ofCenter(pos)) > 9.0) { return 0; }
        Inventory chest = companion.getInventoryAt(pos);
        if (chest == null || !isContainer(companion.getWorld().getBlockState(pos))) { return 0; }
        ChestMemory memory = memory(pos);
        Inventory pack = companion.getCompanionInventory();
        int stored = 0;
        int foodKept = 0;
        int blocksKept = 0;
        for (int slot = 0; slot < pack.size(); slot++) {
            ItemStack stack = pack.getStack(slot);
            if (stack.isEmpty() || stack.getItem() instanceof ToolItem || stack.getItem() instanceof ArmorItem
                    || stack.isOf(Items.FISHING_ROD) || stack.isOf(Items.BOW) || stack.isOf(Items.CROSSBOW)
                    || stack.isOf(Items.SHIELD) || stack.isOf(Items.TRIDENT)) { continue; }
            int reserve = 0;
            if (excessOnly) {
                if (!CompanionEntity.isBuildingMaterial(stack)) { continue; }
                reserve = Math.min(stack.getCount(), Math.max(0, 32 - blocksKept));
                blocksKept += reserve;
            } else if (stack.get(DataComponentTypes.FOOD) != null) {
                reserve = Math.min(stack.getCount(), Math.max(0, 8 - foodKept));
                foodKept += reserve;
            }
            int offered = stack.getCount() - reserve;
            if (offered <= 0) { continue; }
            Receipt receipt = receipt(memory, chest, stack);
            int moved = insert(chest, stack.copyWithCount(offered));
            stack.decrement(moved);
            if (stack.isEmpty()) { pack.setStack(slot, ItemStack.EMPTY); }
            receipt.owned += moved;
            receipt.observed += moved;
            stored += moved;
        }
        pack.markDirty();
        chest.markDirty();
        if (stored == 0 && !excessOnly) {
            // Nothing left to store: clear the task here so the storage goal
            // cannot restart it every tick (the NPC got stuck re-depositing
            // "stored 0 items" forever inside glass pens).
            finishDeposit();
        }
        return stored;
    }

    /** No item is removed until there is pack space and an exact receipt or grant. */
    public int withdraw(BlockPos pos, Predicate<ItemStack> matches, int wanted) {
        if (companion.squaredDistanceTo(Vec3d.ofCenter(pos)) > 9.0) { return 0; }
        Inventory chest = companion.getInventoryAt(pos);
        if (chest == null || !isContainer(companion.getWorld().getBlockState(pos))) { return 0; }
        BlockPos key = canonical(pos);
        ChestMemory memory = memory(key);
        int taken = 0;
        for (int slot = 0; slot < chest.size() && taken < wanted; slot++) {
            ItemStack stack = chest.getStack(slot);
            if (stack.isEmpty() || !matches.test(stack)) { continue; }
            Receipt receipt = receipt(memory, chest, stack);
            int allowed = Math.min(receipt.owned, stack.getCount());
            int grant = companion.chestAllowance(key, stack.getItem());
            if (companion.equipment().active()
                    && companion.equipment().choice() == CompanionEquipment.Choice.CHEST) {
                grant = Math.max(grant, wanted - taken);
            }
            int offer = Math.min(wanted - taken, Math.min(stack.getCount(), allowed + grant));
            if (offer <= 0) { continue; }
            ItemStack remainder = companion.addToInventory(stack.copyWithCount(offer));
            int moved = offer - remainder.getCount();
            chest.removeStack(slot, moved);
            int ownUsed = Math.min(moved, allowed);
            receipt.owned -= ownUsed;
            receipt.observed -= moved;
            companion.consumeChestAllowance(moved - ownUsed);
            taken += moved;
        }
        chest.markDirty();
        if (taken == 0 && !companion.isChestDenied(key) && !companion.hasPendingRequest()) {
            for (int slot = 0; slot < chest.size(); slot++) {
                ItemStack stack = chest.getStack(slot);
                if (!stack.isEmpty() && matches.test(stack) && companion.canAccept(stack)) {
                    CompanionDialogue.askChestBorrow(companion, key, stack.getItem(),
                            Math.min(wanted, stack.getCount()));
                    break;
                }
            }
        }
        return taken;
    }

    public int ownedCount(BlockPos pos, ItemStack sample) {
        Inventory chest = companion.getInventoryAt(pos);
        return chest == null ? 0 : receipt(memory(pos), chest, sample).owned;
    }

    public boolean discoverSupply(Predicate<ItemStack> matches, int amount) {
        BlockPos origin = companion.getBlockPos();
        boolean found = false;
        for (BlockPos pos : BlockPos.iterate(origin.add(-20, -6, -20), origin.add(20, 6, 20))) {
            if (!companion.withinWorkArea(pos) || !companion.getWorld().isChunkLoaded(pos)
                    || !isContainer(companion.getWorld().getBlockState(pos)) || companion.isChestDenied(pos)) { continue; }
            Inventory chest = companion.getInventoryAt(pos);
            if (chest == null) { continue; }
            memory(pos);
            for (int slot = 0; slot < chest.size(); slot++) {
                if (!chest.getStack(slot).isEmpty() && matches.test(chest.getStack(slot))) {
                    found = true;
                    break;
                }
            }
        }
        if (found) { request(matches, amount); }
        return found;
    }

    private static int insert(Inventory chest, ItemStack stack) {
        int left = stack.getCount();
        for (int pass = 0; pass < 2; pass++) {
            for (int slot = 0; slot < chest.size() && left > 0; slot++) {
                ItemStack existing = chest.getStack(slot);
                if (!chest.isValid(slot, stack)) { continue; }
                int limit = Math.min(chest.getMaxCountPerStack(), stack.getMaxCount());
                if (pass == 0 && !existing.isEmpty() && ItemStack.areItemsAndComponentsEqual(existing, stack)) {
                    int move = Math.min(left, Math.max(0, limit - existing.getCount()));
                    existing.increment(move);
                    left -= move;
                } else if (pass == 1 && existing.isEmpty()) {
                    int move = Math.min(left, limit);
                    chest.setStack(slot, stack.copyWithCount(move));
                    left -= move;
                }
            }
        }
        return stack.getCount() - left;
    }

    public NbtList writeNbt() {
        NbtList list = new NbtList();
        for (ChestMemory memory : memories) {
            NbtCompound entry = new NbtCompound();
            entry.putString("Dimension", memory.dimension);
            entry.putLong("Pos", memory.pos.asLong());
            NbtList receipts = new NbtList();
            for (Receipt receipt : memory.receipts) {
                NbtCompound saved = new NbtCompound();
                saved.put("Stack", receipt.sample.encode(companion.getRegistryManager()));
                saved.putInt("Owned", receipt.owned);
                saved.putInt("Observed", receipt.observed);
                receipts.add(saved);
            }
            entry.put("Receipts", receipts);
            list.add(entry);
        }
        return list;
    }

    public void readNbt(NbtList list) {
        memories.clear();
        for (int index = 0; index < Math.min(list.size(), MAX_CHESTS); index++) {
            NbtCompound saved = list.getCompound(index);
            ChestMemory memory = new ChestMemory(saved.getString("Dimension"), BlockPos.fromLong(saved.getLong("Pos")));
            NbtList receipts = saved.getList("Receipts", NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < Math.min(receipts.size(), 512); i++) {
                NbtCompound entry = receipts.getCompound(i);
                ItemStack stack = ItemStack.fromNbtOrEmpty(companion.getRegistryManager(), entry.getCompound("Stack"));
                if (!stack.isEmpty()) {
                    int observed = Math.max(0, entry.getInt("Observed"));
                    memory.receipts.add(new Receipt(stack, Math.max(0, Math.min(observed, entry.getInt("Owned"))), observed));
                }
            }
            memories.add(memory);
        }
    }
}
