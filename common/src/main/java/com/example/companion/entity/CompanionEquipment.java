package com.example.companion.entity;

import net.minecraft.block.*;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.SpiderEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** One explicit supply decision, retained while the owner supplies items or changes orders. */
public final class CompanionEquipment {
    public enum Choice { ASK, WAIT, CHEST, GATHER }
    private final CompanionEntity npc;
    private boolean active;
    private boolean rod;
    private int tier;
    private boolean attempting;
    private Choice choice = Choice.ASK;
    private long requestedAt;
    private long lastNotice;
    private long nextSearch;
    private long nextChestScan;
    private long gatherScanAt;
    private BlockPos resource;
    private Vec3d lastPos = Vec3d.ZERO;
    private long lastMoved;

    public CompanionEquipment(CompanionEntity npc) { this.npc = npc; }
    public boolean active() { return active; }
    public boolean attempting() { return attempting; }
    public Choice choice() { return choice; }
    public boolean wantsRod() { return rod; }
    public int tier() { return tier; }
    public void requestRod() { request(true, 0); }
    public void requestPickaxe(int tier) { request(false, tier); }
    private void request(boolean fishing, int minTier) {
        if (attempting || active) { return; }
        active = true; rod = fishing; tier = Math.max(0, Math.min(3, minTier));
        choice = Choice.ASK; resource = null; lastNotice = 0;
        requestedAt = npc.getWorld().getTime();
        npc.storage().finishNeed();
    }
    public void cancel() { active = false; resource = null; choice = Choice.ASK; }
    public boolean choose(int option) {
        if (!active || option < 0 || option > 3) { return false; }
        npc.cancelWorkMotion(); npc.storage().finishNeed();
        if (option == 3) {
            npc.setMode(CompanionMode.STAY);
            CompanionDialogue.say(npc, "I'll wait for a different order.");
        } else {
            choice = option == 0 ? Choice.WAIT : option == 1 ? Choice.CHEST : Choice.GATHER;
            CompanionDialogue.say(npc, option == 0 ? "I'll wait here. Hand me the items or drop them beside me."
                    : option == 1 ? "I'll check nearby chests. I'll ask before taking your items."
                    : "I'll gather the materials myself and then continue my order.");
        }
        return true;
    }
    public Item requiredItem() {
        return rod ? Items.FISHING_ROD : switch (tier) {
            case 0 -> Items.WOODEN_PICKAXE; case 1 -> Items.STONE_PICKAXE;
            case 2 -> Items.IRON_PICKAXE; default -> Items.DIAMOND_PICKAXE;
        };
    }
    private boolean attempt(BooleanSupplier operation) {
        boolean previous = attempting;
        attempting = true;
        try { return operation.getAsBoolean(); } finally { attempting = previous; }
    }
    public boolean ready() {
        if (!active) { return true; }
        boolean done = attempt(() -> rod ? npc.ensureFishingRod() : npc.ensureTool(ToolKind.PICKAXE, tier));
        if (done) {
            active = false;
            npc.storage().finishNeed();
            npc.clearEquipmentQuestion();
        }
        return done;
    }
    public boolean yieldsToChest() {
        if (!active || choice != Choice.CHEST || npc.storage().need() == null) { return false; }
        if (npc.storage().findSupply(npc.storage().need()) != null) { return true; }
        npc.storage().finishNeed();
        return false;
    }
    public void tick() {
        if (!active) { return; }
        collectNearby();
        if (ready()) { return; }
        if (choice == Choice.ASK) {
            CompanionDialogue.askEquipment(npc);
            if (requestedAt > 0 && npc.getWorld().getTime() - requestedAt >= 200) {
                choice = Choice.GATHER;
                npc.clearEquipmentQuestion();
            } else {
                return;
            }
        }
        if (choice == Choice.WAIT) { npc.getNavigation().stop(); return; }
        if (choice == Choice.CHEST) { requestChest(); return; }
        gather();
    }

