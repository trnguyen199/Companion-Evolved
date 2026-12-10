package com.example.companion.entity;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Catalogue of blocks the player can pick under the Orders panel for a
 * companion to seek and harvest using the matching tool.
 */
public final class CompanionSeekBlocks {

    public record Entry(String id, String labelKey, @Nullable Block block, Item icon,
                        boolean flowers, boolean logs) {
        public String command() {
            if (flowers) {
                return "seek_block:flowers";
            }
            if (logs && block == null) {
                return "seek_block:logs";
            }
            if (block != null) {
                return "seek_block:" + Registries.BLOCK.getId(block).getPath();
            }
            return "seek_block:" + id;
        }
    }

    private static final List<Entry> ALL = List.of(
            new Entry("oak_log", "block.minecraft.oak_log", Blocks.OAK_LOG, Items.OAK_LOG, false, false),
            new Entry("spruce_log", "block.minecraft.spruce_log", Blocks.SPRUCE_LOG, Items.SPRUCE_LOG, false, false),
            new Entry("birch_log", "block.minecraft.birch_log", Blocks.BIRCH_LOG, Items.BIRCH_LOG, false, false),
            new Entry("jungle_log", "block.minecraft.jungle_log", Blocks.JUNGLE_LOG, Items.JUNGLE_LOG, false, false),
            new Entry("acacia_log", "block.minecraft.acacia_log", Blocks.ACACIA_LOG, Items.ACACIA_LOG, false, false),
            new Entry("dark_oak_log", "block.minecraft.dark_oak_log", Blocks.DARK_OAK_LOG, Items.DARK_OAK_LOG, false, false),
            new Entry("cherry_log", "block.minecraft.cherry_log", Blocks.CHERRY_LOG, Items.CHERRY_LOG, false, false),
            new Entry("stone", "block.minecraft.stone", Blocks.STONE, Items.STONE, false, false),
            new Entry("cobblestone", "block.minecraft.cobblestone", Blocks.COBBLESTONE, Items.COBBLESTONE, false, false),
            new Entry("deepslate", "block.minecraft.deepslate", Blocks.DEEPSLATE, Items.DEEPSLATE, false, false),
            new Entry("coal_ore", "block.minecraft.coal_ore", Blocks.COAL_ORE, Items.COAL_ORE, false, false),
            new Entry("copper_ore", "block.minecraft.copper_ore", Blocks.COPPER_ORE, Items.COPPER_ORE, false, false),
            new Entry("iron_ore", "block.minecraft.iron_ore", Blocks.IRON_ORE, Items.IRON_ORE, false, false),
            new Entry("gold_ore", "block.minecraft.gold_ore", Blocks.GOLD_ORE, Items.GOLD_ORE, false, false),
            new Entry("redstone_ore", "block.minecraft.redstone_ore", Blocks.REDSTONE_ORE, Items.REDSTONE_ORE, false, false),
            new Entry("lapis_ore", "block.minecraft.lapis_ore", Blocks.LAPIS_ORE, Items.LAPIS_ORE, false, false),
            new Entry("diamond_ore", "block.minecraft.diamond_ore", Blocks.DIAMOND_ORE, Items.DIAMOND_ORE, false, false),
            new Entry("emerald_ore", "block.minecraft.emerald_ore", Blocks.EMERALD_ORE, Items.EMERALD_ORE, false, false),
            new Entry("obsidian", "block.minecraft.obsidian", Blocks.OBSIDIAN, Items.OBSIDIAN, false, false),
            new Entry("dirt", "block.minecraft.dirt", Blocks.DIRT, Items.DIRT, false, false),
            new Entry("sand", "block.minecraft.sand", Blocks.SAND, Items.SAND, false, false),
            new Entry("red_sand", "block.minecraft.red_sand", Blocks.RED_SAND, Items.RED_SAND, false, false),
            new Entry("gravel", "block.minecraft.gravel", Blocks.GRAVEL, Items.GRAVEL, false, false),
            new Entry("clay", "block.minecraft.clay", Blocks.CLAY, Items.CLAY, false, false),
            new Entry("sandstone", "block.minecraft.sandstone", Blocks.SANDSTONE, Items.SANDSTONE, false, false),
            new Entry("granite", "block.minecraft.granite", Blocks.GRANITE, Items.GRANITE, false, false),
            new Entry("diorite", "block.minecraft.diorite", Blocks.DIORITE, Items.DIORITE, false, false),
            new Entry("andesite", "block.minecraft.andesite", Blocks.ANDESITE, Items.ANDESITE, false, false),
            new Entry("tuff", "block.minecraft.tuff", Blocks.TUFF, Items.TUFF, false, false),
            new Entry("calcite", "block.minecraft.calcite", Blocks.CALCITE, Items.CALCITE, false, false),
            new Entry("moss_block", "block.minecraft.moss_block", Blocks.MOSS_BLOCK, Items.MOSS_BLOCK, false, false),
            new Entry("flowers", "screen.companion.feature.find_flower", null, Items.POPPY, true, false)
    );

