package com.example.companion.entity.goal;

import com.example.companion.entity.*;
import net.minecraft.block.*;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;
import java.util.function.Predicate;

/** Survival farming: seeds, tools, real bucket/furnace/water, soil and repeat harvests. */
public final class CompanionFarmGoal extends Goal {
    private final CompanionEntity companion;
    private long nextAction;
    private int repath;
    private BlockPos breaking;
    private int breakProgress;
    private long messageAt;
    private long supplyScanAt;
    private long seedFallbackAt;
    private long woodFallbackAt;
    private long cobbleFallbackAt;

    public CompanionFarmGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }
    @Override public boolean shouldRunEveryTick() { return true; }
    @Override public boolean canStart() {
        return !companion.getWorld().isClient && companion.getWorkMode() == CompanionMode.FARM
                && !companion.hasTask() && companion.getTarget() == null && !companion.isFleeing()
                && !companion.isSleeping() && companion.ownerIsNearby();
    }
    @Override public boolean shouldContinue() { return canStart(); }
    @Override public void stop() { companion.getNavigation().stop(); breaking = null; breakProgress = 0; }

    @Override public void tick() {
        if (!(companion.getWorld() instanceof ServerWorld world) || companion.isPerformingPhysicalAction()) { return; }
        long now = world.getTime();
        if (now < nextAction) { return; }
        nextAction = now + 6;
        for (net.minecraft.entity.ItemEntity item : world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class,
                companion.getBoundingBox().expand(1.5), item -> item.isAlive() && !item.cannotPickup()
                        && companion.canAccept(item.getStack()))) {
            ItemStack rest = companion.addToInventory(item.getStack().copy());
            if (rest.isEmpty()) { item.discard(); } else { item.setStack(rest); }
        }
        BlockPos remembered = companion.getFarmCenter();
        if (remembered != null && !companion.withinWorkArea(remembered)) {
            remembered = null;
            companion.setFarmCenter(null);
        }
        BlockPos mature = findAroundPlotOrSelf(CompanionEntity::isMatureCrop, 20, false);
        if (mature != null) {
            if (approach(mature) && companion.harvestBlock(mature)) {
                companion.swingHand(Hand.MAIN_HAND);
            }
            return;
        }
        if (!companion.hasAnySeed()) {
            if (convertProduce()) { return; }
            long now2 = companion.getWorld().getTime();
            if (now2 >= seedFallbackAt && companion.storage().need() != null) {
                // A seed request that nobody fulfils within ten seconds must not
                // freeze the farm: drop the pending need and gather seeds
                // directly from grass and mature crops instead.
                companion.storage().finishNeed();
                seedFallbackAt = now2 + 200;
            }
            if (requestSupply(CompanionFarmGoal::isSeed, 16)) { return; }
            BlockPos grass = findSeedGrass(30);
            if (grass != null) { breakResource(grass); return; }
            notifyMissing("Tôi cần hạt giống: đang tìm cỏ, cây chín hoặc rương có hạt.",
                    "I need seeds: looking for grass, mature crops or a seed chest.");
            return;
        }
        BlockPos empty = findAroundPlotOrSelf(state -> state.isOf(Blocks.FARMLAND), 20, false,
                pos -> world.getBlockState(pos.up()).isAir());
        if (empty != null) {
            if (approach(empty) && companion.plantCrop(empty)) {
                companion.swingHand(Hand.MAIN_HAND);
            }
            return;
        }
        // Existing crops are tended first. Reuse remembered plot or start a new one within 30 blocks of owner.
        BlockPos center = remembered;
        if (center == null) {
            center = findPlot();
            if (center == null) {
                notifyMissing("Tôi cần một khoảnh đất bằng 5×5 trong bán kính 30 block để làm vườn.",
                        "I need a clear 5x5 patch of soil within 30 blocks for a garden.");
                return;
            }
            companion.setFarmCenter(center);
        }
        if (!companion.ensureHoe()) { gatherWood(); return; }
        if (!world.getFluidState(center).isIn(FluidTags.WATER)) {
            if (!have(Items.WATER_BUCKET, 1)) {
                if (!ensureBucket()) { return; }
                BlockPos water = findWaterAnywhere(world, 64);
                if (water == null) {
                    notifyMissing("Tôi chưa tìm thấy nguồn nước để múc quanh đây.",
                            "I cannot find a water source nearby yet.");
                    return;
                }
                if (approachWater(water)) {
                    companion.takeItem(Items.BUCKET, 1);
                    world.setBlockState(water, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                    companion.storeItem(new ItemStack(Items.WATER_BUCKET));
                    companion.swingHand(Hand.MAIN_HAND);
                }
                return;
            }
            if (!approach(center)) { return; }
            BlockState ground = world.getBlockState(center);
            if (soil(ground)) { breakResource(center); return; }
            if (!ground.isAir() || !world.getBlockState(center.down()).isSolidBlock(world, center.down())) {
                companion.setFarmCenter(null);
                return;
            }
            companion.takeItem(Items.WATER_BUCKET, 1);
            world.setBlockState(center, Blocks.WATER.getDefaultState(), Block.NOTIFY_ALL);
            companion.storeItem(new ItemStack(Items.BUCKET));
            companion.swingHand(Hand.MAIN_HAND);
            return;
        }
        // If recalled and re-ordered to FARM, walk back to the remembered farm plot first.
        if (companion.squaredDistanceTo(Vec3d.ofCenter(center)) > 36.0) {
            approach(center);
            return;
        }
        for (BlockPos pos : BlockPos.iterate(center.add(-2, 0, -2), center.add(2, 0, 2))) {
            if (pos.equals(center) || !companion.withinWorkArea(pos)) { continue; }
            BlockState above = world.getBlockState(pos.up());
            if (isGrassOrFern(above)) { breakResource(pos.up()); return; }
            if (!soil(world.getBlockState(pos)) || !above.isAir()) { continue; }
            if (approach(pos)) {
                world.setBlockState(pos, Blocks.FARMLAND.getDefaultState().with(FarmlandBlock.MOISTURE, 7), Block.NOTIFY_ALL);
                companion.getMainHandStack().damage(1, companion, EquipmentSlot.MAINHAND);
                companion.swingHand(Hand.MAIN_HAND);
            }
            return;
        }
        // While crops are growing and all farmland is planted, actively gather extra seeds from grass within 30 blocks.
        BlockPos extraGrass = findSeedGrass(30);
        if (extraGrass != null) {
            breakResource(extraGrass);
            return;
        }
        nextAction = now + 20;
    }

    public static boolean isSeed(ItemStack stack) {
        return stack.isOf(Items.WHEAT_SEEDS) || stack.isOf(Items.BEETROOT_SEEDS)
                || stack.isOf(Items.CARROT) || stack.isOf(Items.POTATO);
    }

    private boolean convertProduce() {
        if (have(Items.WHEAT, 1)) {
            companion.takeItem(Items.WHEAT, 1);
            companion.storeItem(new ItemStack(Items.WHEAT_SEEDS));
            return true;
        }
        if (have(Items.BEETROOT, 1)) {
            companion.takeItem(Items.BEETROOT, 1);
            companion.storeItem(new ItemStack(Items.BEETROOT_SEEDS));
            return true;
        }
        return false;
    }

    private boolean ensureBucket() {
        if (have(Items.BUCKET, 1)) { return true; }
        if (have(Items.IRON_INGOT, 3)) {
            if (!companion.ensureCraftingTable()) { gatherWood(); return false; }
            companion.takeItem(Items.IRON_INGOT, 3);
            companion.storeItem(new ItemStack(Items.BUCKET));
            return true;
        }
        if (requestSupply(stack -> stack.isOf(Items.WATER_BUCKET) || stack.isOf(Items.BUCKET), 1)) { return false; }
        if (requestSupply(stack -> stack.isOf(Items.IRON_INGOT) || stack.isOf(Items.RAW_IRON), 3)) { return false; }
        BlockPos furnace = companion.getFarmFurnace();
        if (companion.getFarmSmeltCredit() > 0 && furnace != null) {
            Inventory inventory = companion.getInventoryAt(furnace);
            if (inventory == null) {
                companion.setFarmSmeltCredit(0);
                companion.setFarmFurnace(null);
                return false;
            }
            if (inventory != null && approach(furnace)) {
                ItemStack output = inventory.getStack(2);
                if (output.isOf(Items.IRON_INGOT)) {
                    int take = Math.min(output.getCount(), companion.getFarmSmeltCredit());
                    ItemStack rest = companion.addToInventory(output.copyWithCount(take));
                    int taken = take - rest.getCount();
                    inventory.removeStack(2, taken);
                    inventory.markDirty();
                    companion.setFarmSmeltCredit(companion.getFarmSmeltCredit() - taken);
                } else if (inventory.getStack(0).isEmpty()) {
                    companion.setFarmSmeltCredit(0);
                }
            }
            return false;
        }
        if (!have(Items.RAW_IRON, 3)) {
            if (!companion.ensureTool(ToolKind.PICKAXE, 1)) { gatherCobble(); return false; }
            BlockPos ore = find(CompanionMiningPlan::isIronOre, 32, true);
            if (ore != null) { breakResource(ore); }
            else { notifyMissing("Tôi cần 3 thỏi sắt hoặc quặng sắt nhìn thấy để chế xô.",
                    "I need three iron ingots or visible iron ore to make a bucket."); }
            return false;
        }
        if (furnace == null || !companion.getWorld().getBlockState(furnace).isOf(Blocks.FURNACE)) {
            if (!have(Items.FURNACE, 1)) {
                int cobble = companion.countMatching(CompanionFarmGoal::cobble);
                if (cobble < 8) { gatherCobble(); return false; }
                companion.removeMatching(CompanionFarmGoal::cobble, 8);
                companion.storeItem(new ItemStack(Items.FURNACE));
            }
            BlockPos spot = findPlace();
            if (spot == null) { return false; }
            companion.takeItem(Items.FURNACE, 1);
            companion.getWorld().setBlockState(spot, Blocks.FURNACE.getDefaultState(), Block.NOTIFY_ALL);
            companion.setFarmFurnace(spot);
            furnace = spot;
        }
        if (!approach(furnace)) { return false; }
        Inventory inventory = companion.getInventoryAt(furnace);
        if (inventory == null || !inventory.isEmpty()) {
            // Do not consume or claim another player's furnace contents.
            companion.setFarmFurnace(null);
            return false;
        }
        ItemStack fuel = ItemStack.EMPTY;
        if (have(Items.COAL, 1)) { fuel = companion.takeItem(Items.COAL, 1); }
        else if (have(Items.CHARCOAL, 1)) { fuel = companion.takeItem(Items.CHARCOAL, 1); }
        else if (companion.countMatching(stack -> stack.isIn(ItemTags.LOGS)) >= 2) {
            fuel = removeFirst(stack -> stack.isIn(ItemTags.LOGS), 2);
        } else if (companion.countMatching(stack -> stack.isIn(ItemTags.PLANKS)) >= 4) {
            fuel = removeFirst(stack -> stack.isIn(ItemTags.PLANKS), 4);
        }
        if (fuel.isEmpty()) {
            if (!requestSupply(stack -> stack.isOf(Items.COAL) || stack.isOf(Items.CHARCOAL), 1)) { gatherWood(); }
            return false;
        }
        inventory.setStack(0, companion.takeItem(Items.RAW_IRON, 3));
        inventory.setStack(1, fuel);
        inventory.markDirty();
        companion.setFarmSmeltCredit(3);
        return false;
    }

    private ItemStack removeFirst(Predicate<ItemStack> matches, int count) {
        Inventory pack = companion.getCompanionInventory();
        for (int slot = 0; slot < pack.size(); slot++) {
            ItemStack stack = pack.getStack(slot);
            if (matches.test(stack) && stack.getCount() >= count) { return pack.removeStack(slot, count); }
        }
        return ItemStack.EMPTY;
    }

    private void gatherWood() {
        long now = companion.getWorld().getTime();
        if (now >= woodFallbackAt && companion.storage().need() != null) {
            companion.storage().finishNeed();
            woodFallbackAt = now + 200;
        }
        if (requestSupply(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS), 4)) { return; }
        BlockPos log = find(state -> state.isIn(BlockTags.LOGS), 24, true);
        if (log != null) { breakResource(log); }
        else { notifyMissing("Tôi cần gỗ để chế cuốc, bàn chế tạo và nhiên liệu.",
                "I need wood for a hoe, crafting table and fuel."); }
    }

    private void gatherCobble() {
        long now = companion.getWorld().getTime();
        if (now >= cobbleFallbackAt && companion.storage().need() != null) {
            companion.storage().finishNeed();
            cobbleFallbackAt = now + 200;
        }
        if (requestSupply(CompanionFarmGoal::cobble, 8)) { return; }
        if (!companion.ensureTool(ToolKind.PICKAXE, 0)) { gatherWood(); return; }
        BlockPos stone = find(CompanionMiningPlan::isStone, 24, true);
        if (stone != null) { breakResource(stone); }
    }

    private static boolean cobble(ItemStack stack) {
        return stack.isOf(Items.COBBLESTONE) || stack.isOf(Items.COBBLED_DEEPSLATE) || stack.isOf(Items.BLACKSTONE);
    }

    private boolean requestSupply(Predicate<ItemStack> predicate, int count) {
        CompanionStorage.Need wanted = new CompanionStorage.Need(predicate, count);
        if (companion.storage().findSupply(wanted) != null) {
            companion.storage().finishNeed();
            companion.storage().request(predicate, count);
            return true;
        }
        long now = companion.getWorld().getTime();
        if (now >= supplyScanAt) {
            supplyScanAt = now + 40;
            companion.storage().finishNeed();
            return companion.storage().discoverSupply(predicate, count);
        }
        return false;
    }

    private boolean have(Item item, int count) {
        return companion.countMatching(stack -> stack.isOf(item)) >= count;
    }

    private void breakResource(BlockPos pos) {
        if (!companion.withinWorkArea(pos) || !approach(pos)) { return; }
        if (!pos.equals(breaking)) { breaking = pos.toImmutable(); breakProgress = 0; }
        BlockState state = companion.getWorld().getBlockState(pos);
        if (state.isAir()) { breaking = null; return; }
        if (!companion.prepareToolFor(state)) { return; }
        if (state.isToolRequired() && !companion.canHarvest(state)) { return; }
        float speed = Math.max(1, companion.getMainHandStack().getMiningSpeedMultiplier(state));
        int ticks = Math.max(1, (int) Math.ceil(Math.max(0.05F, state.getHardness(companion.getWorld(), pos)) * 30 / speed));
        companion.swingHand(Hand.MAIN_HAND);
        companion.playMiningEffects(pos, state);
        // This goal works every six ticks between actions.
        breakProgress += 6;
        if (breakProgress >= ticks) {
            companion.harvestBlock(pos);
            breaking = null;
        }
    }

    private boolean approach(BlockPos target) {
        if (companion.squaredDistanceTo(Vec3d.ofCenter(target)) <= 9.0) {
            companion.getNavigation().stop();
            companion.getLookControl().lookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
            return true;
        }
        if (--repath > 0) { return false; }
        repath = 3;
        BlockPos best = null;
        double distance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.iterate(target.add(-2, -1, -2), target.add(2, 2, 2))) {
            if (!companion.withinWorkArea(pos) || pos.toBottomCenterPos().squaredDistanceTo(Vec3d.ofCenter(target)) > 4
                    || !companion.getWorld().getBlockState(pos).isAir() || !companion.getWorld().getBlockState(pos.up()).isAir()
                    || !companion.getWorld().getBlockState(pos.down()).isSolidBlock(companion.getWorld(), pos.down())
                    || CompanionEntity.hasLavaNeighbor(companion.getWorld(), pos)) { continue; }
            double next = companion.squaredDistanceTo(Vec3d.ofBottomCenter(pos));
            if (next < distance) {
                var path = companion.getNavigation().findPathTo(pos, 0);
                if (path != null && path.reachesTarget()) { best = pos.toImmutable(); distance = next; }
            }
        }
        if (best != null) {
            companion.getNavigation().startMovingTo(best.getX() + 0.5, best.getY(), best.getZ() + 0.5, 1.1);
        } else {
            companion.getNavigation().startMovingTo(target.getX() + 0.5, target.getY() + 1.0, target.getZ() + 0.5, 1.1);
        }
        return false;
    }

    /** Unrestricted movement to any water source so the NPC can scoop water anywhere. */
    private boolean approachWater(BlockPos water) {
        if (companion.squaredDistanceTo(Vec3d.ofCenter(water)) <= 16.0) {
            companion.getNavigation().stop();
            companion.getLookControl().lookAt(water.getX() + 0.5, water.getY() + 0.5, water.getZ() + 0.5);
            return true;
        }
        if (--repath > 0) { return false; }
        repath = 3;
        BlockPos best = null;
        double distance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.iterate(water.add(-2, -1, -2), water.add(2, 2, 2))) {
            if (!companion.getWorld().getBlockState(pos).isAir()
                    || !companion.getWorld().getBlockState(pos.up()).isAir()
                    || !companion.getWorld().getBlockState(pos.down()).isSolidBlock(companion.getWorld(), pos.down())
                    || CompanionEntity.hasLavaNeighbor(companion.getWorld(), pos)) { continue; }
            double next = companion.squaredDistanceTo(Vec3d.ofBottomCenter(pos));
            if (next < distance) {
                best = pos.toImmutable();
                distance = next;
            }
        }
        if (best != null) {
            companion.getNavigation().startMovingTo(best.getX() + 0.5, best.getY(), best.getZ() + 0.5, 1.15);
        } else {
            companion.getNavigation().startMovingTo(water.getX() + 0.5, water.getY() + 1.0, water.getZ() + 0.5, 1.15);
        }
        return false;
    }

    /** Finds the nearest still water block anywhere within radius (free of work-area limits). */
    private BlockPos findWaterAnywhere(ServerWorld world, int radius) {
        BlockPos origin = companion.getBlockPos();
        BlockPos best = null;
        double distance = (double) radius * radius;
        for (BlockPos pos : BlockPos.iterate(origin.add(-radius, -12, -radius), origin.add(radius, 12, radius))) {
            if (!world.isChunkLoaded(pos) || CompanionEntity.hasLavaNeighbor(world, pos)) { continue; }
            var fluid = world.getFluidState(pos);
            if (!fluid.isIn(FluidTags.WATER) || !fluid.isStill()) { continue; }
            double next = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (next < distance) {
                best = pos.toImmutable();
                distance = next;
            }
        }
        return best;
    }

    private BlockPos findAroundPlotOrSelf(Predicate<BlockState> predicate, int radius, boolean visible) {
        return findAroundPlotOrSelf(predicate, radius, visible, pos -> true);
    }

    private BlockPos findAroundPlotOrSelf(Predicate<BlockState> predicate, int radius, boolean visible,
                                          Predicate<BlockPos> extra) {
        BlockPos center = companion.getFarmCenter();
        if (center != null && companion.withinWorkArea(center)) {
            BlockPos bestInPlot = null;
            double bestDist = Double.MAX_VALUE;
            for (BlockPos pos : BlockPos.iterate(center.add(-3, -1, -3), center.add(3, 2, 3))) {
                if (!companion.withinWorkArea(pos) || !companion.getWorld().isChunkLoaded(pos)
                        || !predicate.test(companion.getWorld().getBlockState(pos))
                        || !extra.test(pos)) { continue; }
                double next = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
                if (next < bestDist) {
                    bestInPlot = pos.toImmutable();
                    bestDist = next;
                }
            }
            if (bestInPlot != null) {
                return bestInPlot;
            }
        }
        return find(predicate, radius, visible, extra);
    }

    private BlockPos findSeedGrass(int maxOwnerRadius) {
        BlockPos anchor = companion.getFarmCenter() != null ? companion.getFarmCenter() : companion.getBlockPos();
        BlockPos best = null;
        double bestDist = (double) maxOwnerRadius * maxOwnerRadius;
        int scan = Math.min(24, maxOwnerRadius);
        for (BlockPos pos : BlockPos.iterate(anchor.add(-scan, -4, -scan), anchor.add(scan, 4, scan))) {
            if (!companion.withinWorkArea(pos) || !withinOwnerRadius(pos, maxOwnerRadius)
                    || !companion.getWorld().isChunkLoaded(pos)
                    || !isGrassOrFern(companion.getWorld().getBlockState(pos))
                    || CompanionEntity.hasLavaNeighbor(companion.getWorld(), pos)) { continue; }
            double next = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (next < bestDist) {
                best = pos.toImmutable();
                bestDist = next;
            }
        }
        return best;
    }

    private static boolean isGrassOrFern(BlockState state) {
        return state.isOf(Blocks.SHORT_GRASS) || state.isOf(Blocks.TALL_GRASS)
                || state.isOf(Blocks.FERN) || state.isOf(Blocks.LARGE_FERN);
    }

    private boolean withinOwnerRadius(BlockPos pos, double maxRadius) {
        var owner = companion.getOwner();
        if (owner == null) { return true; }
        return pos.isWithinDistance(owner.getBlockPos(), maxRadius);
    }

    private BlockPos find(Predicate<BlockState> predicate, int radius, boolean visible) {
        return find(predicate, radius, visible, pos -> true);
    }
    private BlockPos find(Predicate<BlockState> predicate, int radius, boolean visible, Predicate<BlockPos> extra) {
        BlockPos origin = companion.getBlockPos();
        BlockPos best = null;
        double distance = radius * radius;
        for (BlockPos pos : BlockPos.iterate(origin.add(-radius, -5, -radius), origin.add(radius, 5, radius))) {
            if (!companion.withinWorkArea(pos) || !companion.getWorld().isChunkLoaded(pos)
                    || (visible && pos.equals(origin.down())) || !predicate.test(companion.getWorld().getBlockState(pos))
                    || !extra.test(pos) || CompanionEntity.hasLavaNeighbor(companion.getWorld(), pos)) { continue; }
            double next = companion.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (next < distance && (!visible || companion.canSeeWorkBlock(pos,
                    net.minecraft.world.RaycastContext.ShapeType.OUTLINE))) { best = pos.toImmutable(); distance = next; }
        }
        return best;
    }

    private BlockPos findPlot() {
        BlockPos origin = companion.getBlockPos().down();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos center : BlockPos.iterate(origin.add(-20, -3, -20), origin.add(20, 3, 20))) {
            if (center.getSquaredDistance(origin) < 4 || !withinOwnerRadius(center, 28.0)) { continue; }
            boolean valid = true;
            for (BlockPos pos : BlockPos.iterate(center.add(-2, 0, -2), center.add(2, 0, 2))) {
                BlockState above = companion.getWorld().getBlockState(pos.up());
                if (!companion.withinWorkArea(pos) || !withinOwnerRadius(pos, 30.0)
                        || !soil(companion.getWorld().getBlockState(pos))
                        || !(above.isAir() || isGrassOrFern(above))
                        || !companion.getWorld().getBlockState(pos.up(2)).isAir()
                        || !companion.getWorld().getBlockState(center.down()).isSolidBlock(companion.getWorld(), center.down())) {
                    valid = false; break;
                }
            }
            if (valid) {
                double dist = center.getSquaredDistance(origin);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = center.toImmutable();
                }
            }
        }
        return best;
    }

    private BlockPos findPlace() {
        BlockPos feet = companion.getBlockPos();
        for (Direction direction : Direction.Type.HORIZONTAL) {
            BlockPos pos = feet.offset(direction, 2);
            if (companion.withinWorkArea(pos) && companion.getWorld().getBlockState(pos).isAir()
                    && companion.getWorld().getBlockState(pos.down()).isSolidBlock(companion.getWorld(), pos.down())) {
                return pos;
            }
        }
        return null;
    }
    private static boolean soil(BlockState state) {
        return state.isOf(Blocks.GRASS_BLOCK) || state.isOf(Blocks.DIRT) || state.isOf(Blocks.ROOTED_DIRT)
                || state.isOf(Blocks.FARMLAND);
    }
    private void notifyMissing(String vi, String en) {
        if (companion.getWorld().getTime() >= messageAt) {
            messageAt = companion.getWorld().getTime() + 600;
            CompanionDialogue.say(companion, vi, en);
        }
    }
}
