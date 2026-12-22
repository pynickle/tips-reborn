package com.euphony.tips_reborn.client.screen;

import com.euphony.tips_reborn.client.TipCardRenderer;
import com.euphony.tips_reborn.client.TipComponentResolver;
import com.euphony.tips_reborn.client.TipManager;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.config.screen.MissingYaclScreen;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.service.TipBagScheduler;
import com.euphony.tips_reborn.service.TipLayoutCalculator;
import com.euphony.tips_reborn.service.TipLayoutCalculator.LayoutResult;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Pure vanilla two-pane screen for searching, filtering, previewing, inspecting live
 * {@link com.euphony.tips_reborn.model.DisplayConditionSet} status, and muting tips or namespaces.
 */
public final class TipBrowserScreen extends Screen {
    private static final int TOP_BAR_HEIGHT = 54;
    private static final int BOTTOM_BAR_HEIGHT = 34;
    private static final int PADDING = 10;
    private static final int METADATA_RESERVE_HEIGHT = 76;

    private final Screen contextScreen;
    private final Supplier<Screen> onCloseScreenSupplier;

    private ConditionContext liveContext = ConditionContext.EMPTY;
    private String searchQuery = "";
    private List<String> availableNamespaces = List.of();
    private List<TipId> availableCategories = List.of();
    private int namespaceIndex = -1; // -1 = all
    private int categoryIndex = -1;  // -1 = all

    private List<TipDefinition> filteredTips = List.of();
    private TipId selectedTipId;

    private EditBox searchBox;
    private Button namespaceButton;
    private Button categoryButton;
    private TipListWidget tipList;
    private Button muteTipButton;
    private Button muteNamespaceButton;
    private Button reloadButton;
    private Button doneButton;

    private int listWidth;
    private int rightPaneX;
    private int rightPaneWidth;
    private int contentTop;
    private int contentBottom;

    private LayoutResult previewLayout;
    private int previewClipBottom;
    private List<FormattedCharSequence> previewTitleLines = List.of();
    private List<FormattedCharSequence> previewBodyLines = List.of();

    private Component statusFeedback;
    private long statusFeedbackUntilMs;

    public TipBrowserScreen(Screen parent) {
        this(parent, () -> parent);
    }

    public TipBrowserScreen(Screen contextScreen, Supplier<Screen> onCloseScreenSupplier) {
        super(Component.translatable("gui.tips_reborn.browser.title"));
        this.contextScreen = resolveContextScreen(contextScreen);
        this.onCloseScreenSupplier = onCloseScreenSupplier != null ? onCloseScreenSupplier : () -> null;
    }

