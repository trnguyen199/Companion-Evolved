package com.example.companion.client;

import com.example.companion.entity.CompanionEntity;
import com.example.companion.entity.CompanionLanguage;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.CompanionSeekBlocks;
import com.example.companion.feature.CompanionFeature;
import com.example.companion.net.CompanionActionPayload;
import com.example.companion.net.CompanionMessagePayload;
import com.example.companion.net.CompanionSettingsPayload;
import com.example.companion.net.SetCompanionModePayload;
import com.example.companion.platform.Services;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Order panel with two tabs: the classic mode grid + seekable block picker, and
 * a searchable list of extra orders plus a free-text line that the companion understands.
 */
public final class CompanionScreen extends Screen {
    private static final int PANEL_WIDTH = 288;
    private static final int PANEL_HEIGHT = 366;
    private static final int MODE_COLUMNS = 2;
    private static final int MODE_WIDTH = 126;
    private static final int MODE_HEIGHT = 18;
    private static final int SEEK_COLUMNS = 2;
    private static final int SEEK_ROWS = 3;
    private static final int SEEK_WIDTH = 126;
    private static final int SEEK_HEIGHT = 18;
    private static final int ACTION_WIDTH = 126;
    private static final int ACTION_HEIGHT = 18;
    private static final int NAME_MAX_LENGTH = 24;
    private static final int MESSAGE_MAX_LENGTH = 160;
    private static final int FEATURE_ROWS = 8;
    private static final int FEATURE_ROW_HEIGHT = 20;
    private static final int FEATURE_ROW_GAP = 2;

    private static final int TAB_ORDERS = 0;
    private static final int TAB_MORE = 1;

    private static final int PANEL_TOP = 0xFF1B2621;
    private static final int PANEL_BOTTOM = 0xFF0A100D;
    private static final int PANEL_BORDER = 0xFF355744;
    private static final int ACCENT = 0xFF74D698;
    private static final int ACCENT_DIM = 0xFF3E6B4F;
    private static final int TEXT_MAIN = 0xFFF3F7F4;
    private static final int TEXT_MUTED = 0xFFA9C0B1;
    private static final int TEXT_FAINT = 0xFF7E9488;
    private static final int GOLD = 0xFFFFCF6B;

