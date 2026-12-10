package com.example.companion.platform.services;

import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;

public interface IPlatformHelper {

    /**
     * Gets the name of the current platform (Fabric, NeoForge, Forge).
     */
    String getPlatformName();

    /**
     * Checks if a mod with the given id is loaded.
     */
    boolean isModLoaded(String modId);

    /**
     * Check if the game is currently in a development environment.
     */
    boolean isDevelopmentEnvironment();

    /**
     * Sends a CustomPayload packet from the server to a specific player.
     */
    void sendToPlayer(ServerPlayerEntity player, CustomPayload payload);

    /**
     * Sends a CustomPayload packet from the client to the server.
     */
    void sendToServer(CustomPayload payload);
}