    public static List<Entry> all() {
        return ALL;
    }

    /**
     * Checks whether a world block state satisfies the current seek target,
     * including deepslate variants of ores and grass/dirt equivalents.
     */
    public static boolean matches(@Nullable Block seekBlock, boolean seekFlowers,
                                  boolean seekLogs, BlockState state) {
        if (state.isAir()) {
            return false;
        }
        if (seekFlowers) {
            return state.isIn(BlockTags.FLOWERS) || state.isIn(BlockTags.TALL_FLOWERS);
        }
        if (seekLogs) {
            return state.isIn(BlockTags.LOGS);
        }
        if (seekBlock == null) {
            return false;
        }
        if (state.isOf(seekBlock)) {
            return true;
        }
        if (seekBlock == Blocks.COAL_ORE) {
            return state.isOf(Blocks.DEEPSLATE_COAL_ORE);
        }
        if (seekBlock == Blocks.COPPER_ORE) {
            return state.isOf(Blocks.DEEPSLATE_COPPER_ORE);
        }
        if (seekBlock == Blocks.IRON_ORE) {
            return state.isOf(Blocks.DEEPSLATE_IRON_ORE);
        }
        if (seekBlock == Blocks.GOLD_ORE) {
            return state.isOf(Blocks.DEEPSLATE_GOLD_ORE);
        }
        if (seekBlock == Blocks.REDSTONE_ORE) {
            return state.isOf(Blocks.DEEPSLATE_REDSTONE_ORE);
        }
        if (seekBlock == Blocks.LAPIS_ORE) {
            return state.isOf(Blocks.DEEPSLATE_LAPIS_ORE);
        }
        if (seekBlock == Blocks.DIAMOND_ORE) {
            return state.isOf(Blocks.DEEPSLATE_DIAMOND_ORE);
        }
        if (seekBlock == Blocks.EMERALD_ORE) {
            return state.isOf(Blocks.DEEPSLATE_EMERALD_ORE);
        }
        if (seekBlock == Blocks.COBBLESTONE) {
            return state.isOf(Blocks.STONE);
        }
        if (seekBlock == Blocks.DIRT) {
            return state.isOf(Blocks.GRASS_BLOCK) || state.isOf(Blocks.COARSE_DIRT)
                    || state.isOf(Blocks.ROOTED_DIRT);
        }
        return false;
    }

    /** Returns the tool icon shown next to a seekable block in the UI. */
    public static Item toolIconFor(@Nullable Block block, boolean flowers, boolean logs) {
        if (flowers) {
            return Items.SHEARS;
        }
        if (logs) {
            return Items.IRON_AXE;
        }
        if (block == null) {
            return Items.IRON_PICKAXE;
        }
        BlockState state = block.getDefaultState();
        if (state.isIn(BlockTags.AXE_MINEABLE)) {
            return Items.IRON_AXE;
        }
        if (state.isIn(BlockTags.SHOVEL_MINEABLE)) {
            return Items.IRON_SHOVEL;
        }
        if (state.isIn(BlockTags.PICKAXE_MINEABLE)) {
            if (state.isIn(BlockTags.NEEDS_DIAMOND_TOOL)) {
                return Items.DIAMOND_PICKAXE;
            }
            if (state.isIn(BlockTags.NEEDS_IRON_TOOL)) {
                return Items.IRON_PICKAXE;
            }
            if (state.isIn(BlockTags.NEEDS_STONE_TOOL)) {
                return Items.STONE_PICKAXE;
            }
            return Items.WOODEN_PICKAXE;
        }
        return Items.STICK;
    }

    @Nullable
    public static Block resolveBlock(String path) {
        Identifier id = Identifier.tryParse("minecraft:" + path);
        if (id == null) {
            return null;
        }
        Block block = Registries.BLOCK.get(id);
        return block == Blocks.AIR ? null : block;
    }

    private CompanionSeekBlocks() {
    }
}
