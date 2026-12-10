package com.example.companion.client;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.CompanionState;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * GTA-style minimap / radar overlay toggled with the M key.
 * Displays simulated top-down terrain within a 50-block radius of the player
 * together with live NPC positions, names, movement and working status.
 */
public final class CompanionMinimapHud {
    public static final int RADIUS = 50;
    private static final int DIAMETER = RADIUS * 2 + 1;
    private static final int CELL_SIZE = 1;
    private static final int MAP_PIXELS = DIAMETER * CELL_SIZE;
    private static final int FRAME_PADDING = 4;

    private static final int FRAME_OUTER = 0xE60B110E;
    private static final int FRAME_BORDER = 0xFF355744;
    private static final int FRAME_ACCENT = 0xFF74D698;
    private static final int UNLOADED_COLOR = 0xFF141C18;
    private static final int GRID_RING_COLOR = 0x3874D698;
    private static final int CROSSHAIR_COLOR = 0x26FFFFFF;

    private static final int BLIP_WORKING = 0xFFFFB833;
    private static final int BLIP_MOVING = 0xFF48F08B;
    private static final int BLIP_COMBAT = 0xFFFF4D4D;
    private static final int BLIP_IDLE = 0xFF66B8FF;

    private static boolean visible = false;
    private static final int[] terrainColors = new int[DIAMETER * DIAMETER];
    private static final int[] terrainHeights = new int[DIAMETER * DIAMETER];
    private static int cachedCenterX = Integer.MIN_VALUE;
    private static int cachedCenterZ = Integer.MIN_VALUE;
    private static long lastSampleTick = -1L;
    private static net.minecraft.registry.RegistryKey<net.minecraft.world.World> cachedDimension;

    public static boolean isVisible() {
        return visible;
    }

    public static void toggle(MinecraftClient client) {
        visible = !visible;
        if (client.player != null) {
            client.player.sendMessage(Text.translatable(visible
                    ? "message.companion.minimap.on"
                    : "message.companion.minimap.off"), true);
        }
    }

    public static void render(DrawContext context, RenderTickCounter tickCounter) {
        if (!visible) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null || client.options.hudHidden
                || client.currentScreen != null) {
            return;
        }

        PlayerEntity player = client.player;
        ClientWorld world = client.world;
        sampleTerrainIfNeeded(world, player);

        int screenHeight = context.getScaledWindowHeight();
        int mapLeft = 10 + FRAME_PADDING;
        int mapTop = screenHeight - MAP_PIXELS - 22;
        int frameLeft = mapLeft - FRAME_PADDING;
        int frameTop = mapTop - FRAME_PADDING - 12;
        int frameRight = mapLeft + MAP_PIXELS + FRAME_PADDING;
        int frameBottom = mapTop + MAP_PIXELS + FRAME_PADDING + 7;

        // Outer GTA-style radar frame
        context.fill(frameLeft - 1, frameTop - 1, frameRight + 1, frameBottom + 1, FRAME_BORDER);
        context.fill(frameLeft, frameTop, frameRight, frameBottom, FRAME_OUTER);
        context.fill(frameLeft + 2, frameTop, frameRight - 2, frameTop + 2, FRAME_ACCENT);

        // Header title bar inside the radar frame
        TextRenderer tr = client.textRenderer;
        context.drawTextWithShadow(tr, Text.translatable("hud.companion.minimap.title"),
                frameLeft + 4, frameTop + 3, 0xFFE3F5EA);

