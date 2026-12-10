package com.example.companion.entity;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.*;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;

/** English NPC messages and owner-scoped, one-question-at-a-time choices. */
public final class CompanionDialogue {
    private CompanionDialogue() { }

    public static void askEquipment(CompanionEntity npc) {
        int id = npc.openEquipmentRequest();
        if (id < 0 || npc.getOwner() == null) { return; }
        String prompt = npc.equipment().wantsRod()
                ? "I don't have a fishing rod. Do you have spider string or wood (3 sticks and 2 string)? How should I get them?"
                : "I need " + itemName(npc.equipment().requiredItem()).getString()
                + " and its crafting materials. How should I get it?";
        npc.getOwner().sendMessage(line(npc, prompt), false);
        npc.getOwner().sendMessage(choices(
                option("[I'll bring the items]", npc, id, 0, Formatting.GREEN, "Wait for me to hand over items or drop them nearby."),
                option("[Search chests]", npc, id, 1, Formatting.YELLOW, "Look for string/wood in nearby chests."),
                option("[Gather materials]", npc, id, 2, Formatting.AQUA, "Get wood and string yourself, then craft the rod."),
                option("[Different job]", npc, id, 3, Formatting.GRAY, "Stop and wait for another order.")), false);
    }
    public static void askShelterMaterials(CompanionEntity npc, int missing) {
        if (npc.getOwner() == null) { return; }
        int id = npc.openShelterRequest(missing);
        if (id < 0) { return; }
        npc.getOwner().sendMessage(line(npc, "I still need " + missing + " blocks to build a shelter. What should I do?"), false);
        npc.getOwner().sendMessage(choices(
                option("[Gather & build]", npc, id, 0, Formatting.GREEN, "Gather wood, stone or dirt and build."),
                option("[Use a chest]", npc, id, 1, Formatting.YELLOW, "Look for chest supplies; ask before taking my items."),
                option("[Wait]", npc, id, 2, Formatting.GRAY, "Wait for supplies.")), false);
    }
    public static void askChestBorrow(CompanionEntity npc, BlockPos chest, Item item, int count) {
        if (npc.getOwner() == null) { return; }
        int id = npc.openChestRequest(chest, item, count);
        if (id < 0) { return; }
        MutableText message = line(npc, "The chest has ");
        message.append(itemName(item).formatted(Formatting.AQUA));
        message.append(Text.literal(" x" + count + " outside my deposited share. May I take this amount?"));
        npc.getOwner().sendMessage(message, false);
        npc.getOwner().sendMessage(choices(
                option("[Allow]", npc, id, 0, Formatting.GREEN, "Take only this item and quantity."),
                option("[No]", npc, id, 1, Formatting.RED, "Leave this chest alone.")), false);
    }
    public static void askFood(CompanionEntity npc) {
        if (npc.getOwner() == null) { return; }
        int id = npc.openFoodRequest();
        if (id < 0) { return; }
        npc.getOwner().sendMessage(line(npc, "I am out of food! Do you have any food for me? (If no reply in 10s, I will hunt or forage myself)"), false);
        npc.getOwner().sendMessage(choices(
                option("[Yes, take food]", npc, id, 0, Formatting.GREEN, "Give food from your inventory or hand."),
                option("[Find food yourself]", npc, id, 1, Formatting.AQUA, "Hunt animals and cook meat, or gather fruit/crops.")), false);
    }
    public static void shelterStarted(CompanionEntity npc) { say(npc, "I am starting on the shelter now."); }
    public static void shelterDone(CompanionEntity npc) { say(npc, "The shelter is ready. Come in and rest."); }
    public static void shelterAlreadyBuilt(CompanionEntity npc) { say(npc, "I already have a shelter and will wait there."); }
    public static void chestEmpty(CompanionEntity npc) { say(npc, "That chest has no usable materials. I will gather them myself."); }
    public static void chestTaken(CompanionEntity npc, ItemStack stack) {
        if (npc.getOwner() != null) { npc.getOwner().sendMessage(line(npc, "Took ").append(itemName(stack.getItem()))
                .append(Text.literal(" x" + stack.getCount() + " from the chest.")), false); }
    }
    public static void chestDenied(CompanionEntity npc) { say(npc, "Understood. I will leave that chest alone."); }
    public static void chestAllowed(CompanionEntity npc) { say(npc, "Thanks. I will take only the approved items."); }
    public static void chestFallback(CompanionEntity npc) { say(npc, "I could not use that chest. I will gather the materials myself."); }
    public static void swordMissingMaterials(CompanionEntity npc, String unused, String material) {
        say(npc, "I need 2 " + material + " and 1 stick to forge a sword. Could you bring them?");
    }
    public static void gearCrafted(CompanionEntity npc, ItemStack stack) {
        if (npc.getOwner() != null) { npc.getOwner().sendMessage(line(npc, "Crafted and equipped ")
                .append(itemName(stack.getItem()).formatted(Formatting.AQUA)), false); }
    }
    public static void settingsChanged(CompanionEntity npc) {
        say(npc, "My name is now " + npc.getCompanionName() + ".");
    }
    public static void say(CompanionEntity npc, String message) {
        if (npc.getOwner() != null) { npc.getOwner().sendMessage(line(npc, message), false); }
    }
    /** Legacy callers are kept source-compatible while all speech uses English. */
    public static void say(CompanionEntity npc, String unused, String english) { say(npc, english); }
    public static MutableText itemName(Item item) {
        String id = Registries.ITEM.getId(item).getPath();
        StringBuilder text = new StringBuilder();
        for (String word : id.split("_")) {
            if (!text.isEmpty()) { text.append(' '); }
            if (!word.isEmpty()) { text.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)); }
        }
        return Text.literal(text.toString());
    }
    public static MutableText line(CompanionEntity npc, String message) {
        return Text.empty().append(npc.getDisplayName().copy().formatted(Formatting.GOLD))
                .append(Text.literal(": ").formatted(Formatting.DARK_GRAY))
                .append(Text.literal(message).formatted(Formatting.WHITE));
    }
    private static Text choices(Text... options) {
        MutableText text = Text.literal("  ");
        for (int i = 0; i < options.length; i++) {
            if (i > 0) { text.append(Text.literal("  ")); }
            text.append(options[i]);
        }
        return text;
    }
    private static Text option(String label, CompanionEntity npc, int id, int option, Formatting color, String hover) {
        return Text.literal(label).setStyle(Style.EMPTY.withColor(color)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                        "/companion answer_for " + npc.getUuidAsString() + " " + id + " " + option))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal(hover))));
    }
}
