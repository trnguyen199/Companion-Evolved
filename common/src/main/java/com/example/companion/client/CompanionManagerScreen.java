package com.example.companion.client;

import com.example.companion.CompanionClient;
import com.example.companion.entity.CompanionMode;
import com.example.companion.entity.CompanionSeekBlocks;
import com.example.companion.entity.CompanionState;
import com.example.companion.entity.CompanionTask;
import com.example.companion.net.CompanionActionPayload;
import com.example.companion.net.CompanionBulkPayload;
import com.example.companion.net.CompanionListPayload;
import com.example.companion.net.CompanionManagerRequestPayload;
import com.example.companion.net.CompanionMessagePayload;
import com.example.companion.net.CompanionSettingsPayload;
import com.example.companion.net.SetCompanionModePayload;
import com.example.companion.platform.Services;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * G-key roster for players with several companions: group orders on top and one
 * row per companion with its live job, vitals, call, line-up, hold, rename, and
 * an Order view that includes a selectable list of blocks to seek and harvest.
 */
public final class CompanionManagerScreen extends Screen {
    private static final int PANEL_WIDTH = 380;
    private static final int PANEL_HEIGHT = 340;
    private static final int ROW_WIDTH = 352;
    private static final int ROW_HEIGHT = 38;
    private static final int ROW_GAP = 3;
    private static final int VISIBLE_ROWS = 5;
    private static final int NAME_MAX_LENGTH = 24;
    private static final int REFRESH_INTERVAL = 10;

    private static final int BULK_COLUMNS = 4;
    private static final int BULK_WIDTH = 84;
    private static final int BULK_HEIGHT = 22;
    private static final int BULK_GAP = 5;

    private static final int ROW_BUTTON_WIDTH = 42;
    private static final int ROW_BUTTON_HEIGHT = 16;

    private static final int SEEK_COLUMNS = 3;
    private static final int SEEK_ROWS = 8;
    private static final int SEEK_WIDTH = 114;
    private static final int SEEK_HEIGHT = 22;
    private static final int SEEK_GAP_X = 5;
    private static final int SEEK_GAP_Y = 3;

    private static final int PANEL_TOP = 0xFF1B2621;
    private static final int PANEL_BOTTOM = 0xFF0A100D;
    private static final int PANEL_BORDER = 0xFF355744;
    private static final int ACCENT = 0xFF74D698;
    private static final int ACCENT_DIM = 0xFF3E6B4F;
    private static final int TEXT_MAIN = 0xFFF3F7F4;
    private static final int TEXT_MUTED = 0xFFA9C0B1;
    private static final int TEXT_FAINT = 0xFF7E9488;
    private static final int GOLD = 0xFFFFCF6B;
    private static final int DANGER = 0xFFFF8E7A;

    private static final int KIND_RECALL = 0;
    private static final int KIND_LINE = 1;
    private static final int KIND_TP = 2;
    private static final int KIND_RENAME = 3;
    private static final int KIND_ORDERS = 4;
    private static final int KIND_FOLLOW = 5;

    private int panelX;
    private int panelY;
    private int scroll;
    private int seekScroll;
    private int refreshTimer = REFRESH_INTERVAL;
    private int editingId = -1;
    private int editingLanguage;
    private int orderingId = -1;
    private List<CompanionListPayload.Entry> entries = List.of();
    private final List<BulkButton> bulkButtons = new ArrayList<>();
    private final List<RowButton> rowButtons = new ArrayList<>();
    private final List<ClickableWidget> orderButtons = new ArrayList<>();
    private final List<SeekBlockButton> seekButtons = new ArrayList<>();
    @Nullable
    private TextFieldWidget nameField;
    @Nullable
    private ClickableWidget saveButton;
    @Nullable
    private ClickableWidget cancelButton;

    public CompanionManagerScreen() {
        super(Text.translatable("screen.companion.manager.title"));
    }

