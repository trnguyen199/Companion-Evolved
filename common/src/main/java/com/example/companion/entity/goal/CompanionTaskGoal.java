package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionDialogue;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionSeekBlocks;
import com.example.companion.entity.CompanionTask;
import com.example.companion.entity.ToolKind;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.EnumSet;

/**
 * Runs the extra jobs: patrol, guard, explore, seek a block or flower, walk home,
 * sort a chest and smelt ore. Combat always pre-empts these jobs.
 */
public final class CompanionTaskGoal extends Goal {
    private static final int SEEK_RADIUS = 32;
    private static final int SEEK_HEIGHT = 12;

    private final CompanionEntity companion;
    private BlockPos target;
    private int repathCooldown;
    private int scanCooldown;
    private int wanderCooldown;
    private int breakProgress;
    private int breakTicks = 20;
    private int swingCooldown;
    private int effectCooldown;
    private int failedScans;
    private int collected;
    private int smeltCooldown;
    private int smelted;
    private boolean containerHandled;

    public CompanionTaskGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorld().isClient) {
            return false;
        }
        CompanionTask task = companion.getTask();
        if (task == CompanionTask.NONE || task == CompanionTask.SLEEP || task == CompanionTask.STORE_RESOURCES
                || !companion.ownerIsNearby() || companion.getTarget() != null
                || companion.isFleeing() || companion.isSleeping()) {
            return false;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        switch (task) {
            case PATROL, GUARD, EXPLORE -> {
                if (companion.getTaskAnchor() == null) {
                    companion.setTaskAnchor(companion.getHomePos() != null
                            ? companion.getHomePos() : companion.getBlockPos());
                }
                wanderCooldown = 0;
                return true;
            }
            case SEEK -> {
                scanCooldown = 5;
                target = findSeekTarget();
                if (target == null) {
                    failedScans++;
                    if (failedScans >= 5) {
                        announce("Tôi không tìm thấy mục tiêu quanh đây.", "I cannot find that nearby.");
                        companion.clearTask();
                        failedScans = 0;
                    }
                    return false;
                }
                failedScans = 0;
                collected = 0;
                breakProgress = 0;
                scanCooldown = 0;
                return true;
            }
            case RETURN_HOME -> {
                if (companion.getHomePos() == null) {
                    announce("Tôi chưa có nhà để quay về.", "I do not have a home to return to.");
                    companion.clearTask();
                    return false;
                }
                target = companion.getHomePos();
                return true;
            }
            case CHEST -> {
                target = companion.findNearestBlock(16, 8, state ->
                        state.isOf(Blocks.CHEST) || state.isOf(Blocks.TRAPPED_CHEST)
                                || state.isOf(Blocks.BARREL));
                if (target == null) {
                    announce("Tôi không thấy rương nào gần đây.",
                            "I cannot see a chest nearby.");
                    companion.clearTask();
                    return false;
                }
                containerHandled = false;
                return true;
            }
            case FURNACE -> {
                target = companion.findNearestBlock(16, 8, state ->
                        state.isOf(Blocks.FURNACE));
                if (target == null) {
                    announce("Tôi không thấy lò nung nào gần đây.",
                            "I cannot see a furnace nearby.");
                    companion.clearTask();
                    return false;
                }
                smelted = 0;
                smeltCooldown = 0;
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public boolean shouldContinue() {
        CompanionTask task = companion.getTask();
        if (task == CompanionTask.NONE || task == CompanionTask.SLEEP || task == CompanionTask.STORE_RESOURCES
                || companion.getTarget() != null || companion.isFleeing() || companion.isSleeping()
                || !companion.ownerIsNearby()) {
            return false;
        }
        PlayerEntity owner = companion.getOwner();
        if (owner != null && companion.squaredDistanceTo(owner) > 128.0 * 128.0) {
            return false;
        }
        return true;
    }

    @Override
    public void start() {
        repathCooldown = 0;
        wanderCooldown = 0;
        breakProgress = 0;
        containerHandled = false;
    }

    @Override
    public void tick() {
        switch (companion.getTask()) {
            case PATROL -> tickPatrol(8);
            case GUARD -> tickGuard();
            case EXPLORE -> tickPatrol(64);
            case SEEK -> tickSeek();
            case RETURN_HOME -> tickReturnHome();
            case CHEST -> tickChest();
            case FURNACE -> tickFurnace();
            default -> {
            }
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        target = null;
        failedScans = 0;
    }

    // ------------------------------------------------------------------
    // Movement jobs
    // ------------------------------------------------------------------

    private void tickPatrol(int radius) {
        if (--wanderCooldown > 0) {
            return;
        }
        wanderCooldown = 80 + companion.getRandom().nextInt(80);
        PlayerEntity owner = companion.getOwner();
        BlockPos anchor = companion.getTaskAnchor();
        if (owner != null && companion.squaredDistanceTo(owner) > 40.0 * 40.0) {
            anchor = owner.getBlockPos();
        }
        if (anchor == null) {
            anchor = companion.getBlockPos();
        }
        BlockPos spot = findWalkableNear(anchor, radius);
        if (spot != null) {
            companion.getNavigation().startMovingTo(spot.getX() + 0.5, spot.getY(),
                    spot.getZ() + 0.5, 0.9);
        }
    }

    private void tickGuard() {
        BlockPos anchor = companion.getTaskAnchor();
        if (anchor == null) {
            anchor = companion.getBlockPos();
            companion.setTaskAnchor(anchor);
        }
        double distance = companion.squaredDistanceTo(Vec3d.ofCenter(anchor));
        if (distance > 9.0 && --repathCooldown <= 0) {
            repathCooldown = 20;
            companion.getNavigation().startMovingTo(anchor.getX() + 0.5, anchor.getY(),
                    anchor.getZ() + 0.5, 1.0);
        } else if (distance <= 9.0) {
            companion.getNavigation().stop();
            if (companion.age % 60 == 0) {
                float yaw = companion.getRandom().nextFloat() * 360.0F;
                companion.setYaw(yaw);
                companion.setHeadYaw(yaw);
            }
        }
    }

    private BlockPos findWalkableNear(BlockPos anchor, int radius) {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        for (int attempt = 0; attempt < 12; attempt++) {
            int dx = companion.getRandom().nextInt(radius * 2 + 1) - radius;
            int dz = companion.getRandom().nextInt(radius * 2 + 1) - radius;
            if (dx * dx + dz * dz > radius * radius) {
                continue;
            }
            BlockPos base = anchor.add(dx, 0, dz);
            for (int dy = 3; dy >= -4; dy--) {
                BlockPos floor = base.up(dy).down();
                BlockPos feet = base.up(dy);
                if (world.getBlockState(floor).isSolidBlock(world, floor)
                        && world.getBlockState(feet).isAir()
                        && world.getBlockState(feet.up()).isAir()
                        && !CompanionEntity.hasLavaNeighbor(world, feet)) {
                    return feet;
                }
            }
        }
        return null;
    }

    private void tickReturnHome() {
        BlockPos home = companion.getHomePos();
        if (home == null) {
            companion.clearTask();
            return;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(home)) < 6.0) {
            companion.getNavigation().stop();
            companion.clearTask();
            announce("Tôi đã về tới nhà.", "I am home now.");
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 20;
            companion.getNavigation().startMovingTo(home.getX() + 0.5, home.getY(),
                    home.getZ() + 0.5, 1.1);
        }
    }

    // ------------------------------------------------------------------
    // Seeking and harvesting a specific block, flower or logs
    // ------------------------------------------------------------------

    private void tickSeek() {
        if (target == null || !matchesSeek(companion.getWorld().getBlockState(target), target)) {
            target = null;
            if (--scanCooldown > 0) {
                return;
            }
            scanCooldown = 20;
            target = findSeekTarget();
            if (target == null) {
                if (++failedScans >= 4) {
                    if (collected > 0) {
                        announce("Tôi đã lấy được " + collected + " mục tiêu.",
                                "I collected " + collected + " target blocks.");
                    } else {
                        announce("Tôi không còn mục tiêu nào quanh đây.",
                                "I cannot find any more of those nearby.");
                    }
                    companion.clearTask();
                    failedScans = 0;
                }
                return;
            }
            failedScans = 0;
            breakProgress = 0;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(target)) > 16.0) {
            if (--repathCooldown <= 0) {
                repathCooldown = 10;
                companion.getNavigation().startMovingTo(target.getX() + 0.5, target.getY(),
                        target.getZ() + 0.5, 1.15);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(target.getX() + 0.5, target.getY() + 0.5,
                target.getZ() + 0.5);
        BlockState targetState = companion.getWorld().getBlockState(target);
        if (!companion.prepareToolFor(targetState) || !companion.canHarvest(targetState)) {
            companion.markUnbreakable(target, 100);
            target = null;
            scanCooldown = 20;
            breakProgress = 0;
            return;
        }
        breakTicks = breakTicksFor(targetState, target);
        if (--swingCooldown <= 0) {
            swingCooldown = 4;
            companion.swingHand(Hand.MAIN_HAND);
        }
        if (--effectCooldown <= 0) {
            effectCooldown = 6;
            companion.playMiningEffects(target, targetState);
        }
        if (++breakProgress >= breakTicks) {
            if (!companion.harvestBlock(target)) {
                // Give up on this block (remembered as unbreakable) instead of
                // standing here swinging forever.
                companion.markUnbreakable(target);
                target = null;
                scanCooldown = 20;
                breakProgress = 0;
                return;
            }
            collected++;
            breakProgress = 0;
            target = null;
            scanCooldown = 0;
            failedScans = 0;
        }
    }

    private BlockPos findSeekTarget() {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return null;
        }
        BlockPos origin = companion.getBlockPos();
        BlockPos best = null;
        double bestDistance = (double) SEEK_RADIUS * SEEK_RADIUS;
        for (BlockPos pos : BlockPos.iterate(origin.add(-SEEK_RADIUS, -SEEK_HEIGHT, -SEEK_RADIUS),
                origin.add(SEEK_RADIUS, SEEK_HEIGHT, SEEK_RADIUS))) {
            BlockState state = world.getBlockState(pos);
            if (!matchesSeek(state, pos) || CompanionEntity.hasLavaNeighbor(world, pos)
                    || companion.isUnbreakable(pos)) {
                continue;
            }
            BlockPos candidate = pos.toImmutable();
            if (state.getBlock() instanceof TallPlantBlock
                    && world.getBlockState(candidate.down()).isOf(state.getBlock())) {
                candidate = candidate.down();
            }
            double distance = companion.squaredDistanceTo(Vec3d.ofCenter(candidate));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        if (best != null) {
            BlockState state = world.getBlockState(best);
            companion.prepareToolFor(state);
            breakTicks = breakTicksFor(state, best);
        }
        return best;
    }

    private boolean matchesSeek(BlockState state, BlockPos pos) {
        if (state.isAir() || state.getHardness(companion.getWorld(), pos) < 0) {
            return false;
        }
        return CompanionSeekBlocks.matches(companion.getSeekBlock(),
                companion.isSeekFlowers(), companion.isSeekLogs(), state);
    }

    private int breakTicksFor(BlockState state, BlockPos pos) {
        float hardness = state.getHardness(companion.getWorld(), pos);
        ItemStack tool = companion.getMainHandStack();
        float speed = Math.max(1.0F, tool.getMiningSpeedMultiplier(state));
        float multiplier = companion.canHarvest(state) ? 30.0F : 90.0F;
        return MathHelper.clamp((int) Math.ceil(Math.max(0.2F, hardness) * multiplier / speed),
                6, 180);
    }

    private static int pickaxeTierFor(Block block) {
        if (block == Blocks.OBSIDIAN) {
            return 3;
        }
        if (block == Blocks.DIAMOND_ORE || block == Blocks.DEEPSLATE_DIAMOND_ORE
                || block == Blocks.GOLD_ORE || block == Blocks.DEEPSLATE_GOLD_ORE
                || block == Blocks.REDSTONE_ORE || block == Blocks.DEEPSLATE_REDSTONE_ORE) {
            return 2;
        }
        if (block == Blocks.IRON_ORE || block == Blocks.DEEPSLATE_IRON_ORE
                || block == Blocks.COPPER_ORE || block == Blocks.DEEPSLATE_COPPER_ORE
                || block == Blocks.LAPIS_ORE || block == Blocks.DEEPSLATE_LAPIS_ORE) {
            return 1;
        }
        if (block == Blocks.STONE || block == Blocks.DEEPSLATE || block == Blocks.GRANITE
                || block == Blocks.DIORITE || block == Blocks.ANDESITE
                || block == Blocks.TUFF || block == Blocks.CALCITE
                || block == Blocks.COAL_ORE || block == Blocks.DEEPSLATE_COAL_ORE) {
            return 0;
        }
        return -1;
    }

    // ------------------------------------------------------------------
    // Chests and furnaces
    // ------------------------------------------------------------------

    private void tickChest() {
        if (target == null) {
            companion.clearTask();
            return;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(target)) > 9.0) {
            if (--repathCooldown <= 0) {
                repathCooldown = 20;
                companion.getNavigation().startMovingTo(target.getX() + 0.5, target.getY(),
                        target.getZ() + 0.5, 1.1);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().lookAt(target.getX() + 0.5, target.getY() + 0.5,
                target.getZ() + 0.5);
        if (containerHandled) {
            return;
        }
        containerHandled = true;
        Inventory chest = companion.getInventoryAt(target);
        if (chest == null) {
            announce("Cái rương này trống rỗng hoặc không mở được.",
                    "That chest is empty or cannot be opened.");
            companion.clearTask();
            return;
        }
        StringBuilder vi = new StringBuilder("Trong rương có: ");
        StringBuilder en = new StringBuilder("The chest contains: ");
        int shown = 0;
        int used = 0;
        for (int slot = 0; slot < chest.size(); slot++) {
            ItemStack stack = chest.getStack(slot);
            if (stack.isEmpty()) {
                continue;
            }
            used++;
            if (shown < 6) {
                if (shown > 0) {
                    vi.append(", ");
                    en.append(", ");
                }
                vi.append(CompanionDialogue.itemName(stack.getItem()).getString()).append(" ×").append(stack.getCount());
                en.append(CompanionDialogue.itemName(stack.getItem()).getString()).append(" x").append(stack.getCount());
                shown++;
            }
        }
        if (used == 0) {
            vi.append("không có gì");
            en.append("nothing");
        }
        int stored = depositExcessBlocks(chest);
        if (stored > 0) {
            vi.append(". Tôi cất thêm ").append(stored).append(" block thừa.");
            en.append(". I stored ").append(stored).append(" spare blocks.");
        } else {
            vi.append(".");
            en.append(".");
        }
        announce(vi.toString(), en.toString());
        companion.clearTask();
    }

    /** Moves building blocks beyond the first 32 into the chest. */
    private int depositExcessBlocks(Inventory chest) {
        return companion.storage().depositExcessBlocks(target);
    }

    private void tickFurnace() {
        if (target == null) {
            companion.clearTask();
            return;
        }
        if (companion.squaredDistanceTo(Vec3d.ofCenter(target)) > 9.0) {
            if (--repathCooldown <= 0) {
                repathCooldown = 20;
                companion.getNavigation().startMovingTo(target.getX() + 0.5, target.getY(),
                        target.getZ() + 0.5, 1.1);
            }
            return;
        }
        companion.getNavigation().stop();
        if (--smeltCooldown > 0) {
            return;
        }
        smeltCooldown = 40;
        ItemStack ore = takeOneOf(Items.RAW_IRON, Items.IRON_ORE,
                Items.DEEPSLATE_IRON_ORE, Items.RAW_GOLD, Items.GOLD_ORE,
                Items.DEEPSLATE_GOLD_ORE, Items.RAW_COPPER, Items.COPPER_ORE,
                Items.DEEPSLATE_COPPER_ORE);
        if (ore.isEmpty()) {
            finishSmelting("Tôi không còn quặng để nấu.", "I have no ore left to smelt.");
            return;
        }
        ItemStack fuel = takeOneOf(Items.COAL, Items.CHARCOAL);
        if (fuel.isEmpty()) {
            fuel = takeOnePlank();
        }
        if (fuel.isEmpty()) {
            companion.storeItem(ore);
            finishSmelting("Tôi cần than hoặc gỗ để nấu quặng.",
                    "I need coal or wood to smelt ore.");
            return;
        }
        Item oreItem = ore.getItem();
        Item result;
        if (oreItem == Items.RAW_GOLD || oreItem == Items.GOLD_ORE || oreItem == Items.DEEPSLATE_GOLD_ORE) {
            result = Items.GOLD_INGOT;
        } else if (oreItem == Items.RAW_COPPER || oreItem == Items.COPPER_ORE || oreItem == Items.DEEPSLATE_COPPER_ORE) {
            result = Items.COPPER_INGOT;
        } else {
            result = Items.IRON_INGOT;
        }
        ItemStack ingot = new ItemStack(result);
        companion.storeItem(ingot);
        companion.recordGathered(ingot);
        smelted++;
        if (companion.getWorld() instanceof ServerWorld world) {
            Vec3d center = Vec3d.ofCenter(target);
            world.playSound(null, center.x, center.y, center.z,
                    SoundEvents.BLOCK_FURNACE_FIRE_CRACKLE, SoundCategory.BLOCKS, 0.7F, 1.0F);
            world.spawnParticles(ParticleTypes.SMOKE, center.x, center.y + 1.0, center.z,
                    4, 0.15, 0.15, 0.15, 0.01);
        }
        companion.swingHand(Hand.MAIN_HAND, true);
    }

    private void finishSmelting(String vi, String en) {
        if (smelted > 0) {
            vi = vi + " Đã nấu " + smelted + " quặng.";
            en = en + " Smelted " + smelted + " ore.";
        }
        announce(vi, en);
        smelted = 0;
        companion.clearTask();
    }

    /** Removes one plank of any wood type from the pack, or returns empty. */
    private ItemStack takeOnePlank() {
        var inventory = companion.getCompanionInventory();
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (!stack.isEmpty() && stack.isIn(net.minecraft.registry.tag.ItemTags.PLANKS)) {
                return inventory.removeStack(slot, 1);
            }
        }
        return ItemStack.EMPTY;
    }

    /** Removes one item from the first matching stack, or returns an empty stack. */
    private ItemStack takeOneOf(Item... candidates) {
        var inventory = companion.getCompanionInventory();
        for (int slot = 0; slot < inventory.size(); slot++) {
            ItemStack stack = inventory.getStack(slot);
            if (stack.isEmpty()) {
                continue;
            }
            for (Item candidate : candidates) {
                if (stack.isOf(candidate)) {
                    return inventory.removeStack(slot, 1);
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private void announce(String vi, String en) {
        CompanionDialogue.say(companion, vi, en);
    }
}
