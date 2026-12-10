package com.example.companion;

import com.example.companion.client.CompanionManagerScreen;
import com.example.companion.client.CompanionScreen;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionLanguage;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.CompanionState;
import com.example.companion.entity.CompanionTask;
import com.example.companion.entity.ToolKind;
import com.example.companion.net.CompanionActionPayload;
import com.example.companion.net.CompanionBulkPayload;
import com.example.companion.net.CompanionMessagePayload;
import com.example.companion.net.CompanionSettingsPayload;
import com.example.companion.net.SetCompanionModePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.block.Blocks;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.client.tutorial.TutorialStep;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HuskEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Opt-in client smoke test for the renderer and order screen; never shipped in the jar. */
public final class VisualQaClient implements ClientModInitializer {
    private boolean started;
    private boolean prepared;
    private int ticks;
    private int companionId = -1;
    private boolean retreatHealingCaptured;
    private int retreatHealingTick = -1;
    private boolean retreatResumedCaptured;
    private int retreatResumedTick = -1;
    private int retreatFinishTick = -1;
    private int retreatHuskId = -1;
    private final List<Integer> managerCompanionIds = new ArrayList<>();
    private final List<Integer> randomNameIds = new ArrayList<>();
    private int managerOpenTick = -1;
    private int managerScreenshotTick = -1;
    private int managerRenameTick = -1;
    private int managerFormationTick = -1;
    private int managerShotTick = -1;
    private int managerNamesTick = -1;
    private int managerDefenseTick = -1;
    private int managerBreakTick = -1;
    private int pitEscapeTick = -1;
    private int managerFinishTick = -1;
    private int autoDefenseThreatId = -1;
    private BlockPos storageQaChest;
    private volatile boolean farmQaReady;
    private int farmQaShot = -1;
    private int shelterQaShotTick = -1;
    private volatile boolean shelterQaReady;
    private int ranchQaShotTick = -1;
    private volatile boolean ranchQaReady;
    private BlockPos ranchQaGate;
    private boolean qaFlagsLogged;

    @Override
    public void onInitializeClient() {
        if (Boolean.getBoolean("companion.visualTest")) {
            ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        }
    }