    @Override
    protected void init() {
        panelX = (width - PANEL_WIDTH) / 2;
        panelY = (height - PANEL_HEIGHT) / 2;
        entries = List.of();
        scroll = 0;
        seekScroll = 0;
        editingId = -1;
        orderingId = -1;
        bulkButtons.clear();
        rowButtons.clear();
        orderButtons.clear();
        seekButtons.clear();

        int gridX = panelX + 14;
        int gridY = panelY + 46;
        int[] actions = {
                CompanionBulkPayload.FOLLOW, CompanionBulkPayload.STAY,
                CompanionBulkPayload.FIGHT, CompanionBulkPayload.LINE,
                CompanionBulkPayload.SPREAD, CompanionBulkPayload.PASSIVE,
                CompanionBulkPayload.RECALL, CompanionBulkPayload.STORE_RESOURCES
        };
        for (int index = 0; index < actions.length; index++) {
            int column = index % BULK_COLUMNS;
            int row = index / BULK_COLUMNS;
            BulkButton button = new BulkButton(actions[index],
                    gridX + column * (BULK_WIDTH + BULK_GAP),
                    gridY + row * (BULK_HEIGHT + 4));
            bulkButtons.add(button);
            addDrawableChild(button);
        }

        CompanionMode[] modes = CompanionMode.uiModes();
        for (int index = 0; index <= modes.length; index++) {
            final CompanionMode mode = index < modes.length ? modes[index] : null;
            ClickableWidget button = new ActionButton(panelX + 14 + (index % 5) * 71,
                    panelY + 43 + (index / 5) * 18, 66, 16,
                    mode == null ? Text.translatable("screen.companion.deposit.short")
                            : Text.translatable("screen.companion.mode.short." + mode.id()), () -> {
                        if (mode != null && orderingId >= 0) {
                            Services.PLATFORM.sendToServer(new SetCompanionModePayload(
                                    orderingId, mode.ordinal()));
                        } else if (orderingId >= 0) {
                            Services.PLATFORM.sendToServer(new CompanionActionPayload(
                                    orderingId, CompanionActionPayload.STORE_RESOURCES));
                        }
                        orderingId = -1;
                        applyEditingVisibility();
                        requestList();
                    });
            orderButtons.add(button);
            addDrawableChild(button);
        }

        ClickableWidget backOrderButton = new ActionButton(panelX + 300, panelY + 28, 66, 13,
                Text.translatable("screen.companion.manager.cancel"), () -> {
                    orderingId = -1;
                    applyEditingVisibility();
                });
        orderButtons.add(backOrderButton);
        addDrawableChild(backOrderButton);

        int seekTop = panelY + 114;
        for (int slot = 0; slot < SEEK_COLUMNS * SEEK_ROWS; slot++) {
            int col = slot % SEEK_COLUMNS;
            int row = slot / SEEK_COLUMNS;
            SeekBlockButton seekBtn = new SeekBlockButton(slot,
                    panelX + 14 + col * (SEEK_WIDTH + SEEK_GAP_X),
                    seekTop + row * (SEEK_HEIGHT + SEEK_GAP_Y));
            seekButtons.add(seekBtn);
            addDrawableChild(seekBtn);
        }

        int listTop = panelY + 116;
        for (int slot = 0; slot < VISIBLE_ROWS; slot++) {
            int rowY = listTop + slot * (ROW_HEIGHT + ROW_GAP);
            for (int kind = 0; kind < 6; kind++) {
                int column = kind % 3;
                int line = kind / 3;
                RowButton button = new RowButton(slot, kind,
                        panelX + 231 + column * 44, rowY + 3 + line * 18);
                rowButtons.add(button);
                addDrawableChild(button);
            }
        }

        nameField = new TextFieldWidget(textRenderer, panelX + 24, panelY + 50, 332, 18,
                Text.translatable("screen.companion.name"));
        nameField.setMaxLength(NAME_MAX_LENGTH);
        nameField.setPlaceholder(Text.translatable("screen.companion.name.placeholder"));
        nameField.setVisible(false);
        addDrawableChild(nameField);

        saveButton = new ActionButton(panelX + 24, panelY + 76, 160, 18,
                Text.translatable("screen.companion.manager.save"), this::saveName);
        saveButton.visible = false;
        addDrawableChild(saveButton);

        cancelButton = new ActionButton(panelX + 196, panelY + 76, 160, 18,
                Text.translatable("screen.companion.manager.cancel"), this::closeRename);
        cancelButton.visible = false;
        addDrawableChild(cancelButton);

        requestList();
        applyEditingVisibility();
        syncRowButtons();
    }

