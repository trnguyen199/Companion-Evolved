package com.example.companion.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;

/**
 * Where to look for a resource in Minecraft 1.21.1 world generation.
 *
 * <p>Iron forms a wide band from roughly Y -24 to Y 56 with its peak around
 * Y 16, plus the mountain "iron_upper" placements high above the surface; a
 * companion already high on a mountain therefore checks its own level first.
 * Diamonds form below Y 16 and are densest near Y -54, but the band is kept a
 * little wider so caves and existing tunnels still count as good spots.</p>
 */
public final class CompanionMiningPlan {
    public enum Resource {
        STONE,
        IRON,
        DIAMOND
    }

    /** Iron's main underground band, used when the companion must dig down. */
    public static final int IRON_TARGET_Y = 16;
    public static final int IRON_MIN_Y = -24;
    public static final int IRON_MAX_Y = 56;
    /** Diamond's productive band; Y -54 is the classic branch-mining level. */
    public static final int DIAMOND_TARGET_Y = -54;
    public static final int DIAMOND_MIN_Y = -59;
    public static final int DIAMOND_MAX_Y = -12;

    private final Resource resource;
    private final int targetY;
    private final int minY;
    private final int maxY;

    private CompanionMiningPlan(Resource resource, int targetY, int minY, int maxY) {
        this.resource = resource;
        this.targetY = targetY;
        this.minY = minY;
        this.maxY = maxY;
    }

    public static CompanionMiningPlan forMode(CompanionMode mode) {
        return switch (mode) {
            case MINE_IRON -> new CompanionMiningPlan(Resource.IRON,
                    IRON_TARGET_Y, IRON_MIN_Y, IRON_MAX_Y);
            case MINE_DIAMOND -> new CompanionMiningPlan(Resource.DIAMOND,
                    DIAMOND_TARGET_Y, DIAMOND_MIN_Y, DIAMOND_MAX_Y);
            case MINE_STONE -> new CompanionMiningPlan(Resource.STONE,
                    Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE);
            default -> new CompanionMiningPlan(Resource.STONE,
                    Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE);
        };
    }

    public Resource resource() {
        return resource;
    }

    /** The Y the companion should dig toward, or the current Y for stone. */
    public int targetY(int currentY) {
        if (resource == Resource.STONE) {
            return currentY;
        }
        // Mountains expose iron far above the underground peak; do not send the
        // companion all the way down when the local rock already holds it.
        if (resource == Resource.IRON && currentY > 80) {
            return Math.max(60, currentY - 8);
        }
        return targetY;
    }

    public boolean shouldDescend(int currentY) {
        return currentY > targetY(currentY) + 2;
    }

    public boolean shouldAscend(int currentY) {
        return resource != Resource.STONE && currentY < minY + 4;
    }

    /** Whether this block is the resource the current order asks for. */
    public boolean matches(BlockState state) {
        return switch (resource) {
            case STONE -> isStone(state);
            case IRON -> isIronOre(state);
            case DIAMOND -> isDiamondOre(state);
        };
    }

    /** Ore blocks that continue a vein of the requested resource. */
    public boolean isVeinBlock(BlockState state) {
        return matchesOre(state);
    }

    /** Matches ore veins for the current mining plan (all ores in unified MINE_STONE mode). */
    public boolean matchesOre(BlockState state) {
        return switch (resource) {
            case STONE -> isAnyOre(state);
            case IRON -> isIronOre(state);
            case DIAMOND -> isDiamondOre(state);
        };
    }

    public static boolean isAnyOre(BlockState state) {
        return isDiamondOre(state) || isIronOre(state)
                || state.isOf(Blocks.COAL_ORE) || state.isOf(Blocks.DEEPSLATE_COAL_ORE)
                || state.isOf(Blocks.COPPER_ORE) || state.isOf(Blocks.DEEPSLATE_COPPER_ORE)
                || state.isOf(Blocks.GOLD_ORE) || state.isOf(Blocks.DEEPSLATE_GOLD_ORE)
                || state.isOf(Blocks.REDSTONE_ORE) || state.isOf(Blocks.DEEPSLATE_REDSTONE_ORE)
                || state.isOf(Blocks.LAPIS_ORE) || state.isOf(Blocks.DEEPSLATE_LAPIS_ORE)
                || state.isOf(Blocks.EMERALD_ORE) || state.isOf(Blocks.DEEPSLATE_EMERALD_ORE)
                || state.isOf(Blocks.NETHER_GOLD_ORE) || state.isOf(Blocks.NETHER_QUARTZ_ORE);
    }

    public static boolean isDiamondOre(BlockState state) {
        return state.isOf(Blocks.DIAMOND_ORE) || state.isOf(Blocks.DEEPSLATE_DIAMOND_ORE);
    }

    public static boolean isIronOre(BlockState state) {
        return state.isOf(Blocks.IRON_ORE) || state.isOf(Blocks.DEEPSLATE_IRON_ORE);
    }

    public static boolean isStone(BlockState state) {
        return state.isOf(Blocks.STONE) || state.isOf(Blocks.DEEPSLATE)
                || state.isOf(Blocks.GRANITE) || state.isOf(Blocks.DIORITE)
                || state.isOf(Blocks.ANDESITE) || state.isOf(Blocks.TUFF)
                || state.isOf(Blocks.CALCITE);
    }

    /** How many blocks of the requested resource already sit in the pack. */
    public boolean isResourceItem(net.minecraft.item.ItemStack stack) {
        return switch (resource) {
            case STONE -> stack.isOf(Blocks.COBBLESTONE.asItem())
                    || stack.isOf(Blocks.COBBLED_DEEPSLATE.asItem());
            case IRON -> stack.isOf(Blocks.IRON_ORE.asItem())
                    || stack.isOf(Blocks.DEEPSLATE_IRON_ORE.asItem())
                    || stack.isOf(net.minecraft.item.Items.RAW_IRON)
                    || stack.isOf(net.minecraft.item.Items.IRON_INGOT);
            case DIAMOND -> stack.isOf(net.minecraft.item.Items.DIAMOND)
                    || stack.isOf(Blocks.DIAMOND_ORE.asItem())
                    || stack.isOf(Blocks.DEEPSLATE_DIAMOND_ORE.asItem());
        };
    }
}