    private static final Identifier HEART_CONTAINER =
            Identifier.of("minecraft", "hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.of("minecraft", "hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.of("minecraft", "hud/heart/half");
    private static final Identifier FOOD_EMPTY = Identifier.of("minecraft", "hud/food_empty");
    private static final Identifier FOOD_FULL = Identifier.of("minecraft", "hud/food_full");
    private static final Identifier FOOD_HALF = Identifier.of("minecraft", "hud/food_half");

    private final int entityId;
    private final int tab;
    private int panelX;
    private int panelY;
    private int scroll;
    private int seekScroll;
    @Nullable
    private String nameDraft;
    private String query;
    @Nullable
    private TextFieldWidget nameField;
    @Nullable
    private TextFieldWidget searchField;
    @Nullable
    private TextFieldWidget chatField;
    private List<CompanionFeature> visibleFeatures = CompanionFeature.all();

    public CompanionScreen(int entityId) {
        this(entityId, TAB_ORDERS, null, "");
    }

    /** Opens the searchable "More" tab, optionally pre-filled with a query. */
    public static CompanionScreen moreTab(int entityId, String query) {
        return new CompanionScreen(entityId, TAB_MORE, null, query == null ? "" : query);
    }

    private CompanionScreen(int entityId, int tab, @Nullable String nameDraft, String query) {
        super(Text.translatable("screen.companion.title"));
        this.entityId = entityId;
        this.tab = tab;
        this.nameDraft = nameDraft;
        this.query = query;
    }

    @Nullable
    private CompanionEntity companion() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) {
            return null;
        }
        return client.world.getEntityById(entityId) instanceof CompanionEntity companion
                ? companion : null;
    }

    @Override
    protected void init() {
        panelX = (width - PANEL_WIDTH) / 2;
        panelY = (height - PANEL_HEIGHT) / 2;

        addDrawableChild(new TabButton(TAB_ORDERS, panelX + 14, panelY + 34, 126, 18));
        addDrawableChild(new TabButton(TAB_MORE, panelX + 148, panelY + 34, 126, 18));

        if (tab == TAB_ORDERS) {
            initOrders();
        } else {
            initMore();
        }
    }

    private void initOrders() {
        CompanionEntity companion = companion();
        nameField = new TextFieldWidget(textRenderer, panelX + 14, panelY + 67, 260, 16,
                Text.translatable("screen.companion.name"));
        nameField.setMaxLength(NAME_MAX_LENGTH);
        nameField.setPlaceholder(Text.translatable("screen.companion.name.placeholder"));
        String initial = nameDraft;
        if (initial == null && companion != null && companion.getCustomName() != null) {
            initial = companion.getCustomName().getString();
        }
        if (initial != null) {
            nameField.setText(initial);
        }
        nameField.setChangedListener(value -> nameDraft = value);
        addDrawableChild(nameField);

        CompanionMode[] modes = CompanionMode.uiModes();
        int gridX = panelX + 14;
        int gridY = panelY + 95;
        for (int index = 0; index < modes.length && index < MODE_COLUMNS * 6; index++) {
            CompanionMode mode = modes[index];
            int column = index % MODE_COLUMNS;
            int row = index / MODE_COLUMNS;
            addDrawableChild(new ModeButton(mode, gridX + column * (MODE_WIDTH + 8),
                    gridY + row * (MODE_HEIGHT + 2)));
        }

        int seekTop = panelY + 209;
        for (int slot = 0; slot < SEEK_COLUMNS * SEEK_ROWS; slot++) {
            int col = slot % SEEK_COLUMNS;
            int row = slot / SEEK_COLUMNS;
            addDrawableChild(new SeekBlockButton(slot,
                    gridX + col * (SEEK_WIDTH + 8),
                    seekTop + row * (SEEK_HEIGHT + 2)));
        }

        int actionX = panelX + 14;
        int actionY = panelY + 284;
        addDrawableChild(new ActionButton(actionX, actionY, ACTION_WIDTH, ACTION_HEIGHT,
                Text.translatable("screen.companion.recall"),
                Tooltip.of(Text.translatable("screen.companion.recall.tooltip")),
                () -> Services.PLATFORM.sendToServer(
                        new CompanionActionPayload(entityId, CompanionActionPayload.RECALL))));
        addDrawableChild(new ActionButton(actionX + ACTION_WIDTH + 8, actionY, ACTION_WIDTH,
                ACTION_HEIGHT, Text.translatable("screen.companion.give"),
                Tooltip.of(Text.translatable("screen.companion.give.tooltip")),
                () -> Services.PLATFORM.sendToServer(
                        new CompanionActionPayload(entityId, CompanionActionPayload.GIVE_HELD))));
        addDrawableChild(new ActionButton(actionX, actionY + 20, ACTION_WIDTH, ACTION_HEIGHT,
                Text.translatable("screen.companion.storage"),
                Tooltip.of(Text.translatable("screen.companion.storage.tooltip")),
                () -> {
                    Services.PLATFORM.sendToServer(new CompanionActionPayload(
                            entityId, CompanionActionPayload.OPEN_STORAGE));
                    close();
                }));
        addDrawableChild(new ActionButton(actionX + ACTION_WIDTH + 8, actionY + 20,
                ACTION_WIDTH, ACTION_HEIGHT, Text.translatable("screen.companion.deposit"),
                Tooltip.of(Text.translatable("screen.companion.deposit.tooltip")),
                () -> Services.PLATFORM.sendToServer(new CompanionActionPayload(
                        entityId, CompanionActionPayload.STORE_RESOURCES))));
        addDrawableChild(new ActionButton(actionX + ACTION_WIDTH + 8, actionY + 40,
                ACTION_WIDTH, ACTION_HEIGHT, Text.translatable("screen.companion.tp_to"),
                Tooltip.of(Text.translatable("screen.companion.tp_to.tooltip")),
                () -> {
                    Services.PLATFORM.sendToServer(new CompanionActionPayload(
                            entityId, CompanionActionPayload.TP_TO_COMPANION));
                    close();
                }));
    }

    private void initMore() {
        refreshSearch();

        searchField = new TextFieldWidget(textRenderer, panelX + 14, panelY + 66, 260, 18,
                Text.translatable("screen.companion.search"));
        searchField.setMaxLength(48);
        searchField.setText(query);
        searchField.setPlaceholder(Text.translatable("screen.companion.search.placeholder"));
        searchField.setChangedListener(value -> {
            query = value;
            scroll = 0;
            refreshSearch();
        });
        searchField.setFocused(true);
        addDrawableChild(searchField);

        for (int slot = 0; slot < FEATURE_ROWS; slot++) {
            addDrawableChild(new FeatureRow(slot, panelX + 14,
                    panelY + 98 + slot * (FEATURE_ROW_HEIGHT + FEATURE_ROW_GAP), 260,
                    FEATURE_ROW_HEIGHT));
        }

        chatField = new TextFieldWidget(textRenderer, panelX + 14, panelY + 278, 190, 18,
                Text.translatable("screen.companion.chat"));
        chatField.setMaxLength(MESSAGE_MAX_LENGTH);
        chatField.setPlaceholder(Text.translatable("screen.companion.chat.placeholder"));
        addDrawableChild(chatField);
        addDrawableChild(new ActionButton(panelX + 208, panelY + 278, 66, 18,
                Text.translatable("screen.companion.send"), null, this::sendChat));
        addDrawableChild(new ActionButton(panelX + 14, panelY + 300, 260, 18,
                Text.translatable("gui.done"), null, this::close));
    }

    private void refreshSearch() {
        visibleFeatures = CompanionFeature.search(query, feature ->
                Text.translatable(feature.labelKey()).getString() + " "
                        + Text.translatable(feature.hintKey()).getString());
        clampScroll();
    }

    private void clampScroll() {
        int max = Math.max(0, visibleFeatures.size() - FEATURE_ROWS);
        scroll = Math.max(0, Math.min(scroll, max));
    }

    private void clampSeekScroll() {
        int totalRows = (CompanionSeekBlocks.all().size() + SEEK_COLUMNS - 1) / SEEK_COLUMNS;
        int max = Math.max(0, totalRows - SEEK_ROWS);
        seekScroll = Math.max(0, Math.min(seekScroll, max));
    }

    private void sendChat() {
        if (chatField == null) {
            return;
        }
        String text = chatField.getText().strip();
        if (text.isEmpty()) {
            return;
        }
        Services.PLATFORM.sendToServer(new CompanionMessagePayload(entityId, text));
        close();
    }

    private void sendFeature(CompanionFeature feature) {
        Services.PLATFORM.sendToServer(new CompanionMessagePayload(entityId, feature.command()));
        close();
    }

    private void switchTab(int targetTab) {
        sendSettings();
        MinecraftClient.getInstance().setScreen(new CompanionScreen(entityId, targetTab,
                nameDraft, query));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && tab == TAB_MORE
                && chatField != null && chatField.isFocused()) {
            sendChat();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount,
                                 double verticalAmount) {
        if (tab == TAB_ORDERS) {
            int seekTop = panelY + 209;
            int seekBottom = seekTop + SEEK_ROWS * (SEEK_HEIGHT + 2);
            if (mouseX >= panelX + 14 && mouseX <= panelX + 274
                    && mouseY >= seekTop && mouseY <= seekBottom) {
                seekScroll -= (int) Math.signum(verticalAmount);
                clampSeekScroll();
                return true;
            }
        } else if (tab == TAB_MORE) {
            int listTop = panelY + 98;
            int listBottom = listTop + FEATURE_ROWS * (FEATURE_ROW_HEIGHT + FEATURE_ROW_GAP);
            if (mouseX >= panelX + 14 && mouseX <= panelX + 274
                    && mouseY >= listTop && mouseY <= listBottom) {
                scroll -= (int) Math.signum(verticalAmount);
                clampScroll();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, panelY + 8,
                TEXT_MAIN);
        CompanionEntity companion = companion();
        if (companion == null) {
            context.drawCenteredTextWithShadow(textRenderer,
                    Text.translatable("screen.companion.missing"), width / 2, panelY + 26,
                    0xFFFF7777);
            return;
        }
        Text status = Text.translatable("screen.companion.status",
                Text.translatable(companion.getState().translationKey()),
                Text.translatable(companion.getMode().translationKey()),
                companion.getHunger(), CompanionEntity.MAX_HUNGER,
                Math.round(companion.getHealth()), Math.round(companion.getMaxHealth()));
        context.drawCenteredTextWithShadow(textRenderer, status, width / 2, panelY + 19, GOLD);

        drawVitals(context, companion);
        if (tab == TAB_ORDERS) {
            drawOrders(context, companion);
        } else {
            drawMore(context);
        }
        context.drawCenteredTextWithShadow(textRenderer,
                Text.translatable("screen.companion.hint"), width / 2, height - 10,
                TEXT_FAINT);
    }

    private void drawOrders(DrawContext context, CompanionEntity companion) {
        drawSection(context, "screen.companion.section.orders", panelY + 86);
        drawSection(context, "screen.companion.section.seek_blocks", panelY + 199);
        drawSection(context, "screen.companion.section.actions", panelY + 274);

        int totalRows = (CompanionSeekBlocks.all().size() + SEEK_COLUMNS - 1) / SEEK_COLUMNS;
        if (totalRows > SEEK_ROWS) {
            int max = totalRows - SEEK_ROWS;
            int trackTop = panelY + 209;
            int trackHeight = SEEK_ROWS * (SEEK_HEIGHT + 2) - 2;
            int thumbHeight = Math.max(12, trackHeight * SEEK_ROWS / totalRows);
            int thumbTop = trackTop + (trackHeight - thumbHeight) * seekScroll / max;
            context.fill(panelX + 278, trackTop, panelX + 281, trackTop + trackHeight,
                    0x332C5B3F);
            context.fill(panelX + 278, thumbTop, panelX + 281, thumbTop + thumbHeight,
                    ACCENT_DIM);
        }
    }

    private void drawMore(DrawContext context) {
        drawSection(context, "screen.companion.section.more", panelY + 88);
        if (visibleFeatures.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    Text.translatable("screen.companion.search.empty"), width / 2, panelY + 146,
                    TEXT_FAINT);
        }
        if (visibleFeatures.size() > FEATURE_ROWS) {
            int max = visibleFeatures.size() - FEATURE_ROWS;
            int trackTop = panelY + 98;
            int trackHeight = FEATURE_ROWS * (FEATURE_ROW_HEIGHT + FEATURE_ROW_GAP) - 2;
            int thumbHeight = Math.max(16, trackHeight * FEATURE_ROWS / visibleFeatures.size());
            int thumbTop = trackTop + (trackHeight - thumbHeight) * scroll / max;
            context.fill(panelX + 278, trackTop, panelX + 281, trackTop + trackHeight,
                    0x332C5B3F);
            context.fill(panelX + 278, thumbTop, panelX + 281, thumbTop + thumbHeight,
                    ACCENT_DIM);
        }
    }

    @Override
    public void close() {
        sendSettings();
        super.close();
    }

    private void sendSettings() {
        CompanionEntity companion = companion();
        if (companion == null) {
            return;
        }
        String current = companion.getCustomName() == null ? "" : companion.getCustomName().getString();
        String name = nameDraft != null ? nameDraft
                : nameField != null ? nameField.getText()
                : current;
        if (name.strip().equals(current.strip())) {
            return;
        }
        Services.PLATFORM.sendToServer(new CompanionSettingsPayload(entityId, name,
                companion.getLanguage().ordinal()));
    }

    private void drawSection(DrawContext context, String key, int y) {
        context.drawTextWithShadow(textRenderer, Text.translatable(key), panelX + 14, y,
                ACCENT);
    }

    private void drawVitals(DrawContext context, CompanionEntity companion) {
        int y = panelY + 55;
        drawIcons(context, panelX + 14, y, 10,
                companion.getHealth(), companion.getMaxHealth(),
                HEART_CONTAINER, HEART_FULL, HEART_HALF);
        drawIcons(context, panelX + PANEL_WIDTH - 14 - 81, y, 10,
                companion.getHunger(), CompanionEntity.MAX_HUNGER,
                FOOD_EMPTY, FOOD_FULL, FOOD_HALF);
    }

    private void drawIcons(DrawContext context, int left, int y, int icons, float value,
                           float max, Identifier empty, Identifier full, Identifier half) {
        float perIcon = max / icons;
        for (int index = 0; index < icons; index++) {
            int x = left + index * 8;
            context.drawGuiTexture(empty, x, y, 9, 9);
            float amount = value - index * perIcon;
            if (amount >= perIcon) {
                context.drawGuiTexture(full, x, y, 9, 9);
            } else if (amount > 0.0F) {
                context.drawGuiTexture(half, x, y, 9, 9);
            }
        }
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        renderDarkening(context);
        drawRoundedPanel(context, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT, 6);
        context.fill(panelX + 8, panelY, panelX + PANEL_WIDTH - 8, panelY + 2, ACCENT);
        context.fill(panelX + 6, panelY + 2, panelX + PANEL_WIDTH - 6, panelY + 3,
                0x33FFFFFF);
    }

    private void drawRoundedPanel(DrawContext context, int x, int y, int w, int h,
                                  int radius) {
        for (int row = 0; row < h; row++) {
            int inset = 0;
            if (row < radius) {
                inset = radius - row;
            } else if (row >= h - radius) {
                inset = row - (h - radius) + 1;
            }
            int color = lerpColor(PANEL_TOP, PANEL_BOTTOM, row / (float) (h - 1));
            context.fill(x + inset, y + row, x + w - inset, y + row + 1, color);
        }
        context.fill(x + radius, y, x + w - radius, y + 1, PANEL_BORDER);
        context.fill(x + radius, y + h - 1, x + w - radius, y + h, PANEL_BORDER);
        context.fill(x, y + radius, x + 1, y + h - radius, PANEL_BORDER);
        context.fill(x + w - 1, y + radius, x + w, y + h - radius, PANEL_BORDER);
    }

    private static int lerpColor(int from, int to, float t) {
        int a = (int) (((from >> 24) & 0xFF) + (((to >> 24) & 0xFF) - ((from >> 24) & 0xFF)) * t);
        int r = (int) (((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = (int) (((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = (int) ((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void drawSoftRect(DrawContext context, int x, int y, int w, int h,
                                     int fill, int border) {
        context.fill(x + 2, y, x + w - 2, y + h, border);
        context.fill(x, y + 2, x + w, y + h - 2, border);
        context.fill(x + 2, y + 1, x + w - 2, y + h - 1, fill);
        context.fill(x + 1, y + 2, x + w - 1, y + h - 2, fill);
    }

    private final class SeekBlockButton extends ClickableWidget {
        private final int slot;

        private SeekBlockButton(int slot, int x, int y) {
            super(x, y, SEEK_WIDTH, SEEK_HEIGHT, Text.empty());
            this.slot = slot;
        }

        @Nullable
        private CompanionSeekBlocks.Entry entry() {
            int index = seekScroll * SEEK_COLUMNS + slot;
            List<CompanionSeekBlocks.Entry> all = CompanionSeekBlocks.all();
            return index >= 0 && index < all.size() ? all.get(index) : null;
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            CompanionSeekBlocks.Entry entry = entry();
            if (entry == null) {
                return;
            }
            boolean hovered = isHovered();
            drawSoftRect(context, getX(), getY(), width, height,
                    hovered ? 0xF02F4137 : 0xF0222B26,
                    hovered ? ACCENT : 0xFF2E4538);
            context.drawItem(new ItemStack(entry.icon()), getX() + 4, getY() + 1);
            Text label = Text.translatable(entry.labelKey());
            String trimmed = textRenderer.trimToWidth(label.getString(), width - 25);
            context.drawTextWithShadow(textRenderer, Text.literal(trimmed),
                    getX() + 23, getY() + (height - 8) / 2,
                    hovered ? 0xFFFFFFFF : TEXT_MAIN);
            if (hovered) {
                Item tool = CompanionSeekBlocks.toolIconFor(entry.block(), entry.flowers(), entry.logs());
                setTooltip(Tooltip.of(Text.translatable("screen.companion.seek_block.tooltip",
                        label, Text.translatable(tool.getTranslationKey()))));
            }
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            CompanionSeekBlocks.Entry entry = entry();
            if (entry != null) {
                Services.PLATFORM.sendToServer(new CompanionMessagePayload(entityId, entry.command()));
                close();
            }
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }
    }

    private final class TabButton extends ClickableWidget {
        private final int targetTab;

        private TabButton(int targetTab, int x, int y, int width, int height) {
            super(x, y, width, height, Text.translatable(targetTab == TAB_ORDERS
                    ? "screen.companion.tab.orders" : "screen.companion.tab.more"));
            this.targetTab = targetTab;
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            boolean selected = tab == targetTab;
            boolean hovered = isHovered();
            int fill = selected ? 0xF02C5B3F : hovered ? 0xF02F3D35 : 0xF0222B26;
            int border = selected ? ACCENT : hovered ? ACCENT_DIM : 0xFF2E4538;
            drawSoftRect(context, getX(), getY(), width, height, fill, border);
            if (selected) {
                context.fill(getX() + 3, getY() + height - 2, getX() + width - 3,
                        getY() + height, ACCENT);
            }
            context.drawCenteredTextWithShadow(textRenderer, getMessage(),
                    getX() + width / 2, getY() + (height - 8) / 2,
                    selected ? 0xFFEFFFF2 : TEXT_MUTED);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            if (tab != targetTab) {
                switchTab(targetTab);
            }
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }
    }

    private final class FeatureRow extends ClickableWidget {
        private final int slot;

        private FeatureRow(int slot, int x, int y, int width, int height) {
            super(x, y, width, height, Text.empty());
            this.slot = slot;
        }

        @Nullable
        private CompanionFeature feature() {
            int index = scroll + slot;
            return index >= 0 && index < visibleFeatures.size()
                    ? visibleFeatures.get(index) : null;
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            CompanionFeature feature = feature();
            if (feature == null) {
                return;
            }
            boolean hovered = isHovered();
            int fill = hovered ? 0xF02F3D35 : 0xF0222B26;
            int border = hovered ? ACCENT : 0xFF2E4538;
            drawSoftRect(context, getX(), getY(), width, height, fill, border);
            context.drawItem(new ItemStack(iconFor(feature)), getX() + 5,
                    getY() + (height - 16) / 2);
            context.drawTextWithShadow(textRenderer,
                    Text.translatable(feature.labelKey()), getX() + 26, getY() + 2,
                    hovered ? 0xFFFFFFFF : TEXT_MAIN);
            Text hint = Text.translatable(feature.hintKey());
            String trimmed = textRenderer.trimToWidth(hint.getString(), width - 32);
            context.drawTextWithShadow(textRenderer, Text.literal(trimmed), getX() + 26,
                    getY() + 11, TEXT_FAINT);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            CompanionFeature feature = feature();
            if (feature != null) {
                sendFeature(feature);
            }
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }
    }

    private final class ModeButton extends ClickableWidget {
        private final CompanionMode mode;
        private final Item icon;

        private ModeButton(CompanionMode mode, int x, int y) {
            super(x, y, MODE_WIDTH, MODE_HEIGHT,
                    Text.translatable("screen.companion.mode.short." + mode.id()));
            this.mode = mode;
            this.icon = iconFor(mode);
            setTooltip(Tooltip.of(Text.translatable(
                    "screen.companion.tooltip." + mode.id())));
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            CompanionEntity companion = companion();
            boolean selected = companion != null && (companion.getMode() == mode
                    || (mode == CompanionMode.MINE_STONE && companion.getMode().isMining()));
            int fill = selected ? 0xF02C5B3F
                    : isHovered() ? 0xF02F3D35 : 0xF0222B26;
            int border = selected ? ACCENT : isHovered() ? ACCENT_DIM : 0xFF2E4538;
            drawSoftRect(context, getX(), getY(), width, height, fill, border);
            if (selected) {
                context.fill(getX() + 3, getY() + 4, getX() + 5, getY() + height - 4, ACCENT);
            }
            context.drawItem(new ItemStack(icon), getX() + 6,
                    getY() + (height - 16) / 2);
            Text label = getMessage();
            int textLeft = getX() + 25;
            int textArea = width - 29;
            context.drawTextWithShadow(textRenderer, label,
                    textLeft + (textArea - textRenderer.getWidth(label)) / 2,
                    getY() + (height - 8) / 2,
                    selected ? 0xFFEFFFF2 : TEXT_MAIN);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            Services.PLATFORM.sendToServer(new SetCompanionModePayload(entityId, mode.ordinal()));
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }
    }

    private final class ActionButton extends ClickableWidget {
        private final Runnable action;

        private ActionButton(int x, int y, int width, int height, Text message,
                             @Nullable Tooltip tooltip, Runnable action) {
            super(x, y, width, height, message);
            this.action = action;
            if (tooltip != null) {
                setTooltip(tooltip);
            }
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            boolean hovered = isHovered();
            int fill = hovered ? 0xF02F4137 : 0xF0232D27;
            drawSoftRect(context, getX(), getY(), width, height, fill,
                    hovered ? ACCENT : ACCENT_DIM);
            context.drawCenteredTextWithShadow(textRenderer, getMessage(),
                    getX() + width / 2, getY() + (height - 8) / 2,
                    hovered ? 0xFFFFFFFF : TEXT_MAIN);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            action.run();
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }
    }

    private static Item iconFor(CompanionFeature feature) {
        Identifier id = Identifier.tryParse("minecraft:" + feature.icon());
        Item item = id == null ? Items.BOOK : Registries.ITEM.get(id);
        return item == Items.AIR ? Items.BOOK : item;
    }

    private static Item iconFor(CompanionMode mode) {
        return switch (mode) {
            case FOLLOW -> Items.LEAD;
            case STAY -> Items.SHIELD;
            case PASSIVE -> Items.WHITE_WOOL;
            case FIGHT -> Items.IRON_SWORD;
            case WOODCUT -> Items.IRON_AXE;
            case MINE_STONE -> Items.STONE_PICKAXE;
            case MINE_IRON -> Items.IRON_PICKAXE;
            case MINE_DIAMOND -> Items.DIAMOND_PICKAXE;
            case FARM -> Items.WHEAT;
            case FISH -> Items.FISHING_ROD;
            case SHELTER -> Items.OAK_DOOR;
            case AUTO -> Items.COMPASS;
        };
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
