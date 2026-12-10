package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

import java.util.EnumSet;

/** Collects dropped loot into the companion inventory, just like a player would. */
public final class CompanionPickupGoal extends Goal {
    private final CompanionEntity companion;
    private ItemEntity target;
    private int scanCooldown;
    private int repathCooldown;

    public CompanionPickupGoal(CompanionEntity companion) {
        this.companion = companion;
        setControls(EnumSet.of(Goal.Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (scanCooldown > 0) {
            scanCooldown--;
            return false;
        }
        if (companion.getHazardCooldown() > 0 || companion.isSitting()
                || companion.isSleeping() || companion.isFleeing()
                || companion.getTarget() != null
                || companion.getWorkMode() == com.example.companion.entity.CompanionMode.STAY) {
            return false;
        }
        scanCooldown = 10;
        target = findNearestItem();
        return target != null;
    }

    @Override
    public boolean shouldContinue() {
        return target != null && target.isAlive() && !target.isRemoved()
                && !companion.isSitting() && !companion.isSleeping()
                && !companion.isFleeing() && companion.getTarget() == null
                && companion.getHazardCooldown() <= 0
                && companion.getWorkMode() != com.example.companion.entity.CompanionMode.STAY
                && companion.squaredDistanceTo(target) < 16.0 * 16.0
                && companion.canAccept(target.getStack());
    }

    @Override
    public void start() {
        repathCooldown = 0;
    }

    @Override
    public void tick() {
        if (target == null) {
            return;
        }
        if (target.cannotPickup() && isOwnerThrown(target)) {
            // Items the owner throws have a pickup delay; grab them right away.
            target.setPickupDelay(0);
        }
        if (companion.squaredDistanceTo(target) <= 2.25) {
            ItemStack stack = target.getStack().copy();
            ItemStack remainder = companion.addToInventory(stack);
            if (remainder.isEmpty()) {
                target.discard();
            } else {
                target.setStack(remainder);
            }
            target = null;
            return;
        }
        if (--repathCooldown <= 0) {
            repathCooldown = 10;
            companion.getNavigation().startMovingTo(target, 1.15);
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        target = null;
    }

    private ItemEntity findNearestItem() {
        ItemEntity nearest = null;
        double best = 10.0 * 10.0;
        for (ItemEntity item : companion.getWorld().getEntitiesByClass(ItemEntity.class,
                companion.getBoundingBox().expand(10.0),
                item -> item.isAlive() && !item.isRemoved() && !item.isOnFire()
                        && !CompanionEntity.hasLavaNeighbor(companion.getWorld(), item.getBlockPos())
                        && companion.withinWorkArea(item.getBlockPos())
                        && (!item.cannotPickup() || isOwnerThrown(item))
                        && !item.getStack().isEmpty()
                        && companion.canAccept(item.getStack()))) {
            double distance = companion.squaredDistanceTo(item);
            if (distance < best) {
                best = distance;
                nearest = item;
            }
        }
        return nearest;
    }

    /** True when this drop came from the companion's own owner. */
    private boolean isOwnerThrown(ItemEntity item) {
        PlayerEntity owner = companion.getOwner();
        return owner != null && item.getOwner() != null
                && item.getOwner().equals(owner.getUuid());
    }
}