        // Render simulated 50-block-radius terrain using horizontal run batching
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            int rowOffset = (dz + RADIUS) * DIAMETER;
            int py = mapTop + (dz + RADIUS) * CELL_SIZE;
            int runStart = -RADIUS;
            int runColor = terrainColors[rowOffset];
            for (int dx = -RADIUS + 1; dx <= RADIUS; dx++) {
                int color = terrainColors[rowOffset + (dx + RADIUS)];
                if (color != runColor) {
                    int x1 = mapLeft + (runStart + RADIUS) * CELL_SIZE;
                    int x2 = mapLeft + (dx + RADIUS) * CELL_SIZE;
                    context.fill(x1, py, x2, py + CELL_SIZE, runColor);
                    runStart = dx;
                    runColor = color;
                }
            }
            int x1 = mapLeft + (runStart + RADIUS) * CELL_SIZE;
            int x2 = mapLeft + DIAMETER * CELL_SIZE;
            context.fill(x1, py, x2, py + CELL_SIZE, runColor);
        }

        int centerX = mapLeft + RADIUS * CELL_SIZE;
        int centerY = mapTop + RADIUS * CELL_SIZE;

        // Subtle radar crosshairs and 25-block mid-ring
        context.fill(mapLeft, centerY, mapLeft + MAP_PIXELS, centerY + 1, CROSSHAIR_COLOR);
        context.fill(centerX, mapTop, centerX + 1, mapTop + MAP_PIXELS, CROSSHAIR_COLOR);
        drawRadarBoxRing(context, centerX, centerY, 25);

        // Inner map border
        context.fill(mapLeft - 1, mapTop - 1, mapLeft + MAP_PIXELS + 1, mapTop, 0xAA000000);
        context.fill(mapLeft - 1, mapTop + MAP_PIXELS, mapLeft + MAP_PIXELS + 1, mapTop + MAP_PIXELS + 1, 0xAA000000);
        context.fill(mapLeft - 1, mapTop, mapLeft, mapTop + MAP_PIXELS, 0xAA000000);
        context.fill(mapLeft + MAP_PIXELS, mapTop, mapLeft + MAP_PIXELS + 1, mapTop + MAP_PIXELS, 0xAA000000);

        // GTA-style bottom health + hunger strips under the radar
        int barLeft = mapLeft;
        int barWidth = MAP_PIXELS;
        int barY = mapTop + MAP_PIXELS + 2;
        int halfBar = (barWidth - 2) / 2;
        context.fill(barLeft, barY, barLeft + halfBar, barY + 3, 0xFF1E3324);
        float hpRatio = MathHelper.clamp(player.getHealth() / Math.max(1.0F, player.getMaxHealth()), 0.0F, 1.0F);
        context.fill(barLeft, barY, barLeft + Math.round(halfBar * hpRatio), barY + 3, 0xFF56E37F);

        int foodLeft = barLeft + halfBar + 2;
        context.fill(foodLeft, barY, barLeft + barWidth, barY + 3, 0xFF33291A);
        float foodRatio = MathHelper.clamp(player.getHungerManager().getFoodLevel() / 20.0F, 0.0F, 1.0F);
        context.fill(foodLeft, barY, foodLeft + Math.round(halfBar * foodRatio), barY + 3, 0xFFFFB84D);

        // Cardinal compass badges (N, S, E, W)
        drawCompassBadge(context, tr, "N", centerX - 2, mapTop + 1, 0xFFFF7777);
        drawCompassBadge(context, tr, "S", centerX - 2, mapTop + MAP_PIXELS - 8, 0xFFBFD4C7);
        drawCompassBadge(context, tr, "W", mapLeft + 2, centerY - 3, 0xFFBFD4C7);
        drawCompassBadge(context, tr, "E", mapLeft + MAP_PIXELS - 6, centerY - 3, 0xFFBFD4C7);

        // Query all companions within 50 horizontal blocks of the player (including underground miners)
        Box searchBox = Box.of(player.getPos(), RADIUS * 2.0, 256.0, RADIUS * 2.0);
        List<CompanionEntity> nearbyCompanions = world.getEntitiesByClass(
                        CompanionEntity.class, searchBox,
                        entity -> {
                            if (!entity.isAlive() || entity.isRemoved()) {
                                return false;
                            }
                            double dx = entity.getX() - player.getX();
                            double dz = entity.getZ() - player.getZ();
                            return dx * dx + dz * dz <= (double) (RADIUS * RADIUS);
                        })
                .stream()
                .sorted(Comparator.comparingDouble(entity -> entity.squaredDistanceTo(player)))
                .toList();

        List<RadarEntry> radarEntries = new ArrayList<>(nearbyCompanions.size());
        long worldTime = world.getTime();

        for (CompanionEntity companion : nearbyCompanions) {
            double relX = companion.getX() - player.getX();
            double relZ = companion.getZ() - player.getZ();
            int blipX = MathHelper.clamp(centerX + (int) Math.round(relX * CELL_SIZE),
                    mapLeft + 2, mapLeft + MAP_PIXELS - 3);
            int blipY = MathHelper.clamp(centerY + (int) Math.round(relZ * CELL_SIZE),
                    mapTop + 2, mapTop + MAP_PIXELS - 3);

            boolean moving = isCompanionMoving(companion);
            boolean working = isCompanionWorking(companion);
            int blipColor = blipColorFor(companion, moving, working);
            String activity = describeActivity(companion, moving, working);
            int distance = (int) Math.round(Math.sqrt(companion.squaredDistanceTo(player)));

            // Pulse ring when working or in combat
            if (working && (worldTime / 6) % 2 == 0) {
                context.fill(blipX - 3, blipY - 3, blipX + 4, blipY + 4, (blipColor & 0x00FFFFFF) | 0x66000000);
            }

            // Blip icon with dark border
            context.fill(blipX - 2, blipY - 2, blipX + 3, blipY + 3, 0xFF000000);
            context.fill(blipX - 1, blipY - 1, blipX + 2, blipY + 2, blipColor);

            // Directional nose on moving companions
            if (moving) {
                double yawRad = Math.toRadians(companion.getYaw());
                int dirX = (int) Math.round(-Math.sin(yawRad) * 2.4);
                int dirZ = (int) Math.round(Math.cos(yawRad) * 2.4);
                context.fill(blipX + dirX, blipY + dirZ, blipX + dirX + 1, blipY + dirZ + 1, 0xFFFFFFFF);
            }

            radarEntries.add(new RadarEntry(
                    companion.getCompanionName(),
                    activity,
                    blipColor,
                    blipX,
                    blipY,
                    distance,
                    moving,
                    working));
        }

        // Draw player marker at the center of the radar (white arrow with heading point)
        context.fill(centerX - 2, centerY - 2, centerX + 3, centerY + 3, 0xFF000000);
        context.fill(centerX - 1, centerY - 1, centerX + 2, centerY + 2, 0xFFFFFFFF);
        double playerYawRad = Math.toRadians(player.getYaw());
        int headX = centerX + (int) Math.round(-Math.sin(playerYawRad) * 3.0);
        int headY = centerY + (int) Math.round(Math.cos(playerYawRad) * 3.0);
        context.fill(headX - 1, headY - 1, headX + 2, headY + 2, 0xFF000000);
        context.fill(headX, headY, headX + 1, headY + 1, FRAME_ACCENT);

        // Draw compact scaled labels directly on the map for nearby companions
        for (int i = 0; i < Math.min(6, radarEntries.size()); i++) {
            RadarEntry entry = radarEntries.get(i);
            String shortTag = entry.name() + " (" + (entry.working() ? "Work" : entry.moving() ? "Move" : "Idle") + ")";
            drawScaledMapLabel(context, tr, shortTag, entry.blipX(), entry.blipY() - 6,
                    mapLeft, mapLeft + MAP_PIXELS, mapTop, mapTop + MAP_PIXELS, entry.color());
        }

        // Draw GTA-style live NPC status panel right beside the minimap
        drawRadarSidebar(context, tr, frameRight + 5, frameTop, radarEntries);
    }

    private static void drawScaledMapLabel(DrawContext context, TextRenderer tr, String text,
                                           int anchorX, int anchorY, int minX, int maxX,
                                           int minY, int maxY, int color) {
        float scale = 0.6F;
        int scaledWidth = Math.round(tr.getWidth(text) * scale);
        int drawX = MathHelper.clamp(anchorX - scaledWidth / 2, minX + 1, Math.max(minX + 1, maxX - scaledWidth - 1));
        int drawY = MathHelper.clamp(anchorY, minY + 1, maxY - 6);
        context.fill(drawX - 1, drawY - 1, drawX + scaledWidth + 1, drawY + 6, 0x9908100C);
        var matrices = context.getMatrices();
        matrices.push();
        matrices.translate(drawX, drawY, 0.0F);
        matrices.scale(scale, scale, 1.0F);
        context.drawTextWithShadow(tr, text, 0, 0, color);
        matrices.pop();
    }

    private static void drawRadarSidebar(DrawContext context, TextRenderer tr, int x, int y,
                                         List<RadarEntry> entries) {
        if (entries.isEmpty()) {
            String empty = Text.translatable("hud.companion.minimap.empty").getString();
            int w = tr.getWidth(empty) + 8;
            context.fill(x, y, x + w, y + 14, 0xCC0B110E);
            context.fill(x, y, x + 2, y + 14, FRAME_BORDER);
            context.drawTextWithShadow(tr, empty, x + 5, y + 3, 0xFF9EB5A7);
            return;
        }
        int shown = Math.min(6, entries.size());
        int boxWidth = 148;
        int rowHeight = 13;
        int boxHeight = 4 + shown * rowHeight;
        context.fill(x, y, x + boxWidth, y + boxHeight, 0xD80B110E);
        context.fill(x, y, x + 2, y + boxHeight, FRAME_ACCENT);

        for (int i = 0; i < shown; i++) {
            RadarEntry entry = entries.get(i);
            int rowY = y + 3 + i * rowHeight;
            context.fill(x + 5, rowY + 2, x + 9, rowY + 6, entry.color());
            String line = entry.name() + " • " + entry.activity() + " (" + entry.distance() + "m)";
            String trimmed = tr.trimToWidth(line, boxWidth - 14);
            context.drawTextWithShadow(tr, trimmed, x + 12, rowY, entry.color());
        }
    }

    private static void drawRadarBoxRing(DrawContext context, int cx, int cy, int r) {
        context.fill(cx - r, cy - r, cx + r + 1, cy - r + 1, GRID_RING_COLOR);
        context.fill(cx - r, cy + r, cx + r + 1, cy + r + 1, GRID_RING_COLOR);
        context.fill(cx - r, cy - r, cx - r + 1, cy + r + 1, GRID_RING_COLOR);
        context.fill(cx + r, cy - r, cx + r + 1, cy + r + 1, GRID_RING_COLOR);
    }

    private static void drawCompassBadge(DrawContext context, TextRenderer tr, String letter,
                                         int x, int y, int color) {
        float scale = 0.7F;
        var matrices = context.getMatrices();
        matrices.push();
        matrices.translate(x, y, 0.0F);
        matrices.scale(scale, scale, 1.0F);
        context.drawTextWithShadow(tr, letter, 0, 0, color);
        matrices.pop();
    }

    private static boolean isCompanionMoving(CompanionEntity companion) {
        double dx = companion.getX() - companion.prevX;
        double dz = companion.getZ() - companion.prevZ;
        if (dx * dx + dz * dz > 0.0004 || companion.limbAnimator.getSpeed() > 0.05F) {
            return true;
        }
        CompanionState state = companion.getState();
        return state == CompanionState.FOLLOW || state == CompanionState.PATROL
                || state == CompanionState.EXPLORING || state == CompanionState.RETURNING_HOME
                || state == CompanionState.FLEEING;
    }

    private static boolean isCompanionWorking(CompanionEntity companion) {
        if (companion.handSwinging) {
            return true;
        }
        CompanionState state = companion.getState();
        return state == CompanionState.MINING || state == CompanionState.CHOPPING
                || state == CompanionState.FARMING || state == CompanionState.BUILDING
                || state == CompanionState.GATHERING || state == CompanionState.RANCHING
                || state == CompanionState.COMBAT;
    }

    private static int blipColorFor(CompanionEntity companion, boolean moving, boolean working) {
        if (companion.getState() == CompanionState.COMBAT || companion.getState() == CompanionState.FLEEING) {
            return BLIP_COMBAT;
        }
        if (working) {
            return BLIP_WORKING;
        }
        if (moving) {
            return BLIP_MOVING;
        }
        return BLIP_IDLE;
    }

    private static String describeActivity(CompanionEntity companion, boolean moving, boolean working) {
        CompanionState state = companion.getState();
        CompanionMode mode = companion.getMode();
        String stateText = Text.translatable(state.translationKey()).getString();
        String modeText = Text.translatable(mode.translationKey()).getString();
        if (working && moving) {
            return "Working/Moving: " + stateText;
        }
        if (working) {
            return "Working: " + stateText;
        }
        if (moving) {
            return "Moving: " + (state == CompanionState.IDLE ? modeText : stateText);
        }
        return "Idle (" + modeText + ")";
    }

    private static void sampleTerrainIfNeeded(ClientWorld world, PlayerEntity player) {
        int centerX = player.getBlockX();
        int centerZ = player.getBlockZ();
        long now = world.getTime();
        var dim = world.getRegistryKey();
        if (dim == cachedDimension && now >= lastSampleTick && now - lastSampleTick < 4
                && centerX == cachedCenterX && centerZ == cachedCenterZ) {
            return;
        }
        cachedDimension = dim;
        lastSampleTick = now;
        cachedCenterX = centerX;
        cachedCenterZ = centerZ;

        BlockPos.Mutable mutable = new BlockPos.Mutable();
        int bottomY = world.getBottomY();

        // First pass: find surface heights
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            int rowOffset = (dz + RADIUS) * DIAMETER;
            int wz = centerZ + dz;
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                int wx = centerX + dx;
                if (!world.isChunkLoaded(wx >> 4, wz >> 4)) {
                    terrainHeights[rowOffset + (dx + RADIUS)] = bottomY;
                    continue;
                }
                int topY = world.getTopY(Heightmap.Type.WORLD_SURFACE, wx, wz) - 1;
                if (topY < bottomY) {
                    topY = bottomY;
                }
                terrainHeights[rowOffset + (dx + RADIUS)] = topY;
            }
        }

        // Second pass: resolve block MapColor + water depth + 3D relief shading
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            int rowOffset = (dz + RADIUS) * DIAMETER;
            int wz = centerZ + dz;
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                int idx = rowOffset + (dx + RADIUS);
                int wx = centerX + dx;
                int topY = terrainHeights[idx];
                if (topY <= bottomY && !world.isChunkLoaded(wx >> 4, wz >> 4)) {
                    terrainColors[idx] = UNLOADED_COLOR;
                    continue;
                }

                mutable.set(wx, topY, wz);
                BlockState state = world.getBlockState(mutable);
                MapColor mapColor = state.getMapColor(world, mutable);
                int scanSteps = 0;
                while (mapColor == MapColor.CLEAR && mutable.getY() > bottomY && scanSteps < 6) {
                    mutable.setY(mutable.getY() - 1);
                    state = world.getBlockState(mutable);
                    mapColor = state.getMapColor(world, mutable);
                    scanSteps++;
                }

                int rgb = mapColor == MapColor.CLEAR ? 0x3D5236 : mapColor.color;
                if (state.getFluidState().isIn(FluidTags.WATER)) {
                    int depth = 1;
                    int checkY = mutable.getY() - 1;
                    while (depth < 8 && checkY > bottomY
                            && world.getFluidState(mutable.set(wx, checkY, wz)).isIn(FluidTags.WATER)) {
                        depth++;
                        checkY--;
                    }
                    rgb = shadeColor(0x2E73B8, 1.08F - depth * 0.055F);
                } else {
                    int northHeight = dz > -RADIUS ? terrainHeights[idx - DIAMETER] : topY;
                    int westHeight = dx > -RADIUS ? terrainHeights[idx - 1] : topY;
                    int diff = (topY - northHeight) + (topY - westHeight);
                    float factor = 1.0F + MathHelper.clamp(diff, -4, 4) * 0.065F;
                    if (((wx + wz) & 1) == 0) {
                        factor *= 0.985F;
                    }
                    rgb = shadeColor(rgb, factor);
                }
                terrainColors[idx] = 0xFF000000 | rgb;
            }
        }
    }

    private static int shadeColor(int rgb, float factor) {
        int r = MathHelper.clamp(Math.round(((rgb >> 16) & 0xFF) * factor), 0, 255);
        int g = MathHelper.clamp(Math.round(((rgb >> 8) & 0xFF) * factor), 0, 255);
        int b = MathHelper.clamp(Math.round((rgb & 0xFF) * factor), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private record RadarEntry(String name, String activity, int color, int blipX, int blipY,
                              int distance, boolean moving, boolean working) {
    }

    private CompanionMinimapHud() {
    }
}
