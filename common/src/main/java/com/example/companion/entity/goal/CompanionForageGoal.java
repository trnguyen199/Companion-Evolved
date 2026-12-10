package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionDialogue;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CaveVines;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

/**
 * When hungry and out of food:
 * 1. Crafts bread from wheat or cooks raw meat in a furnace if already carried.
 * 2. Asks the owner for food; if unanswered after 10s (200 ticks), harvests nearby
 *    berry bushes / fruit / mature crops or hunts food animals and cooks the meat.
 */
public final class CompanionForageGoal extends Goal {
    private final CompanionEntity companion;
    private final Map<BlockPos, Long> skipUntil = new HashMap<>();
    private BlockPos target;
    private AnimalEntity huntTarget;
    private int scanCooldown;
    private int repathCooldown;
    private int approachTicks;
    private int attackCooldown;

    public CompanionForageGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (companion.getWorkMode() == CompanionMode.STAY || companion.getHunger() > 10
                || companion.hasTask() || companion.getHazardCooldown() > 0
                || companion.isSleeping() || companion.isFleeing() || companion.getTarget() != null) {
            return false;
        }
        if (tryPrepareCarriedFood()) {
            return false;
        }
        if (companion.hasFood()) {
            return false;
        }
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        scanCooldown = 20;
        target = findFoodBlock();
        if (target != null) {
            huntTarget = null;
            return true;
        }
        long now = companion.getWorld().getTime();
        if (companion.getFoodAskedAt() < 0 || now - companion.getFoodAskedAt() > 2400L) {
            CompanionDialogue.askFood(companion);
            return false;
        }
        if (!companion.isFoodForageReady()) {
            return false;
        }
        huntTarget = findFoodAnimal();
        return huntTarget != null;
    }

    @Override
    public boolean shouldContinue() {
        if (companion.getHunger() > 12 || companion.getWorkMode() == CompanionMode.STAY) {
            return false;
        }
        if (tryPrepareCarriedFood() || companion.hasFood()) {
            return false;
        }
        if (target != null) {
            BlockState state = companion.getWorld().getBlockState(target);
            return isForageableBlock(state)
                    && companion.squaredDistanceTo(Vec3d.ofCenter(target)) < 24.0 * 24.0;
        }
        if (huntTarget != null) {
            return huntTarget.isAlive() && !huntTarget.isRemoved()
                    && companion.squaredDistanceTo(huntTarget) < 32.0 * 32.0;
        }
        return false;
    }

    @Override
    public void start() {
        repathCooldown = 0;
        approachTicks = 0;
        attackCooldown = 0;
    }

    @Override
    public void tick() {
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        collectNearbyFoodDrops();
        if (tryPrepareCarriedFood()) {
            target = null;
            huntTarget = null;
            return;
        }
        if (target != null) {
            tickBlockForage();
            return;
        }
        if (huntTarget != null) {
            tickAnimalHunt();
        }
    }

    private void tickBlockForage() {
        double distanceSquared = companion.squaredDistanceTo(Vec3d.ofCenter(target));
        if (distanceSquared <= 4.0) {
            companion.getNavigation().stop();
            BlockState state = companion.getWorld().getBlockState(target);
            if (state.isOf(Blocks.SWEET_BERRY_BUSH) && state.get(SweetBerryBushBlock.AGE) >= 2) {
                int count = state.get(SweetBerryBushBlock.AGE) == 3 ? 3 : 2;
                companion.getWorld().setBlockState(target, state.with(SweetBerryBushBlock.AGE, 1), Block.NOTIFY_ALL);
                companion.giveItem(new ItemStack(Items.SWEET_BERRIES, count));
                companion.swingHand(Hand.MAIN_HAND);
            } else if (CaveVines.hasBerries(state)) {
                // CaveVines.pickBerries already drops the glow berry in the world;
                // collect it instead of duplicating an extra stack.
                CaveVines.pickBerries(companion, state, companion.getWorld(), target);
                collectNearbyFoodDrops();
                companion.swingHand(Hand.MAIN_HAND);
            } else {
                companion.harvestBlock(target);
                tryPrepareCarriedFood();
            }
            target = null;
            return;
        }
        if (++approachTicks > 240) {
            skipUntil.put(target, companion.getWorld().getTime() + 200);
            target = null;
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 10;
            companion.getNavigation().startMovingTo(target.getX() + 0.5, target.getY(),
                    target.getZ() + 0.5, 1.15);
        }
    }

    private void tickAnimalHunt() {
        if (huntTarget == null || !huntTarget.isAlive()) {
            collectNearbyFoodDrops();
            tryPrepareCarriedFood();
            huntTarget = null;
            return;
        }
        double distSq = companion.squaredDistanceTo(huntTarget);
        companion.getLookControl().lookAt(huntTarget, 30.0F, 30.0F);
        if (distSq <= 6.25) {
            companion.getNavigation().stop();
            if (attackCooldown <= 0) {
                attackCooldown = 15;
                if (!companion.holdsSword()) {
                    companion.ensureSword();
                }
                companion.tryAttack(huntTarget);
                if (!huntTarget.isAlive()) {
                    collectNearbyFoodDrops();
                    tryPrepareCarriedFood();
                    huntTarget = null;
                }
            }
            return;
        }
        if (++approachTicks > 300) {
            huntTarget = null;
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 10;
            companion.getNavigation().startMovingTo(huntTarget, 1.2);
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        target = null;
        huntTarget = null;
    }

    private boolean tryPrepareCarriedFood() {
        if (companion.countItem(Items.WHEAT) >= 3) {
            companion.takeItems(Items.WHEAT, 3);
            companion.giveItem(new ItemStack(Items.BREAD, 1));
            return true;
        }
        return cookRawMeat();
    }

    private boolean cookRawMeat() {
        Item[][] meats = {
                {Items.BEEF, Items.COOKED_BEEF},
                {Items.PORKCHOP, Items.COOKED_PORKCHOP},
                {Items.MUTTON, Items.COOKED_MUTTON},
                {Items.CHICKEN, Items.COOKED_CHICKEN},
                {Items.RABBIT, Items.COOKED_RABBIT},
                {Items.COD, Items.COOKED_COD},
                {Items.SALMON, Items.COOKED_SALMON},
                {Items.POTATO, Items.BAKED_POTATO}
        };
        for (Item[] pair : meats) {
            int rawCount = companion.countItem(pair[0]);
            if (rawCount <= 0) {
                continue;
            }
            boolean hasFurnace = companion.hasItem(Items.FURNACE) || companion.hasItem(Items.SMOKER)
                    || companion.findNearestBlock(8, 4, state -> state.isOf(Blocks.FURNACE) || state.isOf(Blocks.SMOKER)) != null;
            if (!hasFurnace && companion.countMatching(stack -> stack.isOf(Items.COBBLESTONE) || stack.isOf(Items.COBBLED_DEEPSLATE)) >= 8) {
                companion.removeMatching(stack -> stack.isOf(Items.COBBLESTONE) || stack.isOf(Items.COBBLED_DEEPSLATE), 8);
                companion.giveItem(new ItemStack(Items.FURNACE));
                hasFurnace = true;
            }
            if (!hasFurnace) {
                continue;
            }
            // Cook the raw meat using available fuel
            boolean hasFuel = companion.countItem(Items.COAL) > 0
                    || companion.countItem(Items.CHARCOAL) > 0
                    || companion.countMatching(stack -> stack.isIn(ItemTags.PLANKS)) > 0;
            if (!hasFuel) {
                continue;
            }
            int toCook = Math.min(rawCount, 4);
            companion.takeItems(pair[0], toCook);
            if (companion.countItem(Items.COAL) > 0) {
                companion.takeItems(Items.COAL, 1);
            } else if (companion.countItem(Items.CHARCOAL) > 0) {
                companion.takeItems(Items.CHARCOAL, 1);
            } else if (companion.countMatching(stack -> stack.isIn(ItemTags.PLANKS)) > 0) {
                companion.removeMatching(stack -> stack.isIn(ItemTags.PLANKS), 1);
            }
            companion.giveItem(new ItemStack(pair[1], toCook));
            if (companion.getWorld() instanceof ServerWorld world) {
                world.playSound(null, companion.getX(), companion.getY(), companion.getZ(),
                        SoundEvents.BLOCK_FURNACE_FIRE_CRACKLE, SoundCategory.BLOCKS, 0.7F, 1.0F);
            }
            return true;
        }
        return false;
    }

    private void collectNearbyFoodDrops() {
        if (!(companion.getWorld() instanceof ServerWorld world)) {
            return;
        }
        for (ItemEntity item : world.getEntitiesByClass(ItemEntity.class,
                companion.getBoundingBox().expand(4.0),
                entity -> entity.isAlive() && !entity.isRemoved() && !entity.getStack().isEmpty())) {
            ItemStack remainder = companion.addToInventory(item.getStack().copy());
            if (remainder.isEmpty()) {
                item.discard();
            } else {
                item.setStack(remainder);
            }
        }
    }

    private AnimalEntity findFoodAnimal() {
        if (!(companion.getWorld() instanceof ServerWorld world) || !companion.getWorkMode().fights()) {
            return null;
        }
        BlockPos pen = companion.getRanchPenPos();
        return world.getEntitiesByClass(AnimalEntity.class,
                        companion.getBoundingBox().expand(24.0),
                        animal -> animal.isAlive() && !animal.isBaby()
                                && (animal instanceof CowEntity || animal instanceof PigEntity
                                || animal instanceof SheepEntity || animal instanceof ChickenEntity
                                || animal instanceof RabbitEntity)
                                && (pen == null || animal.getBlockPos().getSquaredDistance(pen) > 36.0))
                .stream()
                .min(Comparator.comparingDouble(companion::squaredDistanceTo))
                .orElse(null);
    }

    private static boolean isForageableBlock(BlockState state) {
        if (CompanionEntity.isMatureCrop(state) || state.isOf(Blocks.MELON)) {
            return true;
        }
        if (state.isOf(Blocks.SWEET_BERRY_BUSH) && state.get(SweetBerryBushBlock.AGE) >= 2) {
            return true;
        }
        return CaveVines.hasBerries(state);
    }

    private BlockPos findFoodBlock() {
        BlockPos origin = companion.getBlockPos();
        long now = companion.getWorld().getTime();
        BlockPos.Mutable cursor = new BlockPos.Mutable();
        BlockPos best = null;
        double bestDistance = 16.0 * 16.0;
        for (int dx = -16; dx <= 16; dx++) {
            for (int dz = -16; dz <= 16; dz++) {
                if (dx * dx + dz * dz > 16 * 16) {
                    continue;
                }
                for (int dy = -6; dy <= 6; dy++) {
                    cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                    Long skip = skipUntil.get(cursor);
                    if (skip != null && skip > now) {
                        continue;
                    }
                    BlockState state = companion.getWorld().getBlockState(cursor);
                    if (!isForageableBlock(state)
                            || CompanionEntity.hasLavaNeighbor(companion.getWorld(), cursor)) {
                        continue;
                    }
                    double distance = companion.squaredDistanceTo(Vec3d.ofCenter(cursor));
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = cursor.toImmutable();
                    }
                }
            }
        }
        return best;
    }
}
