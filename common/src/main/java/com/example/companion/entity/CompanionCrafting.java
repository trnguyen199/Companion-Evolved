package com.example.companion.entity;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The companion's craft knowledge: it knows vanilla recipes for its gear and
 * utility blocks, checks its own pack (turning logs into planks and sticks on
 * the way) and only asks the owner for the raw materials it truly cannot make.
 */
public final class CompanionCrafting {
    /** How an ingredient is satisfied from the pack. */
    private enum Kind {
        NORMAL, PLANKS, STICKS
    }

    private record Ingredient(Predicate<ItemStack> matcher, int count, Kind kind) {
    }

    private record Recipe(Item output, List<Ingredient> inputs) {
    }

    private static final Predicate<ItemStack> LEATHER = stack -> stack.isOf(Items.LEATHER);
    private static final Predicate<ItemStack> GOLD = stack -> stack.isOf(Items.GOLD_INGOT);
    private static final Predicate<ItemStack> IRON = stack -> stack.isOf(Items.IRON_INGOT);
    private static final Predicate<ItemStack> DIAMOND = stack -> stack.isOf(Items.DIAMOND);
    private static final Predicate<ItemStack> STONE = stack ->
            stack.isOf(Items.COBBLESTONE) || stack.isOf(Items.COBBLED_DEEPSLATE) || stack.isOf(Items.BLACKSTONE);
    private static final Predicate<ItemStack> WOOD = stack -> stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS);

    private static final List<Recipe> RECIPES = List.of(
            new Recipe(Items.CRAFTING_TABLE, List.of(planks(4))),
            new Recipe(Items.FURNACE, List.of(norm(STONE, 8))),
            new Recipe(Items.CHEST, List.of(planks(8))),
            new Recipe(Items.TORCH, List.of(
                    norm(stack -> stack.isOf(Items.COAL) || stack.isOf(Items.CHARCOAL), 1),
                    sticks(1))),
            new Recipe(Items.FISHING_ROD, List.of(sticks(3), norm(stack -> stack.isOf(Items.STRING), 2))),
            new Recipe(Items.BUCKET, List.of(norm(IRON, 3))),
            new Recipe(Items.SHEARS, List.of(norm(IRON, 2))),
            new Recipe(Items.IRON_SWORD, List.of(norm(IRON, 2), sticks(1))),
            new Recipe(Items.IRON_PICKAXE, List.of(norm(IRON, 3), sticks(2))),
            new Recipe(Items.IRON_AXE, List.of(norm(IRON, 3), sticks(2))),
            new Recipe(Items.IRON_SHOVEL, List.of(norm(IRON, 1), sticks(2))),
            new Recipe(Items.IRON_HOE, List.of(norm(IRON, 2), sticks(2))),
            // Armor pieces, one recipe per material and slot.
            armor(Items.LEATHER_HELMET, LEATHER, 5), armor(Items.LEATHER_CHESTPLATE, LEATHER, 8),
            armor(Items.LEATHER_LEGGINGS, LEATHER, 7), armor(Items.LEATHER_BOOTS, LEATHER, 4),
            armor(Items.GOLDEN_HELMET, GOLD, 5), armor(Items.GOLDEN_CHESTPLATE, GOLD, 8),
            armor(Items.GOLDEN_LEGGINGS, GOLD, 7), armor(Items.GOLDEN_BOOTS, GOLD, 4),
            armor(Items.IRON_HELMET, IRON, 5), armor(Items.IRON_CHESTPLATE, IRON, 8),
            armor(Items.IRON_LEGGINGS, IRON, 7), armor(Items.IRON_BOOTS, IRON, 4),
            armor(Items.DIAMOND_HELMET, DIAMOND, 5), armor(Items.DIAMOND_CHESTPLATE, DIAMOND, 8),
            armor(Items.DIAMOND_LEGGINGS, DIAMOND, 7), armor(Items.DIAMOND_BOOTS, DIAMOND, 4));

    private final CompanionEntity npc;
    private long nextArmorAsk;
    private long nextArmorScan;
    private int huntCooldown;

    public CompanionCrafting(CompanionEntity npc) {
        this.npc = npc;
    }

    private static Ingredient norm(Predicate<ItemStack> matcher, int count) {
        return new Ingredient(matcher, count, Kind.NORMAL);
    }

    private static Ingredient planks(int count) {
        return new Ingredient(WOOD, count, Kind.PLANKS);
    }

    private static Ingredient sticks(int count) {
        return new Ingredient(stack -> stack.isOf(Items.STICK), count, Kind.STICKS);
    }

    private static Recipe armor(Item output, Predicate<ItemStack> material, int count) {
        return new Recipe(output, List.of(norm(material, count)));
    }

    private static List<Recipe> recipesFor(Item output) {
        List<Recipe> found = new ArrayList<>();
        for (Recipe recipe : RECIPES) {
            if (recipe.output() == output) {
                found.add(recipe);
            }
        }
        return found;
    }

    /**
     * Whether the pack can already produce this item (including log/plank
     * conversion).
     */
    public boolean canCraft(Item output) {
        for (Recipe recipe : recipesFor(output)) {
            if (satisfied(recipe)) {
                return true;
            }
        }
        return false;
    }

    /** Crafts the first recipe whose ingredients the pack can already cover. */
    public boolean craft(Item output) {
        if (npc.getWorld().isClient) {
            return false;
        }
        for (Recipe recipe : recipesFor(output)) {
            if (!satisfied(recipe) || !consume(recipe)) {
                continue;
            }
            ItemStack crafted = new ItemStack(output);
            npc.storeItem(crafted);
            npc.getWorld().playSound(null, npc.getX(), npc.getY(), npc.getZ(),
                    SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.PLAYERS, 0.5F,
                    1.1F + npc.getRandom().nextFloat() * 0.2F);
            return true;
        }
        return false;
    }

    /**
     * Human-readable list of what is still missing for the best recipe of
     * {@code output}.
     */
    public List<String> missingFor(Item output) {
        List<String> missing = new ArrayList<>();
        Recipe best = null;
        int bestMissing = Integer.MAX_VALUE;
        for (Recipe recipe : recipesFor(output)) {
            int shortfalls = 0;
            for (Ingredient ingredient : recipe.inputs()) {
                if (available(ingredient) < ingredient.count()) {
                    shortfalls++;
                }
            }
            if (shortfalls < bestMissing) {
                bestMissing = shortfalls;
                best = recipe;
            }
        }
        if (best == null) {
            return missing;
        }
        for (Ingredient ingredient : best.inputs()) {
            int have = available(ingredient);
            if (have >= ingredient.count()) {
                continue;
            }
            missing.add(label(ingredient) + " x" + (ingredient.count() - have));
        }
        return missing;
    }

    private boolean satisfied(Recipe recipe) {
        for (Ingredient ingredient : recipe.inputs()) {
            if (available(ingredient) < ingredient.count()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Counts what the pack can supply, converting logs to planks and planks to
     * sticks on paper.
     */
    private int available(Ingredient ingredient) {
        int direct = npc.countMatching(ingredient.matcher());
        if (ingredient.kind() == Kind.NORMAL) {
            return direct;
        }
        int logs = npc.countMatching(stack -> stack.isIn(ItemTags.LOGS));
        int planks = npc.countMatching(stack -> stack.isIn(ItemTags.PLANKS));
        if (ingredient.kind() == Kind.PLANKS) {
            return planks + logs * 4;
        }
        return direct + (planks + logs * 4) / 2 * 4;
    }

    private boolean consume(Recipe recipe) {
        for (Ingredient ingredient : recipe.inputs()) {
            switch (ingredient.kind()) {
                case PLANKS -> {
                    if (!npc.ensurePlanks(ingredient.count())) {
                        return false;
                    }
                    npc.removeMatching(stack -> stack.isIn(ItemTags.PLANKS), ingredient.count());
                }
                case STICKS -> {
                    if (!npc.ensureSticks(ingredient.count())) {
                        return false;
                    }
                    npc.removeMatching(stack -> stack.isOf(Items.STICK), ingredient.count());
                }
                default -> {
                    if (npc.countMatching(ingredient.matcher()) < ingredient.count()) {
                        return false;
                    }
                    npc.removeMatching(ingredient.matcher(), ingredient.count());
                }
            }
        }
        return true;
    }

    private static String label(Ingredient ingredient) {
        if (ingredient.kind() == Kind.STICKS) {
            return "gậy / sticks";
        }
        if (ingredient.kind() == Kind.PLANKS) {
            return "gỗ ván / planks";
        }
        if (LEATHER.test(new ItemStack(Items.LEATHER)) && ingredient.matcher().test(new ItemStack(Items.LEATHER))) {
            return "da / leather";
        }
        if (ingredient.matcher().test(new ItemStack(Items.IRON_INGOT))) {
            return "sắt / iron ingot";
        }
        if (ingredient.matcher().test(new ItemStack(Items.GOLD_INGOT))) {
            return "vàng / gold ingot";
        }
        if (ingredient.matcher().test(new ItemStack(Items.DIAMOND))) {
            return "kim cương / diamond";
        }
        if (ingredient.matcher().test(new ItemStack(Items.COBBLESTONE))) {
            return "đá cuội / cobblestone";
        }
        if (ingredient.matcher().test(new ItemStack(Items.STRING))) {
            return "dây / string";
        }
        if (ingredient.matcher().test(new ItemStack(Items.COAL))) {
            return "than / coal";
        }
        return "nguyên liệu";
    }

    // ------------------------------------------------------------------
    // Automatic armor: the companion notices bare slots and outfits itself
    // ------------------------------------------------------------------

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final Item[][] ARMOR_SETS = {
            { Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS },
            { Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS },
            { Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS },
            { Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS }
    };

    /**
     * Called from the periodic gear check; crafts and equips armor it can already
     * make.
     */
    public void ensureArmor() {
        if (npc.getWorld().isClient || npc.getWorld().getTime() < nextArmorScan) {
            return;
        }
        nextArmorScan = npc.getWorld().getTime() + 60;
        for (int index = 0; index < ARMOR_SLOTS.length; index++) {
            if (!npc.getEquippedStack(ARMOR_SLOTS[index]).isEmpty()) {
                continue;
            }
            // Best material first, so a leather set is upgraded by iron later on.
            for (int tier = ARMOR_SETS.length - 1; tier >= 0; tier--) {
                Item piece = ARMOR_SETS[tier][index];
                if (craft(piece)) {
                    npc.equipBestArmor();
                    CompanionDialogue.gearCrafted(npc, new ItemStack(piece));
                    return;
                }
            }
        }
    }

    /** True when some armor slot is bare, so a gathering goal may take over. */
    public boolean needsArmor() {
        if (npc.getWorld().isClient) {
            return false;
        }
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (npc.getEquippedStack(slot).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** The next bare slot, or null when dressed. */
    public EquipmentSlot bareSlot() {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (npc.getEquippedStack(slot).isEmpty()) {
                return slot;
            }
        }
        return null;
    }

    /**
     * First craftable armor piece for {@code slot} given the pack contents, or
     * null.
     */
    public Item craftableArmorPiece(EquipmentSlot slot) {
        int index = java.util.Arrays.asList(ARMOR_SLOTS).indexOf(slot);
        if (index < 0) {
            return null;
        }
        for (int tier = ARMOR_SETS.length - 1; tier >= 0; tier--) {
            Item piece = ARMOR_SETS[tier][index];
            if (canCraft(piece)) {
                return piece;
            }
        }
        return null;
    }

    /** What the companion still lacks for the next bare slot's best recipe. */
    public List<String> missingArmorMaterials() {
        EquipmentSlot slot = bareSlot();
        if (slot == null) {
            return List.of();
        }
        int index = java.util.Arrays.asList(ARMOR_SLOTS).indexOf(slot);
        for (int tier = 0; tier < ARMOR_SETS.length; tier++) {
            List<String> missing = missingFor(ARMOR_SETS[tier][index]);
            if (!missing.isEmpty()) {
                return missing;
            }
        }
        return List.of();
    }

    /**
     * Nearest visible leather source: a cow to hunt (only when the mode allows
     * fighting).
     */
    public net.minecraft.entity.passive.CowEntity nearbyCow(double range) {
        return npc.getWorld().getEntitiesByClass(net.minecraft.entity.passive.CowEntity.class,
                npc.getBoundingBox().expand(range),
                cow -> cow.isAlive() && cow.isBaby() == false && npc.withinWorkArea(cow.getBlockPos()))
                .stream().min(java.util.Comparator.comparingDouble(npc::squaredDistanceTo)).orElse(null);
    }

    /**
     * Hunts one cow for leather; only in modes that already fight, never while
     * fleeing.
     */
    public boolean huntForLeather() {
        if (huntCooldown > 0) {
            huntCooldown--;
        }
        if (huntCooldown > 0 || !npc.getWorkMode().fights() || npc.isFleeing()
                || npc.getTarget() != null && npc.getTarget().isAlive()) {
            return false;
        }
        net.minecraft.entity.passive.CowEntity cow = nearbyCow(20);
        if (cow == null) {
            return false;
        }
        npc.setTarget(cow);
        huntCooldown = 100;
        return true;
    }

    /** Asks the owner for the missing raw materials, throttled to once a minute. */
    public void askForArmorMaterials() {
        if (npc.getWorld().getTime() < nextArmorAsk) {
            return;
        }
        nextArmorAsk = npc.getWorld().getTime() + 1200;
        List<String> missing = missingArmorMaterials();
        if (missing.isEmpty()) {
            return;
        }
        CompanionDialogue.say(npc, "I still need " + String.join(", ", missing)
                + " to craft my armor. Could you drop some nearby?");
    }

    /** Routes a material request through the shared chest/owner supply pipeline. */
    public void requestArmorMaterials(int slotIndex) {
        List<Predicate<ItemStack>> tierMaterials = List.of(LEATHER, GOLD, IRON, DIAMOND);
        // Prefer whichever armor material is actually available in a remembered chest (best tier first).
        for (int tier = tierMaterials.size() - 1; tier >= 0; tier--) {
            Predicate<ItemStack> mat = tierMaterials.get(tier);
            if (npc.storage().findSupply(new CompanionStorage.Need(mat, 1)) != null) {
                npc.storage().request(mat, 4);
                return;
            }
        }
        npc.storage().request(stack -> DIAMOND.test(stack) || IRON.test(stack)
                || GOLD.test(stack) || LEATHER.test(stack), 4);
    }
}
