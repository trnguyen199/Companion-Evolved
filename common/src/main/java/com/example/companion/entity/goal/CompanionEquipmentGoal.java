package com.example.companion.entity.goal;

import com.example.companion.entity.*;
import net.minecraft.entity.ai.goal.Goal;
import java.util.EnumSet;

/** Preparation runs before work; chest collection and combat can temporarily take over. */
public final class CompanionEquipmentGoal extends Goal {
    private final CompanionEntity npc;
    private int rodCheckCooldown;
    public CompanionEquipmentGoal(CompanionEntity npc) { this.npc = npc; setControls(EnumSet.of(Control.MOVE, Control.LOOK)); }
    @Override public boolean shouldRunEveryTick() { return true; }
    @Override public boolean canStart() {
        if (npc.getWorld().isClient || npc.getOwner() == null || !npc.withinWorkArea(npc.getBlockPos()) || npc.isSleeping() || npc.isFleeing()
                || npc.getTask() == CompanionTask.SLEEP || npc.getTarget() != null && npc.getTarget().isAlive()) { return false; }
        if (npc.getTarget() != null && !npc.getTarget().isAlive()) { npc.setTarget(null); }
        if (npc.equipment().active()) {
            boolean relevant = npc.equipment().wantsRod()
                    ? npc.getWorkMode().isFishing()
                    : (npc.getWorkMode().isMining() || npc.getTask() == CompanionTask.SEEK
                    || npc.getWorkMode() == CompanionMode.SHELTER);
            if (!relevant) {
                npc.equipment().cancel();
                return false;
            }
        }
        if (!npc.equipment().active() && npc.getWorkMode().isFishing()) {
            if (--rodCheckCooldown <= 0) {
                rodCheckCooldown = 20;
                npc.ensureFishingRod();
            }
        }
        return npc.equipment().active() && !npc.equipment().ready() && !npc.equipment().yieldsToChest();
    }
    @Override public boolean shouldContinue() {
        return !npc.getWorld().isClient && npc.equipment().active() && !npc.equipment().yieldsToChest()
                && !npc.isSleeping() && !npc.isFleeing()
                && (npc.getTarget() == null || !npc.getTarget().isAlive());
    }
    @Override public void start() { npc.cancelWorkMotion(); }
    @Override public void tick() { npc.equipment().tick(); }
    @Override public void stop() { npc.getNavigation().stop(); }
}