    private void requestChest() {
        npc.ensureSticks(rod ? 3 : 2);
        if (ready()) { return; }
        if (!rod && tier >= 2 && have(Items.RAW_IRON, 3) && !have(Items.IRON_INGOT, 3)) { gatherIron(); return; }
        Predicate<ItemStack> gear = stack -> rod ? stack.isOf(Items.FISHING_ROD)
                : CompanionEntity.toolTier(stack, ToolKind.PICKAXE) >= tier;
        if (stock(gear, 1)) { return; }
        if (count(stack -> stack.isOf(Items.STICK)) < (rod ? 3 : 2)) {
            if (stock(stack -> stack.isOf(Items.STICK), rod ? 3 : 2)) { return; }
            if (stock(CompanionEquipment::wood, 3)) { return; }
        } else if (rod) {
            if (stock(stack -> stack.isOf(Items.STRING), Math.max(1, 2 - count(stack -> stack.isOf(Items.STRING))))) { return; }
        } else if (tier == 0) {
            if (stock(CompanionEquipment::wood, 3)) { return; }
        } else {
            Predicate<ItemStack> material = tier == 1 ? CompanionEquipment::cobble
                    : tier == 2 ? stack -> stack.isOf(Items.IRON_INGOT) || stack.isOf(Items.RAW_IRON)
                    : stack -> stack.isOf(Items.DIAMOND);
            if (stock(material, 3)) { return; }
            if (stock(CompanionEquipment::wood, 3)) { return; }
            if (!rod && tier >= 2 && have(Items.RAW_IRON, 3)) { gatherIron(); return; }
        }
        notice("I couldn't find the missing materials in nearby chests, so I'll gather them myself.");
        choice = Choice.GATHER;
    }
    private boolean stock(Predicate<ItemStack> matches, int amount) {
        if (npc.getWorld().getTime() >= nextChestScan) {
            nextChestScan = npc.getWorld().getTime() + 30;
            npc.storage().discoverSupply(stack -> true, 1);
            npc.storage().finishNeed();
        }
        CompanionStorage.Need need = new CompanionStorage.Need(matches, amount);
        if (npc.storage().findSupply(need) != null) {
            npc.storage().finishNeed();
            npc.storage().request(matches, amount);
            return true;
        }
        return false;
    }