    private void requestList() {
        Services.PLATFORM.sendToServer(CompanionManagerRequestPayload.INSTANCE);
        refreshTimer = REFRESH_INTERVAL;
    }

    /** Called by the networking layer whenever the server sends a fresh roster. */
    public void update(List<CompanionListPayload.Entry> fresh) {
        entries = fresh == null ? List.of() : fresh;
        clampScroll();
        if (editingId >= 0 && entryById(editingId) == null) {
            closeRename();
        }
        if (orderingId >= 0 && entryById(orderingId) == null) {
            orderingId = -1;
            applyEditingVisibility();
        }
        syncRowButtons();
    }

    @Nullable
    private CompanionListPayload.Entry entryFor(int slot) {
        int index = scroll + slot;
        return index >= 0 && index < entries.size() ? entries.get(index) : null;
    }

    @Nullable
    private CompanionListPayload.Entry entryById(int id) {
        for (CompanionListPayload.Entry entry : entries) {
            if (entry.id() == id) {
                return entry;
            }
        }
        return null;
    }

    private void clampScroll() {
        int max = Math.max(0, entries.size() - VISIBLE_ROWS);
        scroll = Math.max(0, Math.min(scroll, max));
    }

    private void clampSeekScroll() {
        int totalRows = (CompanionSeekBlocks.all().size() + SEEK_COLUMNS - 1) / SEEK_COLUMNS;
        int maxRowScroll = Math.max(0, totalRows - SEEK_ROWS);
        seekScroll = Math.max(0, Math.min(seekScroll, maxRowScroll));
    }

    private void syncRowButtons() {
        boolean showRows = orderingId < 0;
        for (RowButton button : rowButtons) {
            button.visible = showRows && entryFor(button.slot) != null;
        }
    }

    private void openRename(CompanionListPayload.Entry entry) {
        orderingId = -1;
        editingId = entry.id();
        editingLanguage = entry.language();
        if (nameField != null) {
            nameField.setText(entry.name());
            nameField.setVisible(true);
            nameField.setFocused(true);
            nameField.setCursorToEnd(false);
            setFocused(nameField);
        }
        applyEditingVisibility();
    }

    private void closeRename() {
        editingId = -1;
        if (nameField != null) {
            nameField.setVisible(false);
            nameField.setFocused(false);
        }
        setFocused(null);
        applyEditingVisibility();
    }

    private void saveName() {
        if (nameField == null || editingId < 0) {
            return;
        }
        Services.PLATFORM.sendToServer(new CompanionSettingsPayload(editingId,
                nameField.getText(), editingLanguage));
        closeRename();
        requestList();
    }

    private void applyEditingVisibility() {
        boolean editing = editingId >= 0;
        boolean ordering = orderingId >= 0;
        for (BulkButton button : bulkButtons) {
            button.visible = !editing && !ordering;
        }
        for (ClickableWidget button : orderButtons) {
            button.visible = ordering;
        }
        for (SeekBlockButton button : seekButtons) {
            button.visible = ordering && button.entry() != null;
        }
        if (saveButton != null) {
            saveButton.visible = editing;
        }
        if (cancelButton != null) {
            cancelButton.visible = editing;
        }
        if (nameField != null) {
            nameField.setVisible(editing);
        }
        syncRowButtons();
    }