    private void tick(MinecraftClient client) {
        client.options.pauseOnLostFocus = false;
        if (!started && client.getOverlay() == null) {
            started = true;
            client.options.getGuiScale().setValue(2);
            client.options.getViewDistance().setValue(12);
            client.options.hudHidden = false;
            client.options.getMaxFps().setValue(60);
            client.options.tutorialStep = TutorialStep.NONE;
            client.createIntegratedServerLoader().createAndStart("companion-qa-" + System.currentTimeMillis(),
                    new LevelInfo("Companion Visual QA", GameMode.CREATIVE, false, Difficulty.PEACEFUL,
                            true, new GameRules(), DataConfiguration.SAFE_MODE),
                    new GeneratorOptions(42L, false, false),
                    registries -> registries.get(RegistryKeys.WORLD_PRESET).get(WorldPresets.FLAT)
                            .createDimensionsRegistryHolder(), new TitleScreen());
            return;
        }
        if (client.player == null || client.world == null || client.getServer() == null) {
            return;
        }
        if (!prepared) {
            prepared = true;
            client.getServer().execute(() -> prepare(client));
        }
        if (Boolean.getBoolean("companion.showcaseQa")) {
            ShowcaseQaHelper.tick(client);
            return;
        }
        if (companionId < 0) {
            return;
        }
        CompanionEntity companion = clientCompanion(client);
        if (companion == null) {
            return;
        }
        if (!qaFlagsLogged) {
            qaFlagsLogged = true;
            CompanionMod.LOGGER.info("QA flags: farm={} manager={} shelter={} ranch={}",
                    Boolean.getBoolean("companion.farmQa"),
                    Boolean.getBoolean("companion.managerQa"),
                    Boolean.getBoolean("companion.shelterQa"),
                    Boolean.getBoolean("companion.ranchQa"));
        }
        if (Boolean.getBoolean("companion.farmQa")) {
            tickFarmQa(client);
            return;
        }
        if (Boolean.getBoolean("companion.managerQa")) {
            tickManagerQa(client);
            return;
        }
        if (Boolean.getBoolean("companion.shelterQa")) {
            tickShelterQa(client);
            return;
        }
        if (Boolean.getBoolean("companion.ranchQa")) {
            tickRanchQa(client);
            return;
        }
        if (ticks < 182) {
            client.player.setYaw(0.0F);
            client.player.setPitch(5.0F);
        } else if (ticks < 320) {
            client.player.setYaw(-33.0F);
            client.player.setPitch(12.0F);
        }
        ticks++;
        if (ticks == 20) {
            screenshot(client, "01-companion.png");
            CompanionMod.LOGGER.info("Visual QA: companion rendered at {} with mode {} and hunger {}",
                    companion.getBlockPos(), companion.getMode(), companion.getHunger());
        }
        if (ticks == 25) {
            client.setScreen(new CompanionScreen(companionId));
        }
        if (ticks == 29 || ticks == 179) {
            InputUtil.setCursorParameters(client.getWindow().getHandle(),
                    InputUtil.GLFW_CURSOR_NORMAL, 4.0, 4.0);
        }
        if (ticks == 30) {
            screenshot(client, "02-orders-screen.png");
        }
        if (ticks == 32) {
            ClientPlayNetworking.send(
                    new SetCompanionModePayload(companionId, CompanionMode.WOODCUT.ordinal()));
        }
        if (ticks == 45) {
            if (clientCompanion(client).getMode() != CompanionMode.WOODCUT) {
                throw new IllegalStateException("Order screen did not switch the companion to woodcut");
            }
            screenshot(client, "03-orders-woodcut.png");
            CompanionMod.LOGGER.info("Visual QA: order screen switched the companion to {}",
                    clientCompanion(client).getMode());
        }
        if (ticks == 48) {
            client.setScreen(null);
            client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
        }
        if (ticks == 55) {
            screenshot(client, "04-third-person.png");
        }
        if (ticks == 58) {
            client.getServer().execute(() -> {
                CompanionEntity serverCompanion = serverCompanion(client);
                serverCompanion.setHunger(4);
                serverCompanion.addToInventory(new ItemStack(Items.COOKED_BEEF, 5));
                CompanionMod.LOGGER.info("Visual QA: companion hunger forced to {}", serverCompanion.getHunger());
            });
        }
        if (ticks == 70) {
            screenshot(client, "05-hud-hungry.png");
        }
        if (ticks == 130) {
            CompanionEntity synced = clientCompanion(client);
            if (synced.getHunger() <= 4) {
                throw new IllegalStateException("Companion did not eat while hungry: " + synced.getHunger());
            }
            CompanionMod.LOGGER.info("Visual QA: companion ate on its own, hunger now {}", synced.getHunger());
            screenshot(client, "06-hud-fed.png");
        }
        if (ticks == 140) {
            client.options.setPerspective(Perspective.FIRST_PERSON);
        }
        if (ticks == 150) {
            screenshot(client, "07-companion-after-meal.png");
        }
        if (ticks == 155) {
            client.getServer().execute(() -> {
                CompanionEntity serverCompanion = serverCompanion(client);
                serverCompanion.addToInventory(new ItemStack(Items.OAK_LOG, 3));
                serverCompanion.addToInventory(new ItemStack(Items.COBBLESTONE, 12));
                serverCompanion.addToInventory(new ItemStack(Items.DIRT, 8));
                serverCompanion.setHunger(CompanionEntity.MAX_HUNGER);
                boolean crafted = serverCompanion.ensureTool(ToolKind.AXE, 0);
                CompanionMod.LOGGER.info("Visual QA: axe crafted={} held={}", crafted,
                        serverCompanion.getMainHandStack().getItem());
            });
        }
        if (ticks == 162) {
            client.getServer().execute(() -> {
                ServerPlayerEntity player = client.getServer().getPlayerManager()
                        .getPlayer(client.player.getUuid());
                var world = player.getServerWorld();
                int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
                player.teleport(world, 0.5, surface, 0.5, 0.0F, 0.0F);
                CompanionEntity frozen = serverCompanion(client);
                frozen.setMode(CompanionMode.STAY);
                frozen.teleport(world, 0.5, surface, 3.5,
                        Set.<PositionFlag>of(), 180.0F, 0.0F);
                frozen.setHeadYaw(180.0F);
                frozen.setBodyYaw(180.0F);
            });
            client.options.setPerspective(Perspective.FIRST_PERSON);
        }
        if (ticks == 168) {
            screenshot(client, "08-crafted-axe.png");
        }
        if (ticks == 170) {
            client.setScreen(new CompanionScreen(companionId));
        }
        if (ticks == 174) {
            ClientPlayNetworking.send(
                    new SetCompanionModePayload(companionId, CompanionMode.FISH.ordinal()));
        }
        if (ticks == 180) {
            if (clientCompanion(client).getMode() != CompanionMode.FISH) {
                throw new IllegalStateException("Order screen did not switch to fishing");
            }
            screenshot(client, "09-orders-fishing.png");
            client.setScreen(null);
            client.getServer().execute(() -> prepareFishingPond(client));
        }
        if (ticks == 235) {
            CompanionEntity serverCompanion = serverCompanion(client);
            CompanionMod.LOGGER.info("Visual QA: fishing rod held={} mode={}",
                    serverCompanion.holdsFishingRod(), serverCompanion.getMode());
        }
        if (ticks == 190) {
            ClientPlayNetworking.send(new CompanionSettingsPayload(companionId, "Alice",
                    CompanionLanguage.EN.ordinal()));
        }
        if (ticks == 200) {
            CompanionEntity serverCompanion = serverCompanion(client);
            if (!"Alice".equals(serverCompanion.getCompanionName())
                    || serverCompanion.getLanguage() != CompanionLanguage.EN) {
                throw new IllegalStateException("Settings payload did not rename the companion: "
                        + serverCompanion.getCompanionName() + " / "
                        + serverCompanion.getLanguage());
            }
            CompanionMod.LOGGER.info("Visual QA: companion renamed to {} with chat {}",
                    serverCompanion.getCompanionName(), serverCompanion.getLanguage());
            screenshot(client, "12-settings-renamed.png");
        }
        if (ticks == 212) {
            client.setScreen(null);
        }
        if (ticks == 260) {
            if (!serverCompanion(client).holdsFishingRod()) {
                throw new IllegalStateException("Companion did not craft a fishing rod");
            }
            screenshot(client, "10-fishing.png");
        }
        if (ticks == 266) {
            ClientPlayNetworking.send(
                    new CompanionActionPayload(companionId, CompanionActionPayload.OPEN_STORAGE));
        }
        if (ticks == 280) {
            if (!(client.currentScreen instanceof HandledScreen<?>)) {
                throw new IllegalStateException("Companion storage did not open");
            }
            CompanionMod.LOGGER.info("Visual QA: storage opened with {} occupied slots",
                    serverCompanion(client).usedSlots());
            screenshot(client, "11-storage.png");
        }
        if (ticks == 288) {
            client.setScreen(null);
        }
        if (ticks == 292) {
            client.setScreen(new CompanionScreen(companionId));
        }
        if (ticks == 296) {
            ClientPlayNetworking.send(
                    new SetCompanionModePayload(companionId, CompanionMode.SHELTER.ordinal()));
        }
        if (ticks == 304) {
            if (clientCompanion(client).getMode() != CompanionMode.SHELTER) {
                throw new IllegalStateException("Order screen did not switch to shelter");
            }
            screenshot(client, "13-orders-shelter.png");
            client.setScreen(null);
        }
        if (ticks == 306) {
            client.setScreen(CompanionScreen.moreTab(companionId, ""));
        }
        if (ticks == 309) {
            screenshot(client, "14-more-tab.png");
        }
        if (ticks == 311) {
            client.setScreen(CompanionScreen.moreTab(companionId, "hoa"));
        }
        if (ticks == 314) {
            screenshot(client, "15-more-search.png");
            client.setScreen(null);
            ClientPlayNetworking.send(new CompanionMessagePayload(companionId, "trạng thái"));
        }
        if (ticks == 322) {
            CompanionEntity serverCompanion = serverCompanion(client);
            if (serverCompanion.getMemory().isEmpty()) {
                throw new IllegalStateException("Chat message did not reach the companion");
            }
            CompanionMod.LOGGER.info("Visual QA: conversation remembered topic {} state {}",
                    serverCompanion.lastTopic(), serverCompanion.getState());
            screenshot(client, "16-chat-reply.png");
        }
        if (ticks == 324) {
            client.inGameHud.getChatHud().clear(true);
            client.getServer().execute(() -> prepareDivePool(client));
        }
        if (ticks == 328) {
            ClientPlayNetworking.send(
                    new SetCompanionModePayload(companionId, CompanionMode.FOLLOW.ordinal()));
            client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
        }
        if (ticks == 352) {
            CompanionEntity serverCompanion = serverCompanion(client);
            CompanionMod.LOGGER.info("Visual QA: dive check submerged={} y={} water={}",
                    serverCompanion.isSubmergedInWater(), serverCompanion.getY(),
                    serverCompanion.isTouchingWater());
            screenshot(client, "17-underwater-swim.png");
        }
        if (ticks == 356) {
            client.inGameHud.getChatHud().clear(true);
            client.getServer().execute(() -> prepareAutoBridge(client));
            client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
        }
        if (ticks == 432) {
            client.getServer().execute(() -> {
                ServerPlayerEntity player = client.getServer().getPlayerManager()
                        .getPlayer(client.player.getUuid());
                var world = player.getServerWorld();
                int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 31, 0);
                CompanionEntity serverCompanion = serverCompanion(client);
                CompanionMod.LOGGER.info("Visual QA: auto-bridge done pos={} placed={}",
                        serverCompanion.getBlockPos(), countBridgedBlocks(client));
                // Freeze the scene so the bridge stays visible for the screenshot.
                serverCompanion.setMode(CompanionMode.STAY);
                serverCompanion.teleport(world, 39.5, surface, 0.5,
                        Set.<PositionFlag>of(), -90.0F, 0.0F);
                player.getInventory().clear();
                player.playerScreenHandler.syncState();
                player.teleport(world, 30.5, surface, 0.5, -90.0F, 18.0F);
            });
            client.options.setPerspective(Perspective.FIRST_PERSON);
        }
        if (ticks == 444) {
            CompanionMod.LOGGER.info("Visual QA: auto-bridge placed blocks={}",
                    countBridgedBlocks(client));
            screenshot(client, "18-auto-bridge.png");
        }
        if (ticks == 452) {
            client.inGameHud.getChatHud().clear(true);
            client.getServer().execute(() -> prepareArmorShowcase(client));
            client.options.setPerspective(Perspective.FIRST_PERSON);
        }
        if (ticks == 500) {
            client.getServer().execute(() -> {
                CompanionEntity serverCompanion = serverCompanion(client);
                CompanionMod.LOGGER.info("Visual QA: armor equipped head={} chest={} legs={} feet={}",
                        serverCompanion.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD),
                        serverCompanion.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST),
                        serverCompanion.getEquippedStack(net.minecraft.entity.EquipmentSlot.LEGS),
                        serverCompanion.getEquippedStack(net.minecraft.entity.EquipmentSlot.FEET));
            });
            screenshot(client, "19-companion-armored.png");
        }
        if (ticks == 504) {
            client.inGameHud.getChatHud().clear(true);
            client.getServer().execute(() -> prepareRetreatScene(client));
        }
        if (ticks > 504) {
            if (ticks % 20 == 0) {
                client.getServer().execute(() -> {
                    CompanionEntity serverCompanion = serverCompanion(client);
                    CompanionMod.LOGGER.info(
                            "Visual QA: retreat probe state={} health={} pos={} fleeing={} eating={} bread={} target={}",
                            serverCompanion.getState(), serverCompanion.getHealth(),
                            serverCompanion.getBlockPos(), serverCompanion.isFleeing(),
                            serverCompanion.isEating(),
                            countItem(serverCompanion, Items.BREAD),
                            serverCompanion.getTarget());
                });
            }
            if (!retreatHealingCaptured && companion.getState() == CompanionState.EATING) {
                retreatHealingCaptured = true;
                retreatHealingTick = ticks + 10;
                client.getServer().execute(() -> focusRetreatCamera(client, true));
            }
            if (retreatHealingTick > 0 && ticks >= retreatHealingTick) {
                retreatHealingTick = -1;
                screenshot(client, "20-retreat-heal.png");
            }
            if (retreatHealingCaptured && !retreatResumedCaptured
                    && companion.getState() == CompanionState.COMBAT
                    && companion.getHealth() >= companion.getMaxHealth() * 0.7F) {
                retreatResumedCaptured = true;
                retreatResumedTick = ticks + 25;
                client.getServer().execute(() -> focusRetreatCamera(client, false));
            }
            if (retreatResumedTick > 0 && ticks >= retreatResumedTick) {
                retreatResumedTick = -1;
                screenshot(client, "21-retreat-resumed.png");
                retreatFinishTick = ticks + 15;
            }
            if (retreatFinishTick > 0 && ticks >= retreatFinishTick) {
                retreatFinishTick = -1;
                client.inGameHud.getChatHud().clear(true);
                client.getServer().execute(() -> prepareManagerScene(client));
                managerOpenTick = ticks + 20;
            }
            if (managerOpenTick > 0 && ticks >= managerOpenTick) {
                managerOpenTick = -1;
                client.setScreen(new CompanionManagerScreen());
                managerScreenshotTick = ticks + 15;
            }
            if (managerScreenshotTick > 0 && ticks >= managerScreenshotTick) {
                managerScreenshotTick = -1;
                screenshot(client, "22-companion-manager.png");
                openManagerRenamePreview(client);
                managerRenameTick = ticks + 10;
            }
            if (managerRenameTick > 0 && ticks >= managerRenameTick) {
                managerRenameTick = -1;
                screenshot(client, "23-manager-rename.png");
                client.setScreen(null);
                client.options.setPerspective(Perspective.FIRST_PERSON);
                client.player.setYaw(0.0F);
                client.player.setPitch(8.0F);
                ClientPlayNetworking.send(new CompanionBulkPayload(CompanionBulkPayload.LINE));
                managerFormationTick = ticks + 15;
            }
            if (managerFormationTick > 0 && ticks >= managerFormationTick) {
                managerFormationTick = -1;
                client.getServer().execute(() -> {
                    logManagerFormation(client);
                    // Step back so the whole row fits in frame, not just the two ends.
                    reframeManagerCamera(client);
                });
                managerShotTick = ticks + 25;
            }
            if (managerShotTick > 0 && ticks >= managerShotTick) {
                managerShotTick = -1;
                client.inGameHud.getChatHud().clear(true);
                client.inGameHud.setOverlayMessage(Text.empty(), false);
                screenshot(client, "24-manager-formation.png");
                client.getServer().execute(() -> prepareRandomNameScene(client));
                managerNamesTick = ticks + 15;
            }
            if (managerNamesTick > 0 && ticks >= managerNamesTick) {
                managerNamesTick = -1;
                client.getServer().execute(() -> logRandomNames(client));
                client.inGameHud.setOverlayMessage(Text.empty(), false);
                screenshot(client, "25-random-names.png");
                client.getServer().execute(() -> prepareAutoDefenseScene(client));
                managerDefenseTick = ticks + 20;
            }
            if (managerDefenseTick > 0 && ticks >= managerDefenseTick) {
                managerDefenseTick = -1;
                client.getServer().execute(() -> logAutoDefense(client));
                client.inGameHud.getChatHud().clear(true);
                client.inGameHud.setOverlayMessage(Text.empty(), false);
                screenshot(client, "26-auto-defense.png");
                client.getServer().execute(() -> prepareBreakThroughScene(client));
                managerBreakTick = ticks + 80;
            }
            if (managerBreakTick > 0 && ticks >= managerBreakTick) {
                managerBreakTick = -1;
                client.getServer().execute(() -> logBreakThrough(client));
                client.inGameHud.getChatHud().clear(true);
                client.inGameHud.setOverlayMessage(Text.empty(), false);
                screenshot(client, "27-break-through.png");
                client.getServer().execute(() -> preparePitEscapeScene(client));
                pitEscapeTick = ticks + 60;
            }
            if (pitEscapeTick > 0 && ticks >= pitEscapeTick) {
                pitEscapeTick = -1;
                client.getServer().execute(() -> logPitEscape(client));
                client.inGameHud.getChatHud().clear(true);
                client.inGameHud.setOverlayMessage(Text.empty(), false);
                screenshot(client, "28-pit-escape.png");
                managerFinishTick = ticks + 15;
            }
            if (managerFinishTick > 0 && ticks >= managerFinishTick) {
                managerFinishTick = -1;
                client.scheduleStop();
            } else if (ticks > 1500) {
                // Safety net: never hang the QA run if the companion stops short.
                client.scheduleStop();
            }
        }
    }

    private void tickFarmQa(MinecraftClient client) {
        ticks++;
        if (ticks == 1) {
            client.getServer().execute(() -> {
                ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
                var world = player.getServerWorld();
                CompanionEntity npc = (CompanionEntity) world.getEntityById(companionId);
                int surface = npc.getBlockY();
                npc.setMode(CompanionMode.STAY);
                npc.getCompanionInventory().clear();
                npc.addToInventory(new ItemStack(Items.OAK_LOG, 8));
                npc.addToInventory(new ItemStack(Items.IRON_INGOT, 3));
                npc.addToInventory(new ItemStack(Items.WHEAT_SEEDS, 32));
                world.setBlockState(new BlockPos(6, surface - 1, 3), Blocks.WATER.getDefaultState(), 3);
                npc.setCompanionName("Alice");
                npc.setMode(CompanionMode.FARM);
                player.getAbilities().flying = true;
                player.sendAbilitiesUpdate();
                player.teleport(world, -3.0, surface + 8, -12.0, 15.0F, 35.0F);
            });
        }
        if (ticks == 25) { client.setScreen(new CompanionScreen(companionId)); }
        if (ticks == 35) { screenshot(client, "38-auto-farm-controls.png"); }
        if (ticks == 40) { client.setScreen(null); }
        if (ticks > 80 && ticks % 40 == 0 && !farmQaReady) {
            client.getServer().execute(() -> {
                var world = client.getServer().getPlayerManager().getPlayer(client.player.getUuid()).getServerWorld();
                CompanionEntity npc = (CompanionEntity) world.getEntityById(companionId);
                BlockPos center = npc.getFarmCenter();
                if (center == null || !world.getBlockState(center).isOf(Blocks.WATER)) { return; }
                int crops = 0;
                for (BlockPos pos : BlockPos.iterate(center.add(-2, 1, -2), center.add(2, 1, 2))) {
                    if (world.getBlockState(pos).isOf(Blocks.WHEAT)) { crops++; }
                }
                if (crops >= 12) {
                    ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
                    player.teleport(world, center.getX() + 7.0, center.getY() + 10.0,
                            center.getZ() - 10.0, 30.0F, 40.0F);
                    CompanionMod.LOGGER.info("Farm QA: NPC crafted hoe/bucket and planted {} irrigated crops at {}", crops, center);
                    farmQaReady = true;
                }
            });
        }
        if (farmQaReady && farmQaShot < 0) { farmQaShot = ticks + 30; }
        if (ticks == farmQaShot) { screenshot(client, "39-autonomous-irrigated-garden.png"); }
        if (farmQaShot > 0 && ticks == farmQaShot + 15) { client.scheduleStop(); }
        if (ticks > 1600) { throw new IllegalStateException("Farmer did not complete an irrigated garden in time"); }
    }

    private void tickStorageQa(MinecraftClient client) {
        if (ticks == 135) {
            client.getServer().execute(() -> {
                ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
                var world = player.getServerWorld();
                int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, -16);
                storageQaChest = new BlockPos(0, surface, -16);
                world.setBlockState(storageQaChest, Blocks.CHEST.getDefaultState(), 3);
                CompanionEntity npc = (CompanionEntity) world.getEntityById(managerCompanionIds.get(0));
                npc.addToInventory(new ItemStack(Items.RAW_IRON, 7));
                npc.addToInventory(new ItemStack(Items.OAK_LOG, 8));
                player.teleport(world, 0.5, surface, -19.0, 0.0F, 10.0F);
            });
        }
        if (ticks == 137) { client.setScreen(new CompanionScreen(managerCompanionIds.get(0))); }
        if (ticks == 142) { screenshot(client, "37-single-npc-deposit-button.png"); }
        if (ticks == 145) { client.setScreen(new CompanionManagerScreen()); }
        if (ticks == 158) { screenshot(client, "33-store-resources-button.png"); }
        if (ticks == 160) { clickManagerLabel(client, "screen.companion.deposit"); }
        if (ticks == 205) { screenshot(client, "34-storing-resources-task.png"); }
        if (ticks == 245) {
            client.setScreen(null);
            client.getServer().execute(() -> {
                ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
                var world = player.getServerWorld();
                CompanionEntity npc = (CompanionEntity) world.getEntityById(managerCompanionIds.get(0));
                var chest = npc.getInventoryAt(storageQaChest);
                int iron = 0;
                for (int slot = 0; slot < chest.size(); slot++) {
                    if (chest.getStack(slot).isOf(Items.RAW_IRON)) { iron += chest.getStack(slot).getCount(); }
                }
                if (iron != 7 || npc.storage().ownedCount(storageQaChest, new ItemStack(Items.RAW_IRON)) != 7) {
                    throw new IllegalStateException("GUI deposit did not store and remember exactly seven raw iron");
                }
                chest.setStack(25, new ItemStack(Items.DIAMOND, 4));
                npc.recordGathered(new ItemStack(Items.DIAMOND));
                int taken = npc.storage().withdraw(storageQaChest, stack -> stack.isOf(Items.DIAMOND), 3);
                if (taken != 0 || npc.getPendingRequest() == null) {
                    throw new IllegalStateException("Player diamonds must trigger a permission question");
                }
                CompanionMod.LOGGER.info("Chest QA: GUI stored seven iron; foreign diamonds stayed untouched and requested approval");
            });
        }
        if (ticks == 258) { screenshot(client, "35-chest-permission-question.png"); }
        if (ticks == 270) {
            client.getServer().execute(() -> {
                ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
                var world = player.getServerWorld();
                CompanionEntity npc = (CompanionEntity) world.getEntityById(managerCompanionIds.get(0));
                int request = npc.getPendingRequest().id();
                client.getServer().getCommandManager().executeWithPrefix(player.getCommandSource(),
                        "companion answer_for " + npc.getUuidAsString() + " " + request + " 0");
                int taken = npc.storage().withdraw(storageQaChest, stack -> stack.isOf(Items.DIAMOND), 99);
                if (taken != 3 || npc.getInventoryAt(storageQaChest).getStack(25).getCount() != 1) {
                    throw new IllegalStateException("Scoped approval must allow exactly three diamonds");
                }
                CompanionMod.LOGGER.info("Chest QA complete: bulk GUI deposit, remembered quantities, NPC-scoped question and exact approval cap passed");
            });
        }
        if (ticks == 285) { screenshot(client, "36-chest-permission-approved.png"); }
        if (ticks == 300) { client.scheduleStop(); }
    }

    /**
     * Dedicated scene for the villager-style shelter: clears a stone plateau,
     * hands the companion a chest worth of planks, then waits for the real
     * player-paced build to finish before framing the house from the southwest.
     */
    private void tickShelterQa(MinecraftClient client) {
        ticks++;
        if (ticks == 1) {
            client.getServer().execute(() -> prepareShelterQa(client));
        }
        if (ticks > 20 && ticks % 20 == 0 && !shelterQaReady) {
            client.getServer().execute(() -> {
                CompanionEntity npc = serverCompanion(client);
                if (npc.getHomePos() != null) {
                    shelterQaReady = true;
                    CompanionMod.LOGGER.info("Shelter QA: house finished at home={} after {} ticks",
                            npc.getHomePos(), ticks);
                }
            });
        }
        if (shelterQaReady && shelterQaShotTick < 0) {
            shelterQaShotTick = ticks + 40;
        }
        if (shelterQaShotTick > 0 && ticks == shelterQaShotTick - 30) {
            client.getServer().execute(() -> frameShelterQa(client));
        }
        if (shelterQaShotTick > 0 && ticks == shelterQaShotTick) {
            client.getServer().execute(() -> logShelterQa(client));
            screenshot(client, "40-shelter-house.png");
        }
        if (shelterQaShotTick > 0 && ticks == shelterQaShotTick + 20) {
            client.scheduleStop();
        }
        if (ticks > 3600 && !shelterQaReady) {
            throw new IllegalStateException(
                    "Shelter QA: villager house never finished within 180 seconds");
        }
    }

    private void prepareShelterQa(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager()
                .getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 112, 26);
        // A clean stone plateau with six blocks of headroom for the 5x5 house.
        for (int x = 98; x <= 126; x++) {
            for (int z = 12; z <= 40; z++) {
                world.setBlockState(new BlockPos(x, surface - 1, z),
                        Blocks.STONE.getDefaultState(), 3);
                for (int dy = 0; dy <= 6; dy++) {
                    world.setBlockState(new BlockPos(x, surface + dy, z),
                            Blocks.AIR.getDefaultState(), 3);
                }
            }
        }
        CompanionEntity companion = serverCompanion(client);
        companion.getCompanionInventory().clear();
        companion.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        companion.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
        // Two full stacks so the 72-block blueprint is never supply-blocked.
        companion.addToInventory(new ItemStack(Items.OAK_PLANKS, 64));
        companion.addToInventory(new ItemStack(Items.OAK_PLANKS, 64));
        companion.setHomePos(null);
        companion.setShelterSupply(CompanionEntity.ShelterSupply.NONE);
        companion.teleport(world, 112.5, surface, 26.5,
                Set.<PositionFlag>of(), 0.0F, 0.0F);
        companion.setMode(CompanionMode.SHELTER);
        companion.setTask(CompanionTask.NONE);
        companion.setHealth(20.0F);
        companion.setHunger(20);
        // The owner stands to the south so the doorway faces the camera corner.
        player.getInventory().clear();
        player.playerScreenHandler.syncState();
        player.teleport(world, 112.5, surface, 33.5, 180.0F, 10.0F);
        client.options.setPerspective(Perspective.FIRST_PERSON);
        CompanionMod.LOGGER.info("Shelter QA: plateau ready at 112,{},26 for a 5x5 villager house",
                surface);
    }

    private void frameShelterQa(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager()
                .getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        CompanionEntity companion = serverCompanion(client);
        BlockPos home = companion.getHomePos();
        if (home == null) {
            return;
        }
        // Southwest, elevated: shows the front wall, the open doorway and the
        // stepped gable roof in one frame without cropping the ridge.
        player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(world, home.getX() + 2.5 - 8.0, home.getY() + 6.0,
                home.getZ() + 2.5 + 8.0, -135.0F, 22.0F);
    }

    private void logShelterQa(MinecraftClient client) {
        CompanionEntity companion = serverCompanion(client);
        BlockPos home = companion.getHomePos();
        if (home == null) {
            CompanionMod.LOGGER.warn("Shelter QA: no home recorded");
            return;
        }
        var world = companion.getWorld();
        int planks = 0;
        int lowerAir = 0;
        int upperAir = 0;
        int roof = 0;
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                for (int y = 0; y <= 5; y++) {
                    if (world.getBlockState(home.add(x, y, z)).isOf(Blocks.OAK_PLANKS)) {
                        planks++;
                    }
                }
                if (x != 0 && x != 4 && z != 0 && z != 4) {
                    continue;
                }
                if (world.getBlockState(home.add(x, 1, z)).isAir()) {
                    lowerAir++;
                }
                if (world.getBlockState(home.add(x, 2, z)).isAir()) {
                    upperAir++;
                }
            }
        }
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) {
                for (int y = 3; y <= 5; y++) {
                    if (!world.getBlockState(home.add(x, y, z)).isAir()) {
                        roof++;
                    }
                }
            }
        }
        CompanionMod.LOGGER.info(
                "Shelter QA: home={} planks={} doorway={} windows={} roof={} state={} companion={}",
                home, planks, lowerAir == 1, upperAir == 4, roof == 45,
                companion.getState(), companion.getBlockPos());
    }

    /**
     * Dedicated scene for animal husbandry: a fenced pen with two cows and the
     * companion inside holding wheat. The camera waits for a cow to fall in
     * love so the screenshot catches the feeding hearts.
     */
    private void tickRanchQa(MinecraftClient client) {
        ticks++;
        if (ticks == 1) {
            client.getServer().execute(() -> prepareRanchQa(client));
        }
        if (ticks % 100 == 0) {
            client.getServer().execute(() -> {
                CompanionEntity npc = serverCompanion(client);
                CompanionMod.LOGGER.info("Ranch QA tick {}: task={} pen={} pos={} held={}",
                        ticks, npc.getTask(), npc.getRanchPenPos(), npc.getBlockPos(),
                        npc.getMainHandStack().getItem());
            });
        }
        if (ticks > 10 && ticks % 5 == 0 && !ranchQaReady) {
            client.getServer().execute(() -> {
                CompanionEntity npc = serverCompanion(client);
                boolean loving = !npc.getWorld().getEntitiesByClass(CowEntity.class,
                        npc.getBoundingBox().expand(8.0), CowEntity::isInLove).isEmpty();
                if (loving) {
                    ranchQaReady = true;
                    CompanionMod.LOGGER.info("Ranch QA: a cow is in love after {} ticks", ticks);
                }
            });
        }
        if (ranchQaReady && ranchQaShotTick < 0) {
            // Frame at once and shoot after the chunks finish meshing; a third
            // cow keeps feeding, so hearts are still in the air.
            ranchQaShotTick = ticks + 20;
            client.getServer().execute(() -> frameRanchQa(client));
        }
        if (ranchQaShotTick > 0 && ticks == ranchQaShotTick) {
            CompanionMod.LOGGER.info("Ranch QA: client gate state {}",
                    client.world.getBlockState(ranchQaGate));
            client.getServer().execute(() -> logRanchQa(client));
            screenshot(client, "41-ranch-pen.png");
        }
        if (ranchQaShotTick > 0 && ticks == ranchQaShotTick + 20) {
            client.scheduleStop();
        }
        if (ticks > 1200 && !ranchQaReady) {
            throw new IllegalStateException(
                    "Ranch QA: the cows never fell in love within 60 seconds");
        }
    }

    private void prepareRanchQa(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager()
                .getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        // The scene sits far from spawn, so load its chunks before asking for
        // the surface height; an unloaded column reports the world bottom.
        world.getChunk(60 >> 4, 26 >> 4);
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 60, 26);
        BlockPos center = new BlockPos(60, surface, 26);
        // A clean stone plateau wide enough for the pen and the camera.
        for (int x = -10; x <= 10; x++) {
            for (int z = -10; z <= 10; z++) {
                world.setBlockState(center.add(x, -1, z), Blocks.STONE.getDefaultState(), 3);
                for (int dy = 0; dy <= 4; dy++) {
                    world.setBlockState(center.add(x, dy, z), Blocks.AIR.getDefaultState(), 3);
                }
            }
        }
        // 7x7 fence ring with the gate on the south side, facing the camera.
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (Math.abs(dx) != 3 && Math.abs(dz) != 3) {
                    continue;
                }
                BlockPos pos = center.add(dx, 0, dz);
                if (dx == 0 && dz == 3) {
                    world.setBlockState(pos, Blocks.OAK_FENCE_GATE.getDefaultState()
                            .with(FenceGateBlock.FACING, Direction.SOUTH)
                            .with(FenceGateBlock.OPEN, false), 3);
                } else {
                    world.setBlockState(pos, Blocks.OAK_FENCE.getDefaultState(), 3);
                }
            }
        }
        CowEntity first = spawnRanchCow(world, center.add(-1, 0, 0));
        CowEntity second = spawnRanchCow(world, center.add(1, 0, 0));
        CowEntity third = spawnRanchCow(world, center.add(0, 0, -2));
        CompanionEntity companion = serverCompanion(client);
        companion.getCompanionInventory().clear();
        companion.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        companion.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
        companion.addToInventory(new ItemStack(Items.WHEAT, 8));
        companion.setHealth(20.0F);
        companion.setHunger(20);
        companion.teleport(world, center.getX() + 0.5, center.getY(), center.getZ() + 0.5,
                Set.<PositionFlag>of(), 180.0F, 0.0F);
        companion.setRanchPenPos(center.add(0, 0, 3));
        ranchQaGate = center.add(0, 0, 3);
        companion.setMode(CompanionMode.FOLLOW);
        companion.setTask(CompanionTask.RANCH);
        player.getInventory().clear();
        player.playerScreenHandler.syncState();
        player.teleport(world, center.getX() + 0.5, center.getY(), center.getZ() + 8.5,
                180.0F, 14.0F);
        client.options.setPerspective(Perspective.FIRST_PERSON);
        CompanionMod.LOGGER.info("Ranch QA: pen ready at {} with cows {} and {}",
                center, first.getBlockPos(), second.getBlockPos());
    }

    private static CowEntity spawnRanchCow(net.minecraft.server.world.ServerWorld world, BlockPos pos) {
        CowEntity cow = EntityType.COW.create(world);
        cow.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        cow.setPersistent();
        world.spawnEntity(cow);
        return cow;
    }

    private void frameRanchQa(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager()
                .getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        CompanionEntity companion = serverCompanion(client);
        BlockPos pen = companion.getRanchPenPos();
        if (pen == null) {
            return;
        }
        BlockPos center = pen.offset(Direction.NORTH, 3);
        player.changeGameMode(GameMode.SPECTATOR);
        // South of the pen, slightly above the fence, looking north over the herd.
        player.teleport(world, center.getX() + 0.5, center.getY() + 4.0,
                center.getZ() + 9.5, 180.0F, 24.0F);
    }

    private void logRanchQa(MinecraftClient client) {
        CompanionEntity companion = serverCompanion(client);
        BlockPos pen = companion.getRanchPenPos();
        if (pen == null) {
            CompanionMod.LOGGER.warn("Ranch QA: no pen recorded");
            return;
        }
        var world = companion.getWorld();
        BlockPos center = pen.offset(Direction.NORTH, 3);
        int fences = 0;
        int gateOpen = -1;
        for (BlockPos pos : BlockPos.iterate(center.add(-4, -1, -4), center.add(4, 1, 4))) {
            var state = world.getBlockState(pos);
            if (state.isIn(net.minecraft.registry.tag.BlockTags.FENCES)) {
                fences++;
            }
            if (state.getBlock() instanceof FenceGateBlock) {
                gateOpen = state.get(FenceGateBlock.OPEN) ? 1 : 0;
            }
        }
        net.minecraft.util.math.Box herd = new net.minecraft.util.math.Box(
                center.getX() - 3.0, center.getY() - 1.0, center.getZ() - 3.0,
                center.getX() + 4.0, center.getY() + 3.0, center.getZ() + 4.0);
        int cows = world.getEntitiesByClass(CowEntity.class, herd, CowEntity::isAlive).size();
        int loving = world.getEntitiesByClass(CowEntity.class, herd, CowEntity::isInLove).size();
        CompanionMod.LOGGER.info(
                "Ranch QA: gate={} fences={} gateOpen={} cows={} loving={} held={} state={} pos={}",
                pen, fences, gateOpen, cows, loving, companion.getMainHandStack(),
                companion.getState(), companion.getBlockPos());
    }

    private void prepare(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        world.setTimeOfDay(6000);
        world.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, client.getServer());
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        player.teleport(world, 0.5, surface, 0.5, 0.0F, 5.0F);
        CompanionEntity companion = ModEntities.COMPANION.create(world);
        if (companion == null) {
            throw new IllegalStateException("Could not create the QA companion");
        }
        companion.refreshPositionAndAngles(0.5, surface, 3.5, 180.0F, 0.0F);
        companion.setOwner(player);
        companion.setPersistent();
        world.spawnEntity(companion);
        companionId = companion.getId();
        CompanionMod.LOGGER.info("Visual QA: spawned companion {} named {} at {}", companionId,
                companion.getCompanionName(), new BlockPos(0, surface, 3));
    }

    private void prepareFishingPond(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                BlockPos pos = new BlockPos(10 + dx, surface, 8 + dz);
                world.setBlockState(pos.down(), Blocks.STONE.getDefaultState(), 3);
                boolean rim = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                world.setBlockState(pos, rim ? Blocks.STONE.getDefaultState()
                        : Blocks.WATER.getDefaultState(), 3);
                world.setBlockState(pos.up(), Blocks.AIR.getDefaultState(), 3);
            }
        }
        CompanionEntity companion = serverCompanion(client);
        companion.teleport(world, 5.5, surface, 8.5,
                Set.<PositionFlag>of(), 90.0F, 0.0F);
        companion.setMode(CompanionMode.FISH);
        companion.addToInventory(new ItemStack(Items.STICK, 3));
        companion.addToInventory(new ItemStack(Items.STRING, 2));
        CompanionMod.LOGGER.info("Visual QA: fishing pond built at 10,{},8", surface);
    }

    /** Builds a deep pool and puts owner and companion under the surface together. */
    private void prepareDivePool(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        for (int x = 14; x <= 18; x++) {
            for (int z = 2; z <= 6; z++) {
                world.setBlockState(new BlockPos(x, surface - 6, z),
                        Blocks.STONE.getDefaultState(), 3);
                for (int y = -5; y <= -1; y++) {
                    world.setBlockState(new BlockPos(x, surface + y, z),
                            Blocks.WATER.getDefaultState(), 3);
                }
                world.setBlockState(new BlockPos(x, surface + 1, z),
                        Blocks.AIR.getDefaultState(), 3);
            }
        }
        player.teleport(world, 16.5, surface - 1.5, 3.5, 0.0F, 55.0F);
        CompanionEntity companion = serverCompanion(client);
        companion.teleport(world, 16.5, surface - 4.0, 6.0,
                Set.<PositionFlag>of(), 180.0F, 0.0F);
        companion.setMode(CompanionMode.FOLLOW);
        CompanionMod.LOGGER.info("Visual QA: dive pool built under y={}", surface);
    }

    /** Builds a walled chasm between the owner and the companion to show auto-bridging. */
    private void prepareAutoBridge(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 31, 0);
        // Closed three-wide corridor so pathfinding cannot walk around the chasm.
        for (int x = 29; x <= 50; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int dy = 0; dy <= 4; dy++) {
                    world.setBlockState(new BlockPos(x, surface + dy, z),
                            Blocks.AIR.getDefaultState(), 3);
                }
            }
            for (int dy = 0; dy <= 2; dy++) {
                world.setBlockState(new BlockPos(x, surface + dy, -2),
                        Blocks.STONE.getDefaultState(), 3);
                world.setBlockState(new BlockPos(x, surface + dy, 2),
                        Blocks.STONE.getDefaultState(), 3);
            }
        }
        for (int z = -2; z <= 2; z++) {
            for (int dy = 0; dy <= 2; dy++) {
                world.setBlockState(new BlockPos(29, surface + dy, z),
                        Blocks.STONE.getDefaultState(), 3);
                world.setBlockState(new BlockPos(50, surface + dy, z),
                        Blocks.STONE.getDefaultState(), 3);
            }
        }
        for (int x = 30; x <= 49; x++) {
            boolean gap = x >= 34 && x <= 37;
            for (int z = -1; z <= 1; z++) {
                if (gap) {
                    for (int y = -8; y <= -1; y++) {
                        world.setBlockState(new BlockPos(x, surface + y, z),
                                Blocks.AIR.getDefaultState(), 3);
                    }
                    world.setBlockState(new BlockPos(x, surface - 9, z),
                            Blocks.STONE.getDefaultState(), 3);
                } else {
                    world.setBlockState(new BlockPos(x, surface - 1, z),
                            Blocks.STONE.getDefaultState(), 3);
                }
            }
        }
        CompanionEntity companion = serverCompanion(client);
        companion.teleport(world, 31.5, surface, 0.5,
                Set.<PositionFlag>of(), -90.0F, 0.0F);
        companion.setMode(CompanionMode.FOLLOW);
        companion.addToInventory(new ItemStack(Items.COBBLESTONE, 16));
        player.teleport(world, 40.5, surface, 0.5, 90.0F, 14.0F);
        CompanionMod.LOGGER.info("Visual QA: auto-bridge chasm built from x=34 to x=37 at y={}",
                surface);
    }

    /** Sends the companion back to the camera wearing a full suit of diamond armor. */
    private void prepareArmorShowcase(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        CompanionEntity companion = serverCompanion(client);
        companion.setMode(CompanionMode.STAY);
        companion.setHealth(companion.getMaxHealth());
        companion.teleport(world, 0.5, surface, 6.5,
                Set.<PositionFlag>of(), 180.0F, 0.0F);
        companion.addToInventory(new ItemStack(Items.DIAMOND_HELMET));
        companion.addToInventory(new ItemStack(Items.DIAMOND_CHESTPLATE));
        companion.addToInventory(new ItemStack(Items.DIAMOND_LEGGINGS));
        companion.addToInventory(new ItemStack(Items.DIAMOND_BOOTS));
        // The regular gear check picks the suit up within two seconds.
        player.getInventory().clear();
        player.playerScreenHandler.syncState();
        player.teleport(world, 0.5, surface, 3.5, 0.0F, 8.0F);
        CompanionMod.LOGGER.info("Visual QA: armor showcase staged at 0,{},6", surface);
    }

    /** Stages a wounded companion and a husk so it runs, eats and returns. */
    private void prepareRetreatScene(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        client.getServer().setDifficulty(Difficulty.EASY, true);
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 66, 20);
        for (int x = 46; x <= 88; x++) {
            for (int z = 14; z <= 27; z++) {
                world.setBlockState(new BlockPos(x, surface - 1, z),
                        Blocks.STONE.getDefaultState(), 3);
                for (int y = 0; y <= 5; y++) {
                    world.setBlockState(new BlockPos(x, surface + y, z),
                            Blocks.AIR.getDefaultState(), 3);
                }
            }
        }
        CompanionEntity companion = serverCompanion(client);
        companion.teleport(world, 66.5, surface, 20.5,
                Set.<PositionFlag>of(), -90.0F, 0.0F);
        companion.setMode(CompanionMode.FIGHT);
        // Bread is the only food, so the healing bites are visible in the log.
        var pack = companion.getCompanionInventory();
        for (int slot = 0; slot < pack.size(); slot++) {
            pack.setStack(slot, ItemStack.EMPTY);
        }
        pack.markDirty();
        companion.addToInventory(new ItemStack(Items.BREAD, 10));
        companion.addToInventory(new ItemStack(Items.DIAMOND_SWORD));
        companion.setHealth(6.0F);

        HuskEntity husk = EntityType.HUSK.create(world);
        if (husk != null) {
            husk.refreshPositionAndAngles(70.5, surface, 20.5, -90.0F, 0.0F);
            husk.setPersistent();
            // A slowed husk keeps the staged chase readable while still being a threat.
            husk.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 20 * 600, 2));
            world.spawnEntity(husk);
            retreatHuskId = husk.getId();
        }
        player.getInventory().clear();
        player.playerScreenHandler.syncState();
        player.teleport(world, 44.5, surface, 20.5, -90.0F, 6.0F);
        CompanionMod.LOGGER.info("Visual QA: retreat scene staged at 66,{},20 with husk at 70",
                surface);
    }

    /** Stages named companions with different jobs for the C-key manager. */
    private void prepareManagerScene(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        // The lawn also covers the camera spot after the line-up step-back.
        for (int x = -10; x <= 10; x++) {
            for (int z = -17; z <= -1; z++) {
                world.setBlockState(new BlockPos(x, surface - 1, z),
                        Blocks.GRASS_BLOCK.getDefaultState(), 3);
                for (int y = 0; y <= 4; y++) {
                    world.setBlockState(new BlockPos(x, surface + y, z),
                            Blocks.AIR.getDefaultState(), 3);
                }
            }
        }

        managerCompanionIds.clear();
        // The retreat husk is still Alice's attacker, so drop both before the parade.
        if (world.getEntityById(retreatHuskId) instanceof net.minecraft.entity.Entity husk) {
            husk.discard();
        }
        for (net.minecraft.entity.ItemEntity drop : world.getEntitiesByClass(
                net.minecraft.entity.ItemEntity.class,
                new net.minecraft.util.math.Box(-10.0, surface - 2.0, -17.0,
                        10.0, surface + 4.0, -1.0), drop -> true)) {
            drop.discard();
        }
        CompanionEntity linh = serverCompanion(client);
        linh.teleport(world, -2.0, surface, -4.5, Set.<PositionFlag>of(), 180.0F, 0.0F);
        linh.setCompanionName("Alice");
        linh.setMode(CompanionMode.FARM);
        linh.setTask(CompanionTask.GUARD);
        // Drop the retreat bread so she settles out of the eating animation.
        var pack = linh.getCompanionInventory();
        for (int slot = 0; slot < pack.size(); slot++) {
            pack.setStack(slot, ItemStack.EMPTY);
        }
        pack.markDirty();
        linh.setEating(false);
        linh.setFleeing(false);
        linh.setAttacker(null);
        linh.setTarget(null);
        linh.setHunger(9);
        linh.setHealth(15.0F);
        linh.setLanguage(CompanionLanguage.EN);
        linh.refreshState();
        managerCompanionIds.add(linh.getId());

        managerCompanionIds.add(spawnManagerCompanion(world, player, "Blake", 0.0, surface,
                -4.5, CompanionMode.MINE_STONE, CompanionTask.NONE, 17, 20.0F,
                new ItemStack(Items.STONE_PICKAXE)));
        // A sword keeps the fight-mode gear check from asking the owner for planks.
        managerCompanionIds.add(spawnManagerCompanion(world, player, "Maya", 2.0, surface,
                -4.5, CompanionMode.FIGHT, CompanionTask.EXPLORE, 14, 12.0F,
                new ItemStack(Items.IRON_SWORD)));

        if (Boolean.getBoolean("companion.managerQa")) {
            for (int i = 4; i <= 12; i++) {
                managerCompanionIds.add(spawnManagerCompanion(world, player, "NPC " + i,
                        -4.0 + i % 5 * 1.6, surface, -3.0 + i / 5,
                        CompanionMode.STAY, CompanionTask.NONE, 20, 20.0F, ItemStack.EMPTY));
            }
        }

        player.teleport(world, 0.5, surface, -11.5, 0.0F, 8.0F);
        CompanionMod.LOGGER.info("Visual QA: manager scene staged with companions {}",
                managerCompanionIds);
    }

    private int spawnManagerCompanion(net.minecraft.server.world.ServerWorld world,
                                      ServerPlayerEntity owner, String name, double x,
                                      double y, double z, CompanionMode mode,
                                      CompanionTask task, int hunger, float health,
                                      ItemStack held) {
        CompanionEntity companion = ModEntities.COMPANION.create(world);
        if (companion == null) {
            throw new IllegalStateException("Could not create the manager companion");
        }
        companion.refreshPositionAndAngles(x, y, z, 180.0F, 0.0F);
        companion.setOwner(owner);
        companion.setPersistent();
        companion.setCompanionName(name);
        // Gear first, so the mode's tool check equips it instead of asking for materials.
        if (!held.isEmpty()) {
            companion.addToInventory(held);
        }
        companion.setMode(mode);
        companion.setTask(task);
        companion.setHunger(hunger);
        companion.setHealth(health);
        world.spawnEntity(companion);
        return companion.getId();
    }

    private void reframeManagerCamera(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        player.teleport(world, 0.5, surface, -13.0, 0.0F, 8.0F);
    }

    /** Focused UI smoke test for the C binding, per-NPC orders and 5-column formation. */
    private void tickManagerQa(MinecraftClient client) {
        ticks++;
        if (ticks == 1) {
            client.getServer().execute(() -> prepareManagerScene(client));
        }
        if (ticks == 20 || ticks == 65) {
            client.setScreen(null);
            // This development profile may retain the old F binding from a prior run.
            for (var binding : client.options.allKeys) {
                if (binding.getTranslationKey().equals("key.companion.manager")) {
                    if (!binding.getDefaultKey().equals(InputUtil.fromKeyCode(67, 0))) {
                        throw new IllegalStateException("Manager default must be C");
                    }
                    binding.setBoundKey(binding.getDefaultKey());
                    binding.setPressed(true);
                }
            }
            net.minecraft.client.option.KeyBinding.updateKeysByCode();
            net.minecraft.client.option.KeyBinding.onKeyPressed(InputUtil.fromKeyCode(67, 0));
        }
        if (ticks == 22 || ticks == 67) {
            for (var binding : client.options.allKeys) {
                if (binding.getTranslationKey().equals("key.companion.manager")) {
                    binding.setPressed(false);
                }
            }
        }
        if (ticks == 35) {
            if (!(client.currentScreen instanceof CompanionManagerScreen)) {
                throw new IllegalStateException("C did not open the manager");
            }
            screenshot(client, "29-manager-c-roster.png");
            clickManagerLabel(client, "screen.companion.manager.row.orders");
        }
        if (ticks == 40) {
            screenshot(client, "30-manager-npc-orders.png");
            clickManagerLabel(client, "screen.companion.mode.short.mine_iron");
        }
        if (ticks == 55) {
            client.getServer().execute(() -> {
                var world = client.getServer().getPlayerManager()
                        .getPlayer(client.player.getUuid()).getServerWorld();
                long ordered = managerCompanionIds.stream().map(world::getEntityById)
                        .filter(entity -> entity instanceof CompanionEntity npc
                                && npc.getMode() == CompanionMode.MINE_IRON).count();
                if (ordered != 1) {
                    throw new IllegalStateException("Individual order changed " + ordered + " NPCs");
                }
                CompanionMod.LOGGER.info("Manager QA: C opened roster; exactly one NPC received mine iron");
            });
            client.currentScreen.keyPressed(67, 0, 0);
            if (client.currentScreen != null) {
                throw new IllegalStateException("C did not close the manager");
            }
        }
        if (ticks == 75) {
            openManagerRenamePreview(client);
        }
        if (ticks == 80) {
            screenshot(client, "31-manager-rename.png");
        }
        if (ticks == 85) {
            client.setScreen(null);
            client.options.setPerspective(Perspective.FIRST_PERSON);
            ClientPlayNetworking.send(new CompanionBulkPayload(CompanionBulkPayload.LINE));
        }
        if (ticks == 105) {
            client.getServer().execute(() -> {
                logManagerFormation(client);
                ServerPlayerEntity player = client.getServer().getPlayerManager()
                        .getPlayer(client.player.getUuid());
                player.getAbilities().flying = true;
                player.sendAbilitiesUpdate();
                player.teleport(player.getServerWorld(), 0.5, player.getY() + 6, -18.5,
                        0.0F, 28.0F);
            });
        }
        if (ticks == 125) {
            client.inGameHud.getChatHud().clear(true);
            screenshot(client, "32-manager-rows-of-five.png");
        }
        if (Boolean.getBoolean("companion.storageQa")) {
            tickStorageQa(client);
        } else if (ticks == 140) {
            CompanionMod.LOGGER.info("Manager QA complete: C binding, roster, orders, rename and 12-NPC formation");
            client.scheduleStop();
        }
    }

    private void clickManagerLabel(MinecraftClient client, String translationKey) {
        for (Element child : client.currentScreen.children()) {
            if (child instanceof ClickableWidget widget && widget.visible
                    && widget.getMessage().getString().equals(Text.translatable(translationKey).getString())) {
                widget.onClick(widget.getX() + 2, widget.getY() + 2);
                return;
            }
        }
        throw new IllegalStateException("Missing manager button: " + translationKey);
    }

    /**
     * Replaces the manager line-up with four companions that were never given a
     * name, so the screenshot proves the automatic random nameplates.
     */
    private void prepareRandomNameScene(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        for (int id : managerCompanionIds) {
            if (world.getEntityById(id) instanceof CompanionEntity companion) {
                companion.discard();
            }
        }
        managerCompanionIds.clear();
        randomNameIds.clear();
        for (int i = 0; i < 4; i++) {
            CompanionEntity companion = ModEntities.COMPANION.create(world);
            if (companion == null) {
                throw new IllegalStateException("Could not create the random-name companion");
            }
            double x = -3.0 + i * 2.0;
            companion.refreshPositionAndAngles(x, surface, -6.5, 180.0F, 0.0F);
            // No explicit name: adopt() must hand out a fresh random one.
            companion.setOwner(player);
            companion.setPersistent();
            world.spawnEntity(companion);
            companion.setMode(CompanionMode.STAY);
            // Face the camera so the screenshot shows the nameplates over the faces.
            companion.setYaw(180.0F);
            companion.setHeadYaw(180.0F);
            companion.setBodyYaw(180.0F);
            randomNameIds.add(companion.getId());
        }
        player.teleport(world, 0.5, surface, -13.0, 0.0F, 8.0F);
        // The QA tick bails out when its tracked companion disappears, so keep
        // tracking one of the fresh ones after the manager line-up is gone.
        companionId = randomNameIds.get(0);
        CompanionMod.LOGGER.info("Visual QA: random-name scene staged with {} companions",
                randomNameIds.size());
    }

    /** Rerolls accidental duplicates, then logs the names the auto-namer chose. */
    private void logRandomNames(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        Set<String> seen = new HashSet<>();
        StringBuilder names = new StringBuilder();
        for (int id : randomNameIds) {
            if (world.getEntityById(id) instanceof CompanionEntity companion) {
                if (!seen.add(companion.getCompanionName())) {
                    // Same-tick spawns can miss each other; a blank rename rerolls.
                    companion.setCompanionName("");
                    seen.add(companion.getCompanionName());
                }
                names.append(String.format(" #%d=%s", id, companion.getCompanionName()));
            }
        }
        CompanionMod.LOGGER.info("Visual QA: random names{}", names);
    }

    /**
     * Leaves one companion farming and drops a zombie a few blocks away so the
     * screenshot proves it turns and fights without being hit or ordered.
     */
    private void prepareAutoDefenseScene(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 0, 0);
        if (randomNameIds.size() > 1) {
            for (int id : randomNameIds.subList(1, randomNameIds.size())) {
                if (world.getEntityById(id) instanceof CompanionEntity extra) {
                    extra.discard();
                }
            }
            randomNameIds.subList(1, randomNameIds.size()).clear();
        }
        if (!(world.getEntityById(randomNameIds.get(0)) instanceof CompanionEntity defender)) {
            return;
        }
        defender.teleport(world, -2.0, surface, -5.5, Set.<PositionFlag>of(), 180.0F, 0.0F);
        defender.setMode(CompanionMode.FARM);
        defender.setTask(CompanionTask.NONE);
        defender.setHealth(20.0F);
        defender.setHunger(20);

        // A husk instead of a zombie: same threat, but it does not burn at noon.
        HuskEntity threat = EntityType.HUSK.create(world);
        if (threat == null) {
            return;
        }
        threat.refreshPositionAndAngles(2.5, surface, -9.0, 0.0F, 0.0F);
        threat.setAiDisabled(true);
        world.spawnEntity(threat);
        autoDefenseThreatId = threat.getId();
        CompanionMod.LOGGER.info("Visual QA: auto-defence scene with {} and threat #{}",
                defender.getCompanionName(), autoDefenseThreatId);
    }

    private void logAutoDefense(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        if (world.getEntityById(randomNameIds.get(0)) instanceof CompanionEntity defender) {
            String threat = world.getEntityById(autoDefenseThreatId) == null
                    ? "missing" : String.format("distance=%.2f canSee=%s",
                    Math.sqrt(defender.squaredDistanceTo(world.getEntityById(autoDefenseThreatId))),
                    defender.canSee(world.getEntityById(autoDefenseThreatId)));
            CompanionMod.LOGGER.info(
                    "Visual QA: auto-defence mode={} state={} target={} fleeing={} eating={} age={} threat[{}]",
                    defender.getMode(), defender.getState(),
                    defender.getTarget() == null ? "none" : defender.getTarget().getId(),
                    defender.isFleeing(), defender.isEating(), defender.age, threat);
        }
    }

    /**
     * Seals the companion in a short corridor behind a three-high dirt wall and
     * puts the camera on the far side, so the screenshot shows the tunnel it
     * dug with a shovel instead of climbing or giving up.
     */
    private void prepareBreakThroughScene(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager()
                .getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        // The camera already stands on the flat test ground; reuse its height so
        // the corridor is not skewed by terrain the wall later adds.
        int surface = player.getBlockY();
        if (autoDefenseThreatId >= 0) {
            if (world.getEntityById(autoDefenseThreatId) != null) {
                world.getEntityById(autoDefenseThreatId).discard();
            }
            autoDefenseThreatId = -1;
        }
        // A closed stone corridor with a solid dirt wall across it.
        for (int x = 56; x <= 72; x++) {
            for (int z = -2; z <= 2; z++) {
                world.setBlockState(new BlockPos(x, surface - 1, z),
                        Blocks.STONE.getDefaultState(), 3);
                for (int dy = 0; dy <= 4; dy++) {
                    world.setBlockState(new BlockPos(x, surface + dy, z),
                            Blocks.AIR.getDefaultState(), 3);
                }
                if (Math.abs(z) == 2) {
                    for (int dy = 0; dy <= 2; dy++) {
                        world.setBlockState(new BlockPos(x, surface + dy, z),
                                Blocks.STONE.getDefaultState(), 3);
                    }
                }
            }
        }
        for (int z = -2; z <= 2; z++) {
            for (int dy = 0; dy <= 2; dy++) {
                world.setBlockState(new BlockPos(62, surface + dy, z),
                        Blocks.DIRT.getDefaultState(), 3);
                // Cap both corridor ends so pathfinding cannot simply walk around.
                world.setBlockState(new BlockPos(56, surface + dy, z),
                        Blocks.STONE.getDefaultState(), 3);
                world.setBlockState(new BlockPos(72, surface + dy, z),
                        Blocks.STONE.getDefaultState(), 3);
            }
        }
        CompanionEntity companion = serverCompanion(client);
        companion.getCompanionInventory().clear();
        companion.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        companion.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
        companion.addToInventory(new ItemStack(Items.WOODEN_SHOVEL));
        companion.teleport(world, 59.5, surface, 0.5,
                Set.<PositionFlag>of(), -90.0F, 0.0F);
        companion.setMode(CompanionMode.FOLLOW);
        companion.setTask(CompanionTask.NONE);
        companion.setHealth(20.0F);
        companion.setHunger(20);
        // Keep the foreground hand empty so the tunnel and shovel stay the focus.
        player.getInventory().clear();
        player.playerScreenHandler.syncState();
        player.teleport(world, 67.5, surface, 0.5, 90.0F, 5.0F);
        client.options.setPerspective(Perspective.FIRST_PERSON);
        CompanionMod.LOGGER.info("Visual QA: break-through scene wall at 62,{},{}-{}",
                surface, -2, 0);
    }

    private void logBreakThrough(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager()
                .getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        CompanionEntity companion = serverCompanion(client);
        int surface = player.getBlockY();
        CompanionMod.LOGGER.info(
                "Visual QA: break-through hole={} {} hand={} shovelTier={} pos={} dirt={} state={}",
                world.getBlockState(new BlockPos(62, surface, 0)),
                world.getBlockState(new BlockPos(62, surface + 1, 0)),
                companion.getMainHandStack(), companion.getToolTier(ToolKind.SHOVEL),
                companion.getBlockPos(), countItem(companion, Items.DIRT),
                companion.getState());
    }

    /**
     * Drops the companion into the corner of a 2x2 stone pit three blocks deep
     * with a handful of dirt and watches it pillar out, so the screenshot
     * shows both the wide hole and the block it places under its feet.
     */
    private void preparePitEscapeScene(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager()
                .getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 90, 0);
        for (int x = 85; x <= 95; x++) {
            for (int z = -5; z <= 5; z++) {
                for (int dy = -1; dy <= 2; dy++) {
                    world.setBlockState(new BlockPos(x, surface + dy, z),
                            Blocks.STONE.getDefaultState(), 3);
                }
                for (int dy = 3; dy <= 6; dy++) {
                    world.setBlockState(new BlockPos(x, surface + dy, z),
                            Blocks.AIR.getDefaultState(), 3);
                }
            }
        }
        // Carve a 2x2 hole three blocks deep in the middle of the plateau.
        for (int x = 89; x <= 90; x++) {
            for (int z = -1; z <= 0; z++) {
                for (int dy = 0; dy <= 2; dy++) {
                    world.setBlockState(new BlockPos(x, surface + dy, z),
                            Blocks.AIR.getDefaultState(), 3);
                }
            }
        }
        CompanionEntity companion = world.getEntityById(companionId) instanceof CompanionEntity main
                && main.isAlive() ? main : serverCompanion(client);
        companion.getCompanionInventory().clear();
        companion.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        companion.setStackInHand(Hand.OFF_HAND, ItemStack.EMPTY);
        companion.addToInventory(new ItemStack(Items.SAND, 8));
        // Start in the far corner of the hole so the camera can still see the
        // sand column after the companion climbs out.
        companion.teleport(world, 89.5, surface, -0.5,
                Set.<PositionFlag>of(), 0.0F, 0.0F);
        // STAY proves the escape also works while standing still, and keeps the
        // companion beside the hole instead of running at the camera.
        companion.setMode(CompanionMode.STAY);
        companion.setTask(CompanionTask.NONE);
        companion.setHealth(20.0F);
        companion.setHunger(20);
        player.getInventory().clear();
        player.playerScreenHandler.syncState();
        // Frame both the sand column in the hole and the companion on the rim:
        // a shallow downward angle from further back keeps neither at an edge.
        player.teleport(world, 93.5, surface + 3, 4.5, 140.0F, 26.0F);
        client.options.setPerspective(Perspective.FIRST_PERSON);
        CompanionMod.LOGGER.info("Visual QA: pit escape scene at 89,{},0", surface);
    }

    private void logPitEscape(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager()
                .getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        CompanionEntity companion = world.getEntityById(companionId) instanceof CompanionEntity main
                && main.isAlive() ? main : serverCompanion(client);
        int surface = player.getBlockY() - 3;
        CompanionMod.LOGGER.info(
                "Visual QA: pit escape playerY={} feet={} target={} sand={} column={} {} {} pos={} state={}",
                player.getBlockY(), companion.getBlockY(), companion.escapeTargetY(),
                countItem(companion, Items.SAND),
                world.getBlockState(new BlockPos(89, surface, -1)),
                world.getBlockState(new BlockPos(89, surface + 1, -1)),
                world.getBlockState(new BlockPos(89, surface + 2, -1)),
                companion.getBlockPos(), companion.getState());
    }

    private void openManagerRenamePreview(MinecraftClient client) {
        if (!(client.currentScreen instanceof CompanionManagerScreen manager)) {
            return;
        }
        Text rename = Text.translatable("screen.companion.manager.row.rename");
        for (Element child : manager.children()) {
            if (child instanceof ClickableWidget button && button.getMessage().equals(rename)) {
                button.mouseClicked(button.getX() + button.getWidth() / 2.0,
                        button.getY() + button.getHeight() / 2.0, 0);
                break;
            }
        }
        for (Element child : manager.children()) {
            if (child instanceof TextFieldWidget field && field.isVisible()) {
                field.setText("Maya QA");
                break;
            }
        }
    }

    private void logManagerFormation(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        StringBuilder spots = new StringBuilder();
        for (int id : managerCompanionIds) {
            if (world.getEntityById(id) instanceof CompanionEntity companion) {
                spots.append(String.format(" #%d %.1f,%.1f", id, companion.getX(),
                        companion.getZ()));
            }
        }
        CompanionMod.LOGGER.info("Visual QA: line-up formation{}", spots);
    }

    /** Moves the QA camera next to the companion so the retreat stays readable. */
    private void focusRetreatCamera(MinecraftClient client, boolean healing) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        if (player == null) {
            return;
        }
        var world = player.getServerWorld();
        CompanionEntity companion = serverCompanion(client);
        double focusX = companion.getX();
        double focusZ = companion.getZ();
        if (!healing) {
            // The punch-up happens at the husk, so frame the husk instead.
            if (world.getEntityById(retreatHuskId) instanceof net.minecraft.entity.Entity husk) {
                focusX = husk.getX();
                focusZ = husk.getZ();
            }
        }
        double px = focusX + (healing ? -5.5 : -8.0);
        double pz = focusZ + (healing ? 4.5 : 6.0);
        float yaw = (float) Math.toDegrees(Math.atan2(-(focusX - px), focusZ - pz));
        player.teleport(world, px, companion.getY(), pz, yaw, 8.0F);
    }

    private static int countItem(CompanionEntity companion, Item item) {
        int total = 0;
        for (int slot = 0; slot < companion.getCompanionInventory().size(); slot++) {
            ItemStack stack = companion.getCompanionInventory().getStack(slot);
            if (stack.isOf(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static int countBridgedBlocks(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        var world = player.getServerWorld();
        int surface = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, 31, 0);
        int placed = 0;
        for (int x = 34; x <= 37; x++) {
            for (int z = -1; z <= 1; z++) {
                if (world.getBlockState(new BlockPos(x, surface - 1, z))
                        .isOf(Blocks.COBBLESTONE)) {
                    placed++;
                }
            }
        }
        return placed;
    }

    private CompanionEntity clientCompanion(MinecraftClient client) {
        if (client.world == null) {
            return null;
        }
        return client.world.getEntityById(companionId) instanceof CompanionEntity companion
                ? companion : null;
    }

    private static CompanionEntity serverCompanion(MinecraftClient client) {
        ServerPlayerEntity player = client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
        for (CompanionEntity entity : player.getServerWorld().getEntitiesByClass(CompanionEntity.class,
                player.getBoundingBox().expand(24.0), candidate -> candidate.isAlive())) {
            return entity;
        }
        throw new IllegalStateException("QA companion disappeared on the server");
    }

    private static void screenshot(MinecraftClient client, String name) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, name, client.getFramebuffer(),
                message -> CompanionMod.LOGGER.info("Visual QA: {}", message.getString()));
    }
}