    private void gather() {
        npc.ensureSticks(rod ? 3 : 2);
        if (ready()) { return; }
        if (resource == null && npc.getWorld().getTime() < gatherScanAt) { return; }
        gatherScanAt = npc.getWorld().getTime() + 10;
        if (resource != null) {
            BlockState targetState = npc.getWorld().getBlockState(resource);
            if (targetState.isAir()) { resource = null; }
            else {
                if (approach(resource)) {
                    boolean wasFiber = rod && (targetState.isOf(Blocks.COBWEB)
                            || targetState.isOf(Blocks.SHORT_GRASS)
                            || targetState.isOf(Blocks.TALL_GRASS)
                            || targetState.isOf(Blocks.FERN)
                            || targetState.isIn(net.minecraft.registry.tag.BlockTags.LEAVES));
                    CompanionEntity.PathMineResult result = mine(resource);
                    if (result == CompanionEntity.PathMineResult.CLEARED && wasFiber
                            && count(stack -> stack.isOf(Items.STRING)) < 2) {
                        npc.addToInventory(new ItemStack(Items.STRING, 1));
                    }
                    if (result != CompanionEntity.PathMineResult.MINING) { resource = null; }
                }
                return;
            }
        }
        if (count(stack -> stack.isOf(Items.STICK)) < (rod ? 3 : 2)) { gatherWood(); return; }
        if (rod) {
            ItemEntity string = npc.getWorld().getEntitiesByClass(ItemEntity.class, npc.getBoundingBox().expand(24),
                    item -> item.isAlive() && item.getStack().isOf(Items.STRING) && npc.withinWorkArea(item.getBlockPos()))
                    .stream().min(Comparator.comparingDouble(npc::squaredDistanceTo)).orElse(null);
            if (string != null) {
                npc.getNavigation().startMovingTo(string, 1.15); return;
            }
            BlockPos webOrPlant = find(state -> state.isOf(Blocks.COBWEB)
                    || state.isOf(Blocks.SHORT_GRASS) || state.isOf(Blocks.TALL_GRASS)
                    || state.isOf(Blocks.FERN)
                    || state.isIn(net.minecraft.registry.tag.BlockTags.LEAVES));
            if (webOrPlant != null) {
                resource = webOrPlant;
                return;
            }
            SpiderEntity spider = npc.getWorld().getEntitiesByClass(SpiderEntity.class, npc.getBoundingBox().expand(24),
                    mob -> mob.isAlive() && npc.withinWorkArea(mob.getBlockPos()))
                    .stream().min(Comparator.comparingDouble(npc::squaredDistanceTo)).orElse(null);
            if (spider != null && npc.getWorkMode().fights()) { npc.setTarget(spider); return; }
            notice("I need string. Looking for cobwebs, spiders, or plant fibers nearby.");
            explore();
        } else if (tier == 0) { gatherWood(); }
        else if (tier == 1) { gatherCobble(3); }
        else if (tier == 2) { gatherIron(); }
        else {
            if (!attempt(() -> npc.ensureTool(ToolKind.PICKAXE, 2))) { gatherIron(); return; }
            resource = find(CompanionMiningPlan::isDiamondOre);
            if (resource == null) { notice("I need diamonds and can only mine ore I can see."); explore(); }
        }
    }
    private void gatherWood() {
        resource = find(state -> state.isIn(net.minecraft.registry.tag.BlockTags.LOGS));
        if (resource == null) { notice("I need wood for sticks and tool materials."); explore(); }
    }
    private void gatherCobble(int wanted) {
        if (!attempt(() -> npc.ensureTool(ToolKind.PICKAXE, 0))) { gatherWood(); return; }
        if (count(CompanionEquipment::cobble) < wanted) {
            resource = find(CompanionMiningPlan::isStone);
            if (resource == null) { notice("I need exposed stone to collect cobblestone."); explore(); }
        } else { gatherWood(); }
    }
    private void gatherIron() {
        BlockPos furnace = npc.getFarmFurnace();
        if (npc.getFarmSmeltCredit() > 0 && furnace != null) {
            Inventory inventory = npc.getInventoryAt(furnace);
            if (inventory == null) { npc.setFarmSmeltCredit(0); npc.setFarmFurnace(null); return; }
            if (!approach(furnace)) { return; }
            ItemStack output = inventory.getStack(2);
            if (output.isOf(Items.IRON_INGOT)) {
                int offer = Math.min(output.getCount(), npc.getFarmSmeltCredit());
                ItemStack left = npc.addToInventory(output.copyWithCount(offer));
                int taken = offer - left.getCount();
                inventory.removeStack(2, taken); inventory.markDirty();
                npc.setFarmSmeltCredit(npc.getFarmSmeltCredit() - taken);
            } else if (inventory.getStack(0).isEmpty()) { npc.setFarmSmeltCredit(0); }
            return;
        }
        if (have(Items.IRON_INGOT, 3)) { gatherWood(); return; }
        if (!have(Items.RAW_IRON, 3)) {
            if (!attempt(() -> npc.ensureTool(ToolKind.PICKAXE, 1))) { gatherCobble(3); return; }
            resource = find(CompanionMiningPlan::isIronOre);
            if (resource == null) { notice("I need visible iron ore or three iron ingots."); explore(); }
            return;
        }
        if (furnace == null || !npc.getWorld().getBlockState(furnace).isOf(Blocks.FURNACE)) {
            if (count(CompanionEquipment::cobble) < 8) {
                if (choice == Choice.CHEST) {
                    if (!stock(CompanionEquipment::cobble, 8)) { choice = Choice.ASK; }
                } else { gatherCobble(8); }
                return;
            }
            BlockPos spot = placeSpot();
            if (spot == null) { explore(); return; }
            npc.removeMatching(CompanionEquipment::cobble, 8);
            npc.getWorld().setBlockState(spot, Blocks.FURNACE.getDefaultState(), Block.NOTIFY_ALL);
            npc.setFarmFurnace(spot); furnace = spot;
        }
        if (!approach(furnace)) { return; }
        Inventory inventory = npc.getInventoryAt(furnace);
        if (inventory == null || !inventory.isEmpty()) { npc.setFarmFurnace(null); return; }
        ItemStack fuel = ItemStack.EMPTY;
        if (have(Items.COAL, 1)) { fuel = npc.takeItem(Items.COAL, 1); }
        else if (have(Items.CHARCOAL, 1)) { fuel = npc.takeItem(Items.CHARCOAL, 1); }
        else {
            Inventory pack = npc.getCompanionInventory();
            for (int slot = 0; slot < pack.size(); slot++) {
                ItemStack stack = pack.getStack(slot);
                int amount = stack.isIn(ItemTags.LOGS) ? 2 : stack.isIn(ItemTags.PLANKS) ? 4 : 0;
                if (amount > 0 && stack.getCount() >= amount) { fuel = pack.removeStack(slot, amount); break; }
            }
        }
        if (fuel.isEmpty()) {
            if (choice == Choice.CHEST) {
                if (!stock(stack -> stack.isOf(Items.COAL) || stack.isOf(Items.CHARCOAL), 1)
                        && !stock(CompanionEquipment::wood, 4)) { choice = Choice.ASK; }
            } else { gatherWood(); }
            return;
        }
        inventory.setStack(0, npc.takeItem(Items.RAW_IRON, 3));
        inventory.setStack(1, fuel); inventory.markDirty(); npc.setFarmSmeltCredit(3);
    }
    private void collectNearby() {
        for (ItemEntity item : npc.getWorld().getEntitiesByClass(ItemEntity.class, npc.getBoundingBox().expand(1.5),
                item -> item.isAlive() && !item.getStack().isEmpty() && npc.canAccept(item.getStack())
                        && (!item.cannotPickup() || npc.getOwner() != null && npc.getOwner().getUuid().equals(item.getOwner())))) {
            ItemStack left = npc.addToInventory(item.getStack().copy());
            if (left.isEmpty()) { item.discard(); } else { item.setStack(left); }
        }
    }
    private CompanionEntity.PathMineResult mine(BlockPos pos) {
        boolean prior = attempting; attempting = true;
        try {
            var hit = npc.getWorld().raycast(new net.minecraft.world.RaycastContext(npc.getEyePos(), Vec3d.ofCenter(pos),
                    net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                    net.minecraft.world.RaycastContext.FluidHandling.NONE, npc));
            return npc.mineWorkBlock(hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK ? hit.getBlockPos() : pos);
        } finally { attempting = prior; }
    }
    private BlockPos find(Predicate<BlockState> matches) {
        BlockPos origin = npc.getBlockPos();
        BlockPos found = null; double best = 24 * 24;
        for (BlockPos pos : BlockPos.iterate(origin.add(-24, -5, -24), origin.add(24, 8, 24))) {
            if (!npc.withinWorkArea(pos) || pos.equals(origin.down()) || !matches.test(npc.getWorld().getBlockState(pos))
                    || CompanionEntity.hasLavaNeighbor(npc.getWorld(), pos)) { continue; }
            double distance = npc.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance < best && npc.canSeeWorkBlock(pos)) { best = distance; found = pos.toImmutable(); }
        }
        return found;
    }
    private boolean approach(BlockPos pos) {
        if (npc.squaredDistanceTo(Vec3d.ofCenter(pos)) <= 4.2 * 4.2) {
            npc.getNavigation().stop(); return true;
        }
        if (npc.getWorld().getTime() % 12 == 0) {
            npc.getNavigation().startMovingTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.15);
        }
        if (npc.squaredDistanceTo(lastPos) > 0.1) { lastPos = npc.getPos(); lastMoved = npc.getWorld().getTime(); }
        if (npc.getWorld().getTime() - lastMoved >= 100) {
            double dx = pos.getX() - npc.getX(), dz = pos.getZ() - npc.getZ();
            Direction forward = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? Direction.EAST : Direction.WEST)
                    : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
            boolean previous = attempting; attempting = true;
            try { npc.minePathBlock(forward); } finally { attempting = previous; }
        }
        return false;
    }
    private BlockPos placeSpot() {
        for (Direction direction : Direction.Type.HORIZONTAL) {
            BlockPos pos = npc.getBlockPos().offset(direction, 2);
            if (npc.withinWorkArea(pos) && npc.getWorld().getBlockState(pos).isAir()
                    && npc.getWorld().getBlockState(pos.down()).isSolidBlock(npc.getWorld(), pos.down())) { return pos; }
        }
        return null;
    }
    private void explore() {
        long now = npc.getWorld().getTime();
        if (now < nextSearch || npc.isNavigating()) { return; }
        nextSearch = now + 80;
        for (int i = 0; i < 4; i++) {
            BlockPos column = npc.getBlockPos().add(npc.getRandom().nextInt(21) - 10, 0, npc.getRandom().nextInt(21) - 10);
            if (!npc.withinWorkArea(column) || !npc.getWorld().isChunkLoaded(column)) { continue; }
            BlockPos stand = npc.getWorld().getTopPosition(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, column);
            if (!npc.getWorld().getBlockState(stand).isAir() || CompanionEntity.hasLavaNeighbor(npc.getWorld(), stand)) { continue; }
            if (npc.getNavigation().startMovingTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 1.05)) {
                break;
            }
        }
    }
    private void notice(String text) {
        if (npc.getWorld().getTime() >= lastNotice) { lastNotice = npc.getWorld().getTime() + 400; CompanionDialogue.say(npc, text); }
    }
    private int count(Predicate<ItemStack> predicate) { return npc.countMatching(predicate); }
    private boolean have(Item item, int amount) { return count(stack -> stack.isOf(item)) >= amount; }
    private static boolean wood(ItemStack stack) { return stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS); }
    private static boolean cobble(ItemStack stack) {
        return stack.isOf(Items.COBBLESTONE) || stack.isOf(Items.COBBLED_DEEPSLATE) || stack.isOf(Items.BLACKSTONE);
    }
    public void write(NbtCompound nbt) {
        nbt.putBoolean("EquipmentNeed", active); nbt.putBoolean("EquipmentRod", rod);
        nbt.putInt("EquipmentTier", tier); nbt.putString("EquipmentChoice", choice.name());
    }
    public void read(NbtCompound nbt) {
        active = nbt.getBoolean("EquipmentNeed"); rod = nbt.getBoolean("EquipmentRod");
        tier = Math.max(0, Math.min(3, nbt.getInt("EquipmentTier")));
        try { choice = Choice.valueOf(nbt.getString("EquipmentChoice")); } catch (IllegalArgumentException ignored) { choice = Choice.ASK; }
    }
}