    @Override
    public void tick() {
        super.tick();
        if (--refreshTimer <= 0) {
            requestList();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (editingId >= 0) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                saveName();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeRename();
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (orderingId >= 0 && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            orderingId = -1;
            applyEditingVisibility();
            return true;
        }
        if (CompanionClient.isManagerKey(keyCode, scanCode)) {
            CompanionClient.waitForManagerKeyRelease();
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount,
                                 double verticalAmount) {
        if (orderingId >= 0) {
            int seekTop = panelY + 114;
            int seekBottom = seekTop + SEEK_ROWS * (SEEK_HEIGHT + SEEK_GAP_Y);
            if (mouseX >= panelX + 14 && mouseX <= panelX + 366
                    && mouseY >= seekTop && mouseY <= seekBottom) {
                seekScroll -= (int) Math.signum(verticalAmount);
                clampSeekScroll();
                applyEditingVisibility();
                return true;
            }
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        int listTop = panelY + 116;
        int listBottom = listTop + VISIBLE_ROWS * (ROW_HEIGHT + ROW_GAP);
        if (mouseX >= panelX + 14 && mouseX <= panelX + 366
                && mouseY >= listTop && mouseY <= listBottom) {
            scroll -= (int) Math.signum(verticalAmount);
            clampScroll();
            syncRowButtons();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        renderDarkening(context);
        drawRoundedPanel(context, panelX, panelY, PANEL_WIDTH, PANEL_HEIGHT, 6);
        context.fill(panelX + 8, panelY, panelX + PANEL_WIDTH - 8, panelY + 2, ACCENT);
        context.fill(panelX + 6, panelY + 2, panelX + PANEL_WIDTH - 6, panelY + 3,
                0x33FFFFFF);
        context.draw();

        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, panelY + 8,
                TEXT_MAIN);
        context.drawCenteredTextWithShadow(textRenderer,
                Text.translatable("screen.companion.manager.subtitle", entries.size()),
                width / 2, panelY + 20, TEXT_MUTED);

        if (editingId >= 0) {
            drawRenameBox(context);
        } else if (orderingId >= 0) {
            CompanionListPayload.Entry entry = entryById(orderingId);
            context.drawTextWithShadow(textRenderer,
                    Text.translatable("screen.companion.manager.orders",
                            entry == null ? "" : entry.name()),
                    panelX + 14, panelY + 31, ACCENT);
        } else {
            section(context, "screen.companion.manager.section.bulk", panelY + 34);
        }

        if (orderingId >= 0) {
            section(context, "screen.companion.section.seek_blocks", panelY + 102);
            drawSeekScrollbar(context);
        } else {
            section(context, "screen.companion.manager.section.list", panelY + 102, entries.size());
            context.draw();
            drawRows(context);
        }
        context.drawCenteredTextWithShadow(textRenderer,
                Text.translatable("screen.companion.manager.hint"), width / 2, panelY + 324,
                TEXT_FAINT);
        context.draw();
    }

    private void drawSeekScrollbar(DrawContext context) {
        int totalRows = (CompanionSeekBlocks.all().size() + SEEK_COLUMNS - 1) / SEEK_COLUMNS;
        if (totalRows <= SEEK_ROWS) {
            return;
        }
        int max = totalRows - SEEK_ROWS;
        int trackTop = panelY + 114;
        int trackHeight = SEEK_ROWS * (SEEK_HEIGHT + SEEK_GAP_Y) - SEEK_GAP_Y;
        int thumbHeight = Math.max(18, trackHeight * SEEK_ROWS / totalRows);
        int thumbTop = trackTop + (trackHeight - thumbHeight) * seekScroll / max;
        context.fill(panelX + 369, trackTop, panelX + 372, trackTop + trackHeight, 0x332C5B3F);
        context.fill(panelX + 369, thumbTop, panelX + 372, thumbTop + thumbHeight, ACCENT_DIM);
    }

    private void drawRenameBox(DrawContext context) {
        drawSoftRect(context, panelX + 12, panelY + 30, 356, 70, 0xF00D1511, ACCENT_DIM);
        CompanionListPayload.Entry entry = entryById(editingId);
        String current = entry == null ? "" : entry.name();
        context.drawTextWithShadow(textRenderer,
                Text.translatable("screen.companion.manager.rename", current),
                panelX + 24, panelY + 36, ACCENT);
        Text hint = Text.translatable("screen.companion.manager.rename.hint");
        context.drawTextWithShadow(textRenderer, hint,
                panelX + 368 - textRenderer.getWidth(hint), panelY + 36, TEXT_FAINT);
    }

    private void drawRows(DrawContext context) {
        int listTop = panelY + 116;
        for (int slot = 0; slot < VISIBLE_ROWS; slot++) {
            int rowY = listTop + slot * (ROW_HEIGHT + ROW_GAP);
            CompanionListPayload.Entry entry = entryFor(slot);
            if (entry == null) {
                if (entries.isEmpty() && slot == 0) {
                    context.drawCenteredTextWithShadow(textRenderer,
                            Text.translatable("screen.companion.manager.empty"),
                            panelX + PANEL_WIDTH / 2, rowY + 20, TEXT_FAINT);
                    context.drawCenteredTextWithShadow(textRenderer,
                            Text.translatable("screen.companion.manager.empty.hint"),
                            panelX + PANEL_WIDTH / 2, rowY + 34, TEXT_FAINT);
                }
                continue;
            }
            drawRow(context, entry, rowY);
        }
        if (entries.size() > VISIBLE_ROWS) {
            int max = entries.size() - VISIBLE_ROWS;
            int trackHeight = VISIBLE_ROWS * (ROW_HEIGHT + ROW_GAP) - ROW_GAP;
            int thumbHeight = Math.max(18, trackHeight * VISIBLE_ROWS / entries.size());
            int thumbTop = listTop + (trackHeight - thumbHeight) * scroll / max;
            context.fill(panelX + 369, listTop, panelX + 372, listTop + trackHeight,
                    0x332C5B3F);
            context.fill(panelX + 369, thumbTop, panelX + 372, thumbTop + thumbHeight,
                    ACCENT_DIM);
        }
    }

    private void drawRow(DrawContext context, CompanionListPayload.Entry entry, int rowY) {
        int rowX = panelX + 14;
        boolean editing = entry.id() == editingId;
        drawSoftRect(context, rowX, rowY, ROW_WIDTH, ROW_HEIGHT,
                editing ? 0xF02F3D35 : 0xF0222B26, editing ? GOLD : 0xFF2E4538);
        context.draw();

        CompanionMode mode = CompanionMode.byIndex(entry.mode());
        context.drawItem(new ItemStack(iconFor(mode)), rowX + 5, rowY + 11);
        context.draw();

        int textX = rowX + 26;
        int textWidth = 185;
        String name = textRenderer.trimToWidth(entry.name(), textWidth);
        context.drawTextWithShadow(textRenderer, Text.literal(name), textX, rowY + 3,
                editing ? 0xFFFFFFFF : TEXT_MAIN);

        CompanionState state = CompanionState.byIndex(entry.state());
        CompanionTask task = CompanionTask.byIndex(entry.task());
        Text line2 = Text.translatable("screen.companion.manager.line2",
                Text.translatable(state.translationKey()),
                Text.translatable(task.translationKey()));
        context.drawTextWithShadow(textRenderer,
                Text.literal(textRenderer.trimToWidth(line2.getString(), textWidth)),
                textX, rowY + 14, stateColor(state));

        Text line3 = Text.translatable("screen.companion.manager.line3",
                Text.translatable(mode.translationKey()),
                Math.round(entry.health()), Math.round(entry.maxHealth()),
                entry.hunger(), entry.distance());
        context.drawTextWithShadow(textRenderer,
                Text.literal(textRenderer.trimToWidth(line3.getString(), textWidth)),
                textX, rowY + 25, TEXT_FAINT);
    }

    private static int stateColor(CompanionState state) {
        return switch (state) {
            case COMBAT, FLEEING -> DANGER;
            case EATING -> GOLD;
            case SLEEPING -> 0xFF9AA7FF;
            default -> TEXT_MUTED;
        };
    }

    private void section(DrawContext context, String key, int y) {
        context.drawTextWithShadow(textRenderer, Text.translatable(key), panelX + 14, y,
                ACCENT);
    }

    private void section(DrawContext context, String key, int y, int count) {
        context.drawTextWithShadow(textRenderer, Text.translatable(key, count), panelX + 14, y,
                ACCENT);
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
            context.drawItem(new ItemStack(entry.icon()), getX() + 4, getY() + 3);
            Text label = Text.translatable(entry.labelKey());
            String trimmed = textRenderer.trimToWidth(label.getString(), width - 26);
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
            if (entry != null && orderingId >= 0) {
                Services.PLATFORM.sendToServer(new CompanionMessagePayload(orderingId, entry.command()));
                orderingId = -1;
                applyEditingVisibility();
                requestList();
            }
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }
    }

    private final class BulkButton extends ClickableWidget {
        private final int action;

        private BulkButton(int action, int x, int y) {
            super(x, y, BULK_WIDTH, BULK_HEIGHT, Text.translatable(bulkLabelKey(action)));
            this.action = action;
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            boolean hovered = isHovered();
            drawSoftRect(context, getX(), getY(), width, height,
                    hovered ? 0xF02F4137 : 0xF0232D27,
                    hovered ? ACCENT : ACCENT_DIM);
            context.drawCenteredTextWithShadow(textRenderer, getMessage(),
                    getX() + width / 2, getY() + (height - 8) / 2,
                    hovered ? 0xFFFFFFFF : TEXT_MAIN);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            Services.PLATFORM.sendToServer(new CompanionBulkPayload(action));
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }
    }

    private final class RowButton extends ClickableWidget {
        private final int slot;
        private final int kind;

        private RowButton(int slot, int kind, int x, int y) {
            super(x, y, ROW_BUTTON_WIDTH, ROW_BUTTON_HEIGHT,
                    Text.translatable(rowLabelKey(kind)));
            this.slot = slot;
            this.kind = kind;
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            CompanionListPayload.Entry entry = entryFor(slot);
            if (entry == null) {
                return;
            }
            boolean hovered = isHovered();
            int fill = hovered ? 0xF02F4137 : 0xF0232D27;
            int border = hovered ? ACCENT : ACCENT_DIM;
            if (kind == KIND_RENAME && entry.id() == editingId) {
                fill = 0xF03A3420;
                border = GOLD;
            }
            drawSoftRect(context, getX(), getY(), width, height, fill, border);
            context.drawCenteredTextWithShadow(textRenderer, getMessage(),
                    getX() + width / 2, getY() + (height - 8) / 2,
                    hovered ? 0xFFFFFFFF : TEXT_MAIN);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            CompanionListPayload.Entry entry = entryFor(slot);
            if (entry == null) {
                return;
            }
            switch (kind) {
                case KIND_RECALL -> Services.PLATFORM.sendToServer(new CompanionActionPayload(
                        entry.id(), CompanionActionPayload.RECALL));
                case KIND_LINE -> Services.PLATFORM.sendToServer(new CompanionActionPayload(
                        entry.id(), CompanionActionPayload.LINE_UP));
                case KIND_TP -> Services.PLATFORM.sendToServer(new CompanionActionPayload(
                        entry.id(), CompanionActionPayload.TP_TO_COMPANION));
                case KIND_RENAME -> openRename(entry);
                case KIND_ORDERS -> {
                    closeRename();
                    orderingId = entry.id();
                    seekScroll = 0;
                    applyEditingVisibility();
                }
                case KIND_FOLLOW -> Services.PLATFORM.sendToServer(new CompanionActionPayload(
                        entry.id(), CompanionActionPayload.FOLLOW));
                default -> {
                }
            }
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }
    }

    private final class ActionButton extends ClickableWidget {
        private final Runnable action;

        private ActionButton(int x, int y, int width, int height, Text message,
                             Runnable action) {
            super(x, y, width, height, message);
            this.action = action;
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            boolean hovered = isHovered();
            drawSoftRect(context, getX(), getY(), width, height,
                    hovered ? 0xF02F4137 : 0xF0232D27,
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

    private static String bulkLabelKey(int action) {
        return switch (action) {
            case CompanionBulkPayload.STAY -> "screen.companion.manager.bulk.stay";
            case CompanionBulkPayload.FIGHT -> "screen.companion.manager.bulk.fight";
            case CompanionBulkPayload.PASSIVE -> "screen.companion.manager.bulk.passive";
            case CompanionBulkPayload.LINE -> "screen.companion.manager.bulk.line";
            case CompanionBulkPayload.SPREAD -> "screen.companion.manager.bulk.spread";
            case CompanionBulkPayload.RECALL -> "screen.companion.manager.bulk.recall";
            case CompanionBulkPayload.STORE_RESOURCES -> "screen.companion.deposit";
            default -> "screen.companion.manager.bulk.follow";
        };
    }

    private static String rowLabelKey(int kind) {
        return switch (kind) {
            case KIND_RECALL -> "screen.companion.manager.row.recall";
            case KIND_LINE -> "screen.companion.manager.row.line";
            case KIND_TP -> "screen.companion.tp_to";
            case KIND_ORDERS -> "screen.companion.manager.row.orders";
            case KIND_FOLLOW -> "screen.companion.manager.row.follow";
            default -> "screen.companion.manager.row.rename";
        };
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