    @Override
    protected void init() {
        this.liveContext = TipManager.INSTANCE.buildContext(this.minecraft, this.contextScreen);
        rebuildFilterOptions();

        this.contentTop = TOP_BAR_HEIGHT;
        this.contentBottom = this.height - BOTTOM_BAR_HEIGHT;
        int usableWidth = Math.max(240, this.width - PADDING * 2);
        this.listWidth = Math.max(150, Math.min(280, (int) (usableWidth * 0.44f)));
        this.rightPaneX = PADDING + this.listWidth + PADDING;
        this.rightPaneWidth = Math.max(120, this.width - this.rightPaneX - PADDING);

        // Top filter bar
        int filterY = 26;
        int buttonGap = 6;
        int filterBtnWidth = Math.min(125, Math.max(84, (usableWidth - 110) / 3));
        int searchWidth = Math.max(80, usableWidth - filterBtnWidth * 2 - buttonGap * 2);

        this.searchBox = new EditBox(
                this.font,
                PADDING,
                filterY,
                searchWidth,
                20,
                Component.translatable("gui.tips_reborn.browser.search")
        );
        this.searchBox.setHint(Component.translatable("gui.tips_reborn.browser.search"));
        this.searchBox.setValue(this.searchQuery);
        this.searchBox.setResponder(value -> {
            this.searchQuery = value == null ? "" : value;
            refreshFilteredTips();
        });
        this.addRenderableWidget(this.searchBox);

        int nsBtnX = PADDING + searchWidth + buttonGap;
        this.namespaceButton = this.addRenderableWidget(Button.builder(
                        getNamespaceButtonLabel(),
                        btn -> {
                            cycleNamespace();
                            btn.setMessage(getNamespaceButtonLabel());
                            refreshFilteredTips();
                        }
                )
                .bounds(nsBtnX, filterY, filterBtnWidth, 20)
                .build());

        int catBtnX = nsBtnX + filterBtnWidth + buttonGap;
        this.categoryButton = this.addRenderableWidget(Button.builder(
                        getCategoryButtonLabel(),
                        btn -> {
                            cycleCategory();
                            btn.setMessage(getCategoryButtonLabel());
                            refreshFilteredTips();
                        }
                )
                .bounds(catBtnX, filterY, filterBtnWidth, 20)
                .build());

        // Left pane scrollable list
        int listHeight = Math.max(40, this.contentBottom - this.contentTop);
        this.tipList = new TipListWidget(this.minecraft, this.listWidth, listHeight, this.contentTop, 32);
        this.tipList.setX(PADDING);
        this.addRenderableWidget(this.tipList);

        // Right pane action buttons
        int actionY = this.contentBottom - 26;
        int halfBtnWidth = Math.max(60, (this.rightPaneWidth - 16 - 6) / 2);
        this.muteTipButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.browser.mute_tip"),
                        btn -> toggleMuteSelectedTip()
                )
                .bounds(this.rightPaneX + 8, actionY, halfBtnWidth, 20)
                .build());

        this.muteNamespaceButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.browser.mute_namespace"),
                        btn -> toggleMuteSelectedNamespace()
                )
                .bounds(this.rightPaneX + 8 + halfBtnWidth + 6, actionY, halfBtnWidth, 20)
                .build());

        // Bottom bar buttons
        int bottomY = this.height - 26;
        this.reloadButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.browser.reload"),
                        btn -> handleReload()
                )
                .bounds(PADDING, bottomY, 100, 20)
                .build());

        this.doneButton = this.addRenderableWidget(Button.builder(
                        CommonComponents.GUI_DONE,
                        btn -> this.onClose()
                )
                .bounds(this.width - PADDING - 100, bottomY, 100, 20)
                .build());

        refreshFilteredTips();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        // Draw right-pane panel and border during background pass so mute buttons render cleanly on top
        renderRightPaneBackground(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        // Header title & count
        graphics.drawString(this.font, this.title, PADDING, 10, 0xFFFFFF, true);
        int totalTips = TipManager.INSTANCE.getAllTips().size();
        Component countLabel = Component.translatable("gui.tips_reborn.browser.count", this.filteredTips.size(), totalTips);
        int countWidth = this.font.width(countLabel);
        graphics.drawString(this.font, countLabel, this.width - PADDING - countWidth, 10, 0xB8C0D0, true);

        // Empty state over list if no results
        if (this.filteredTips.isEmpty()) {
            Component emptyText = Component.translatable("gui.tips_reborn.browser.empty");
            graphics.drawCenteredString(
                    this.font,
                    emptyText,
                    PADDING + this.listWidth / 2,
                    this.contentTop + Math.max(16, (this.contentBottom - this.contentTop) / 2 - 4),
                    0xA0A8B8
            );
        }

        // Right detail / preview pane contents (panel backdrop already drawn in renderBackground)
        renderRightPaneContent(graphics, mouseX, mouseY);

        // Optional reload toast text in bottom bar
        if (this.statusFeedback != null && Util.getMillis() < this.statusFeedbackUntilMs) {
            graphics.drawCenteredString(this.font, this.statusFeedback, this.width / 2, this.height - 20, 0x7EE081);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0
                && this.previewLayout != null
                && mouseY < this.previewClipBottom
                && this.previewLayout.isPointInsideCard(mouseX, mouseY)) {
            Style clicked = TipCardRenderer.findClickedStyle(
                    this.font,
                    this.previewLayout,
                    this.previewTitleLines,
                    this.previewBodyLines,
                    mouseX,
                    mouseY
            );
            if (TipCardRenderer.handleComponentClickedSafely(this, clicked)) {
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.onCloseScreenSupplier.get());
        }
    }

    private void renderRightPaneBackground(GuiGraphics graphics) {
        int paneX = this.rightPaneX;
        int paneY = this.contentTop;
        int paneW = this.rightPaneWidth;
        int paneH = Math.max(40, this.contentBottom - this.contentTop);
        if (paneW <= 0 || paneH <= 0) {
            return;
        }
        graphics.fill(paneX, paneY, paneX + paneW, paneY + paneH, 0xAA10131A);
        graphics.renderOutline(paneX, paneY, paneW, paneH, 0xFF333A4A);
    }

    private void renderRightPaneContent(GuiGraphics graphics, int mouseX, int mouseY) {
        int paneX = this.rightPaneX;
        int paneY = this.contentTop;
        int paneW = this.rightPaneWidth;
        int paneH = Math.max(40, this.contentBottom - this.contentTop);

        TipDefinition selected = getSelectedTip();
        if (selected == null) {
            this.previewLayout = null;
            this.previewClipBottom = paneY;
            this.previewTitleLines = List.of();
            this.previewBodyLines = List.of();
            Component empty = Component.translatable("gui.tips_reborn.browser.empty");
            graphics.drawCenteredString(this.font, empty, paneX + paneW / 2, paneY + paneH / 2 - 4, 0x8F97A8);
            return;
        }

        TipsRebornConfig config = TipsRebornConfig.get();
        int innerX = paneX + 10;
        int innerW = Math.max(60, paneW - 20);
        int cursorY = paneY + 10;

        // "Preview" heading
        graphics.drawString(
                this.font,
                Component.translatable("gui.tips_reborn.browser.preview"),
                innerX,
                cursorY,
                0xA8B3C7,
                true
        );
        cursorY += 14;

        // Live styled tip card preview (clipped cleanly above metadata and action buttons)
        TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(selected);
        int cardMaxTextW = Math.max(40, innerW - TipLayoutCalculator.CARD_PADDING_X * 2);
        List<FormattedCharSequence> titleLines = this.font.split(resolved.title(), cardMaxTextW);
        List<FormattedCharSequence> bodyLines = this.font.split(resolved.body(), cardMaxTextW);

        int titleH = titleLines.size() * this.font.lineHeight;
        int bodyH = bodyLines.size() * this.font.lineHeight;

        LayoutResult preview = TipLayoutCalculator.calculateAt(
                innerX,
                cursorY,
                innerW,
                titleH,
                bodyH,
                config.showProgressBar
        );
        int metaLimitY = this.contentBottom - 32;
        int maxPreviewBottom = Math.max(cursorY + 20, metaLimitY - METADATA_RESERVE_HEIGHT);

        this.previewLayout = preview;
        this.previewClipBottom = Math.min(preview.cardRect().bottom(), maxPreviewBottom);
        this.previewTitleLines = titleLines;
        this.previewBodyLines = bodyLines;

        graphics.enableScissor(innerX, cursorY, innerX + innerW, maxPreviewBottom);
        TipCardRenderer.renderCard(
                graphics,
                this.font,
                preview,
                titleLines,
                bodyLines,
                resolved.accentColor(),
                config.showBackgroundCard,
                config.showProgressBar,
                0.35f,
                0.0f,
                false,
                1.0f,
                mouseX,
                mouseY
        );
        graphics.disableScissor();

        cursorY = this.previewClipBottom + 10;

        // Metadata section
        if (cursorY < metaLimitY) {
            drawTruncatedLine(graphics, Component.literal(selected.id().toString()), innerX, cursorY, innerW, 0xEAECEF);
            cursorY += 12;
        }

        if (cursorY < metaLimitY) {
            Component sourceLine = Component.translatable("gui.tips_reborn.browser.source", formatSource(selected));
            drawTruncatedLine(graphics, sourceLine, innerX, cursorY, innerW, 0xB8C0D0);
            cursorY += 12;
        }

        if (cursorY < metaLimitY) {
            TipCategory category = TipCategory.resolve(selected.category());
            Component catName = Component.translatable(category.translationKey());
            Component catLine = Component.translatable("gui.tips_reborn.browser.category", catName);
            drawTruncatedLine(graphics, catLine, innerX, cursorY, innerW, 0xD0D6E2);
            cursorY += 12;
        }

        if (cursorY < metaLimitY) {
            int durationMs = TipBagScheduler.computeDurationMs(selected, resolved.body().getString(), config);
            String durationStr = String.format(Locale.ROOT, "%.1fs", durationMs / 1000.0f);
            Component durationLine = Component.translatable("gui.tips_reborn.browser.duration", durationStr);
            drawTruncatedLine(graphics, durationLine, innerX, cursorY, innerW, 0xD0D6E2);
            cursorY += 14;
        }

        if (cursorY + 14 <= metaLimitY) {
            boolean muted = config.isMuted(selected.id());
            boolean matches = TipManager.INSTANCE.matchesConditions(selected, this.liveContext);

            int pillX = innerX;
            Component muteBadge = Component.translatable(muted
                    ? "gui.tips_reborn.browser.status.muted"
                    : "gui.tips_reborn.browser.status.active");
            int muteColor = muted ? 0xD65A5A : 0x5AB87A;
            pillX += drawStatusPill(graphics, muteBadge, pillX, cursorY, muteColor) + 6;

            Component condBadge = Component.translatable(matches
                    ? "gui.tips_reborn.browser.status.matches"
                    : "gui.tips_reborn.browser.status.filtered");
            int condColor = matches ? 0x5CA8E6 : 0xC9974E;
            drawStatusPill(graphics, condBadge, pillX, cursorY, condColor);
        }
    }

    private int drawStatusPill(GuiGraphics graphics, Component label, int x, int y, int accentRgb) {
        int textW = this.font.width(label);
        int pillW = textW + 10;
        int pillH = 14;
        graphics.fill(x, y, x + pillW, y + pillH, 0xCC1E232E);
        graphics.renderOutline(x, y, pillW, pillH, (0xCC << 24) | accentRgb);
        graphics.drawString(this.font, label, x + 5, y + 3, 0xFF000000 | accentRgb, false);
        return pillW;
    }

    private void drawTruncatedLine(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        String plain = this.font.plainSubstrByWidth(text.getString(), maxWidth);
        graphics.drawString(this.font, plain, x, y, color, false);
    }

    private static String formatSource(TipDefinition tip) {
        String typeLabel = tip.sourceType() != null
                ? tip.sourceType().name().toLowerCase(Locale.ROOT)
                : "unknown";
        String sourceLabel = tip.sourceLabel();
        if (sourceLabel == null || sourceLabel.isBlank()) {
            return typeLabel;
        }
        return typeLabel + " (" + sourceLabel + ")";
    }

    /**
     * Treats configuration, mod-list, and disabled-title screens as non-gameplay parent contexts
     * so built-in tips evaluate cleanly against live world/mod/biome/dimension/advancement state
     * instead of falsely failing screen target matching.
     */
    private static Screen resolveContextScreen(Screen screen) {
        if (screen == null
                || screen instanceof MissingYaclScreen
                || screen instanceof TipBrowserScreen) {
            return null;
        }
        if (screen instanceof TitleScreen && !TipsRebornConfig.get().showOnTitleScreen) {
            return null;
        }
        String className = screen.getClass().getName();
        if (className.startsWith("dev.isxander.yacl3.")
                || className.startsWith("com.terraformersmc.modmenu.")
                || className.equals("net.neoforged.neoforge.client.gui.ModListScreen")
                || className.endsWith(".ModListScreen")
                || className.endsWith(".ModsScreen")
                || className.endsWith(".ConfigScreen")
                || className.endsWith(".ConfigurationScreen")) {
            return null;
        }
        return screen;
    }

    private void rebuildFilterOptions() {
        Set<String> namespaces = new LinkedHashSet<>();
        Set<TipId> categories = new LinkedHashSet<>();
        for (TipDefinition tip : TipManager.INSTANCE.getAllTips()) {
            namespaces.add(tip.id().namespace());
            if (tip.category() != null) {
                categories.add(tip.category());
            }
        }
        String currentNs = (namespaceIndex >= 0 && namespaceIndex < availableNamespaces.size())
                ? availableNamespaces.get(namespaceIndex)
                : null;
        TipId currentCat = (categoryIndex >= 0 && categoryIndex < availableCategories.size())
                ? availableCategories.get(categoryIndex)
                : null;

        this.availableNamespaces = List.copyOf(namespaces);
        this.availableCategories = List.copyOf(categories);
        this.namespaceIndex = currentNs != null ? this.availableNamespaces.indexOf(currentNs) : -1;
        this.categoryIndex = currentCat != null ? this.availableCategories.indexOf(currentCat) : -1;
    }

    private void cycleNamespace() {
        if (availableNamespaces.isEmpty()) {
            namespaceIndex = -1;
            return;
        }
        namespaceIndex++;
        if (namespaceIndex >= availableNamespaces.size()) {
            namespaceIndex = -1;
        }
    }

    private void cycleCategory() {
        if (availableCategories.isEmpty()) {
            categoryIndex = -1;
            return;
        }
        categoryIndex++;
        if (categoryIndex >= availableCategories.size()) {
            categoryIndex = -1;
        }
    }

    private Component getNamespaceButtonLabel() {
        if (namespaceIndex < 0 || namespaceIndex >= availableNamespaces.size()) {
            return Component.translatable("gui.tips_reborn.browser.all_namespaces");
        }
        return Component.literal(availableNamespaces.get(namespaceIndex));
    }

    private Component getCategoryButtonLabel() {
        if (categoryIndex < 0 || categoryIndex >= availableCategories.size()) {
            return Component.translatable("gui.tips_reborn.browser.all_categories");
        }
        TipCategory cat = TipCategory.resolve(availableCategories.get(categoryIndex));
        return Component.translatable(cat.translationKey());
    }

    private void refreshFilteredTips() {
        String query = this.searchQuery == null ? "" : this.searchQuery.trim().toLowerCase(Locale.ROOT);
        String nsFilter = (namespaceIndex >= 0 && namespaceIndex < availableNamespaces.size())
                ? availableNamespaces.get(namespaceIndex)
                : null;
        TipId catFilter = (categoryIndex >= 0 && categoryIndex < availableCategories.size())
                ? availableCategories.get(categoryIndex)
                : null;

        List<TipDefinition> matched = new ArrayList<>();
        for (TipDefinition tip : TipManager.INSTANCE.getAllTips()) {
            if (nsFilter != null && !tip.id().namespace().equals(nsFilter)) {
                continue;
            }
            if (catFilter != null && !catFilter.equals(tip.category())) {
                continue;
            }
            if (!query.isEmpty()) {
                TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(tip);
                String hayId = tip.id().toString().toLowerCase(Locale.ROOT);
                String hayTitle = resolved.title().getString().toLowerCase(Locale.ROOT);
                String hayBody = resolved.body().getString().toLowerCase(Locale.ROOT);
                if (!hayId.contains(query) && !hayTitle.contains(query) && !hayBody.contains(query)) {
                    continue;
                }
            }
            matched.add(tip);
        }

        this.filteredTips = List.copyOf(matched);
        if (this.tipList != null) {
            this.tipList.setTips(this.filteredTips, this.selectedTipId);
        }

        if (getSelectedTip() == null && !this.filteredTips.isEmpty()) {
            selectTip(this.filteredTips.get(0));
        } else {
            updateActionButtons();
        }
    }

    private void selectTip(TipDefinition tip) {
        this.selectedTipId = tip != null ? tip.id() : null;
        if (this.tipList != null) {
            this.tipList.selectById(this.selectedTipId);
        }
        updateActionButtons();
    }

    private TipDefinition getSelectedTip() {
        if (this.selectedTipId == null) {
            return null;
        }
        for (TipDefinition tip : this.filteredTips) {
            if (tip.id().equals(this.selectedTipId)) {
                return tip;
            }
        }
        return null;
    }

    private void updateActionButtons() {
        TipDefinition selected = getSelectedTip();
        boolean hasSelection = selected != null;
        if (this.muteTipButton != null) {
            this.muteTipButton.active = hasSelection;
            if (hasSelection) {
                boolean tipMuted = TipsRebornConfig.get().isTipMuted(selected.id());
                this.muteTipButton.setMessage(Component.translatable(tipMuted
                        ? "gui.tips_reborn.browser.unmute_tip"
                        : "gui.tips_reborn.browser.mute_tip"));
            } else {
                this.muteTipButton.setMessage(Component.translatable("gui.tips_reborn.browser.mute_tip"));
            }
        }
        if (this.muteNamespaceButton != null) {
            this.muteNamespaceButton.active = hasSelection;
            if (hasSelection) {
                boolean nsMuted = TipsRebornConfig.get().isNamespaceMuted(selected.id().namespace());
                this.muteNamespaceButton.setMessage(Component.translatable(nsMuted
                        ? "gui.tips_reborn.browser.unmute_namespace"
                        : "gui.tips_reborn.browser.mute_namespace"));
            } else {
                this.muteNamespaceButton.setMessage(Component.translatable("gui.tips_reborn.browser.mute_namespace"));
            }
        }
    }

    private void toggleMuteSelectedTip() {
        TipDefinition selected = getSelectedTip();
        if (selected == null) {
            return;
        }
        TipsRebornConfig.get().toggleMuteTip(selected.id());
        TipsRebornConfig.save();
        updateActionButtons();
    }

    private void toggleMuteSelectedNamespace() {
        TipDefinition selected = getSelectedTip();
        if (selected == null) {
            return;
        }
        TipsRebornConfig.get().toggleMuteNamespace(selected.id().namespace());
        TipsRebornConfig.save();
        updateActionButtons();
    }

    private void handleReload() {
        int count = TipManager.INSTANCE.reloadFromClient();
        this.liveContext = TipManager.INSTANCE.buildContext(this.minecraft, this.contextScreen);
        rebuildFilterOptions();
        if (this.namespaceButton != null) {
            this.namespaceButton.setMessage(getNamespaceButtonLabel());
        }
        if (this.categoryButton != null) {
            this.categoryButton.setMessage(getCategoryButtonLabel());
        }
        refreshFilteredTips();
        this.statusFeedback = Component.translatable("text.tips_reborn.reload.complete", count);
        this.statusFeedbackUntilMs = Util.getMillis() + 3000L;
    }

    private final class TipListWidget extends ObjectSelectionList<TipListEntry> {
        TipListWidget(Minecraft mc, int width, int height, int y, int itemHeight) {
            super(mc, width, height, y, itemHeight);
        }

        void setTips(List<TipDefinition> tips, TipId keepSelectedId) {
            this.clearEntries();
            TipListEntry toSelect = null;
            for (TipDefinition tip : tips) {
                TipListEntry entry = new TipListEntry(tip);
                this.addEntry(entry);
                if (keepSelectedId != null && tip.id().equals(keepSelectedId)) {
                    toSelect = entry;
                }
            }
            if (toSelect != null) {
                this.setSelected(toSelect);
            } else if (!this.children().isEmpty()) {
                TipListEntry first = this.children().get(0);
                this.setSelected(first);
                TipBrowserScreen.this.selectedTipId = first.tip.id();
            } else {
                this.setSelected(null);
                TipBrowserScreen.this.selectedTipId = null;
            }
            this.setScrollAmount(Math.min(this.getScrollAmount(), this.getMaxScroll()));
        }

        void selectById(TipId id) {
            if (id == null) {
                this.setSelected(null);
                return;
            }
            for (TipListEntry entry : this.children()) {
                if (entry.tip.id().equals(id)) {
                    this.setSelected(entry);
                    return;
                }
            }
        }

        @Override
        public int getRowWidth() {
            return Math.max(80, this.width - 14);
        }

        @Override
        protected int getScrollbarPosition() {
            return this.getX() + this.width - 6;
        }
    }

    private final class TipListEntry extends ObjectSelectionList.Entry<TipListEntry> {
        final TipDefinition tip;

        TipListEntry(TipDefinition tip) {
            this.tip = tip;
        }

        @Override
        public void render(
                GuiGraphics graphics,
                int index,
                int top,
                int left,
                int width,
                int height,
                int mouseX,
                int mouseY,
                boolean hovered,
                float partialTick
        ) {
            TipsRebornConfig config = TipsRebornConfig.get();
            TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(this.tip);
            boolean muted = config.isMuted(this.tip.id());
            boolean matches = TipManager.INSTANCE.matchesConditions(this.tip, TipBrowserScreen.this.liveContext);

            int accent = resolved.accentColor();
            graphics.fill(left, top + 2, left + 2, top + height - 2, (0xFF << 24) | accent);

            // Status pill on top-right
            Component statusLabel;
            int statusColor;
            if (muted) {
                statusLabel = Component.translatable("gui.tips_reborn.browser.status.muted");
                statusColor = 0xD65A5A;
            } else if (matches) {
                statusLabel = Component.translatable("gui.tips_reborn.browser.status.matches");
                statusColor = 0x5AB87A;
            } else {
                statusLabel = Component.translatable("gui.tips_reborn.browser.status.filtered");
                statusColor = 0xC9974E;
            }

            int statusW = TipBrowserScreen.this.font.width(statusLabel);
            int statusX = left + width - statusW - 4;
            graphics.drawString(TipBrowserScreen.this.font, statusLabel, statusX, top + 3, 0xFF000000 | statusColor, false);

            int titleMaxW = Math.max(30, statusX - (left + 6) - 4);
            String titleStr = TipBrowserScreen.this.font.plainSubstrByWidth(
                    resolved.title().getString() + " - " + this.tip.id().path(),
                    titleMaxW
            );
            graphics.drawString(
                    TipBrowserScreen.this.font,
                    titleStr,
                    left + 6,
                    top + 3,
                    muted ? 0x8F95A3 : 0xF0F2F7,
                    false
            );

            int snippetMaxW = Math.max(30, width - 10);
            String snippet = TipBrowserScreen.this.font.plainSubstrByWidth(resolved.body().getString(), snippetMaxW);
            graphics.drawString(
                    TipBrowserScreen.this.font,
                    snippet,
                    left + 6,
                    top + 16,
                    muted ? 0x697080 : 0xAAB2C2,
                    false
            );
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == 0) {
                TipBrowserScreen.this.selectTip(this.tip);
                return true;
            }
            return false;
        }

        @Override
        public Component getNarration() {
            return Component.literal(this.tip.id().toString());
        }
    }
}
