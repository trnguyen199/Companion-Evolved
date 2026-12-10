package com.example.companion;

import com.example.companion.client.CompanionManagerScreen;
import com.example.companion.client.CompanionMinimapHud;
import com.example.companion.client.CompanionScreen;
import com.example.companion.entity.CompanionEntity;
import com.example.companion.net.CompanionListPayload;
import com.example.companion.net.OpenCompanionScreenPayload;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.util.function.Function;

public final class CompanionClient {
    private static final long MANAGER_OPEN_COOLDOWN_MS = 1000L;
    private static final long MINIMAP_TOGGLE_COOLDOWN_MS = 250L;

    public static final KeyBinding MANAGE_KEY = new KeyBinding(
            "key.companion.manager", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G,
            "category.companion");
    public static final KeyBinding MINIMAP_KEY = new KeyBinding(
            "key.companion.minimap", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_M,
            "category.companion");

    private static boolean waitForManagerRelease;
    private static long lastManagerOpenMs;
    private static long lastMinimapToggleMs;
    private static boolean manageWasDown;
    private static boolean minimapWasDown;

    public static boolean isManagerKey(int keyCode, int scanCode) {
        return MANAGE_KEY.matchesKey(keyCode, scanCode);
    }

    public static void waitForManagerKeyRelease() {
        waitForManagerRelease = true;
    }

    public static void onClientTick(MinecraftClient client,
                                    Function<KeyBinding, InputUtil.Key> boundKeyLookup) {
        InputUtil.Key bound = boundKeyLookup.apply(MANAGE_KEY);
        boolean down = MANAGE_KEY.isPressed();
        if (bound != null && bound.getCategory() == InputUtil.Type.KEYSYM && bound.getCode() >= 0) {
            down |= InputUtil.isKeyPressed(client.getWindow().getHandle(), bound.getCode());
        }
        boolean pressed = down && !manageWasDown;
        manageWasDown = down;
        while (MANAGE_KEY.wasPressed()) {
            pressed = true;
        }
        if (waitForManagerRelease) {
            pressed = false;
            if (!down) {
                waitForManagerRelease = false;
            }
        }
        if (pressed && client.currentScreen == null && client.player != null && client.world != null) {
            long now = System.currentTimeMillis();
            if (now - lastManagerOpenMs >= MANAGER_OPEN_COOLDOWN_MS) {
                lastManagerOpenMs = now;
                waitForManagerRelease = true;
                client.setScreen(new CompanionManagerScreen());
            }
        }

        InputUtil.Key mapBound = boundKeyLookup.apply(MINIMAP_KEY);
        boolean mapDown = MINIMAP_KEY.isPressed();
        if (mapBound != null && mapBound.getCategory() == InputUtil.Type.KEYSYM && mapBound.getCode() >= 0) {
            mapDown |= InputUtil.isKeyPressed(client.getWindow().getHandle(), mapBound.getCode());
        }
        boolean mapPressed = mapDown && !minimapWasDown;
        minimapWasDown = mapDown;
        while (MINIMAP_KEY.wasPressed()) {
            mapPressed = true;
        }
        if (mapPressed && client.currentScreen == null && client.player != null && client.world != null) {
            long now = System.currentTimeMillis();
            if (now - lastMinimapToggleMs >= MINIMAP_TOGGLE_COOLDOWN_MS) {
                lastMinimapToggleMs = now;
                CompanionMinimapHud.toggle(client);
            }
        }
    }

    public static void handleOpenScreen(OpenCompanionScreenPayload payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            if (client.world != null
                    && client.world.getEntityById(payload.entityId()) instanceof CompanionEntity) {
                client.setScreen(new CompanionScreen(payload.entityId()));
            }
        });
    }

    public static void handleCompanionList(CompanionListPayload payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            if (client.currentScreen instanceof CompanionManagerScreen manager) {
                manager.update(payload.entries());
            }
        });
    }

    private CompanionClient() {
    }
}
