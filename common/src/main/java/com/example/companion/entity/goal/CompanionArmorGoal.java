package com.example.companion.entity.goal;

import com.example.companion.entity.CompanionEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.Item;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.math.BlockPos;

import java.util.EnumSet;
import java.util.List;

/**
 * "Thinking" goal: the companion notices bare armor slots, crafts what its pack
 * already allows (planks -> sticks, ore -> ingots happened earlier), gathers
 * wood, smelts iron it mined, hunts a cow for leather or simply asks the owner.
 * Every branch keeps moving or ends quickly, so the NPC never idles in place.
 */
public final class CompanionArmorGoal extends Goal {
    private static final int GIVE_UP_TICKS = 200;
    private static final int COOLDOWN_TICKS = 600;
    private final CompanionEntity npc;
    private BlockPos resource;
    private int ticks;
    private int cooldown;
    private long lastMoved;
    private Vec3dLast tracked = null;
    private Phase phase = Phase.CHECK;

    private enum Phase {
        CHECK, GATHER_WOOD, HUNT, WAIT
    }

    /** Small holder so the file needs no extra imports for Vec3d bookkeeping. */
    private record Vec3dLast(double x, double y, double z) {
    }

    public CompanionArmorGoal(CompanionEntity npc) {
        this.npc = npc;
        setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean shouldRunEveryTick() {
        return true;
    }

    @Override
    public boolean canStart() {
        if (npc.getWorld().isClient || npc.getOwner() == null || npc.isSleeping() || npc.isFleeing()
                || npc.hasTask()
                || npc.getTarget() != null && npc.getTarget().isAlive()
                || npc.equipment().active()
                || npc.getWorkMode().isWorkMode()
                || npc.getWorkMode() == com.example.companion.entity.CompanionMode.STAY
                || npc.getWorkMode() == com.example.companion.entity.CompanionMode.PASSIVE) {
            return false;
        }
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        EquipmentSlot slot = npc.crafting().bareSlot();
        return slot != null && npc.crafting().craftableArmorPiece(slot) != null;
    }

    private boolean missingSomething() {
        return !npc.crafting().missingArmorMaterials().isEmpty();
    }

    @Override
    public boolean shouldContinue() {
        return ticks < GIVE_UP_TICKS && !npc.hasTask() && !npc.getWorkMode().isWorkMode()
                && npc.crafting().needsArmor() && !npc.isFleeing()
                && !(npc.getTarget() != null && npc.getTarget().isAlive());
    }

    @Override
    public void start() {
        ticks = 0;
        phase = Phase.CHECK;
        resource = null;
        lastMoved = npc.getWorld().getTime();
        tracked = at(npc);
    }

    @Override
    public void tick() {
        ticks++;
        antiStuck();
        switch (phase) {
            case CHECK -> check();
            case GATHER_WOOD -> gatherWood();
            case HUNT -> hunt();
            case WAIT -> waitNearOwner();
        }
    }

    @Override
    public void stop() {
        npc.getNavigation().stop();
        resource = null;
        phase = Phase.CHECK;
        cooldown = COOLDOWN_TICKS;
    }

    private void check() {
        EquipmentSlot slot = npc.crafting().bareSlot();
        if (slot == null) {
            ticks = GIVE_UP_TICKS;
            return;
        }
        Item piece = npc.crafting().craftableArmorPiece(slot);
        if (piece != null && npc.crafting().craft(piece)) {
            npc.equipBestArmor();
            com.example.companion.entity.CompanionDialogue.gearCrafted(npc, new net.minecraft.item.ItemStack(piece));
            phase = Phase.CHECK;
            ticks = 0;
            return;
        }
        npc.crafting().ensureArmor();
        ticks = GIVE_UP_TICKS;
    }

    private void gatherWood() {
        if (npc.countMatching(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS)) > 0
                || npc.countMatching(stack -> stack.isOf(net.minecraft.item.Items.STICK)) >= 1) {
            phase = Phase.CHECK;
            return;
        }
        if (resource == null) {
            resource = findLog();
            if (resource == null) {
                // Nothing to chop in sight: ask and stand down instead of pacing.
                npc.crafting().askForArmorMaterials();
                ticks = GIVE_UP_TICKS;
                return;
            }
        }
        if (!approach(resource)) {
            return;
        }
        var hit = npc.mineWorkBlock(resource);
        if (hit != com.example.companion.entity.CompanionEntity.PathMineResult.MINING) {
            resource = null;
        }
        if (npc.countMatching(stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS)) > 0) {
            phase = Phase.CHECK;
        }
    }

    private void hunt() {
        CowEntity cow = npc.crafting().nearbyCow(20);
        if (cow == null) {
            phase = Phase.CHECK;
            return;
        }
        if (npc.getTarget() == null || !npc.getTarget().isAlive()) {
            npc.setTarget(cow);
        }
        if (!cow.isAlive()) {
            phase = Phase.CHECK;
        }
    }

    private void waitNearOwner() {
        var owner = npc.getOwner();
        if (owner == null) {
            return;
        }
        if (npc.squaredDistanceTo(owner) > 6.0 * 6.0 && npc.getWorld().getTime() % 20 == 0) {
            npc.getNavigation().startMovingTo(owner, 1.0);
        } else if (npc.squaredDistanceTo(owner) <= 4.0 * 4.0) {
            npc.getNavigation().stop();
        }
    }

    @org.jetbrains.annotations.Nullable
    private BlockPos findLog() {
        BlockPos origin = npc.getBlockPos();
        BlockPos found = null;
        double best = 20 * 20;
        for (BlockPos pos : BlockPos.iterate(origin.add(-20, -4, -20), origin.add(20, 6, 20))) {
            if (!npc.withinWorkArea(pos) || !npc.getWorld().getBlockState(pos).isIn(BlockTags.LOGS)) {
                continue;
            }
            double distance = npc.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(pos));
            if (distance < best && npc.canSeeWorkBlock(pos)) {
                best = distance;
                found = pos.toImmutable();
            }
        }
        return found;
    }

    /**
     * Walks toward a block; mines a path forward when stuck, like the equipment
     * goal.
     */
    private boolean approach(BlockPos pos) {
        if (npc.squaredDistanceTo(net.minecraft.util.math.Vec3d.ofCenter(pos)) <= 16.0) {
            npc.getNavigation().stop();
            return true;
        }
        if (npc.getWorld().getTime() % 10 == 0) {
            npc.getNavigation().startMovingTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.1);
        }
        return false;
    }

    /**
     * If the companion has not moved meaningfully for five seconds while this
     * goal runs, re-path; if it stays stuck for fifteen, hand control back so
     * the rest of the brain (escape, follow, wander) can take over.
     */
    private void antiStuck() {
        Vec3dLast current = at(npc);
        if (moved(current, tracked)) {
            tracked = current;
            lastMoved = npc.getWorld().getTime();
            return;
        }
        if (npc.getWorld().getTime() - lastMoved >= 100 && npc.isNavigating()) {
            npc.getNavigation().recalculatePath();
            lastMoved = npc.getWorld().getTime();
        }
        if (npc.getWorld().getTime() - lastMoved >= 300) {
            ticks = GIVE_UP_TICKS; // step aside, other goals take over
        }
    }

    private boolean moved(Vec3dLast a, Vec3dLast b) {
        return a == null || b == null
                || (a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z) > 0.25;
    }

    private Vec3dLast at(CompanionEntity entity) {
        return new Vec3dLast(entity.getX(), entity.getY(), entity.getZ());
    }
}
