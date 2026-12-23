package com.euphony.tips_reborn.client.screen;

import com.euphony.tips_reborn.client.TipCardRenderer;
import com.euphony.tips_reborn.client.TipComponentResolver;
import com.euphony.tips_reborn.client.TipManager;
import com.euphony.tips_reborn.client.VanillaScreenRegistry;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceDescriptor;
import com.euphony.tips_reborn.service.TipBagScheduler;
import com.euphony.tips_reborn.service.TipCategoryRegistry;
import com.euphony.tips_reborn.service.TipLayoutCalculator;
import com.euphony.tips_reborn.service.TipLayoutCalculator.LayoutResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Pure vanilla two-pane screen for searching, filtering, previewing, inspecting live
 * {@link com.euphony.tips_reborn.model.DisplayConditionSet} status, and muting tips
 * or sources.
 */
public final class TipBrowserScreen extends Screen {
    private static final int TOP_BAR_HEIGHT = 54;
    private static final int BOTTOM_BAR_HEIGHT = 34;
    private static final int PADDING = 10;
    private static final int METADATA_RESERVE_HEIGHT = 64;
    private static final int STATUS_ICON_SIZE = 9;

    // Semantic UI palette
    private static final int COLOR_LABEL = 0xFF8A93A6;
    private static final int COLOR_SLASH = 0xFF64748B;
    private static final int COLOR_SOURCE_BUILT_IN = 0xFFF0C674;
    private static final int COLOR_SOURCE_LOCAL = 0xFF6EC6FF;
    private static final int COLOR_SOURCE_LOCAL_SUB = 0xFFC8E9FF;
    private static final int COLOR_SOURCE_PACK = 0xFFC594F5;
    private static final int COLOR_SOURCE_PACK_SUB = 0xFFE9D5FF;
    private static final int COLOR_DURATION_DYNAMIC = 0xFF7CE0B8;
    private static final int COLOR_DURATION_FIXED = 0xFFF2B866;
    private static final int COLOR_ID_VALUE = 0xFFB4BCD0;

    private static final int COLOR_STATUS_MUTED = 0xFFE05A5A;
    private static final int COLOR_STATUS_MUTED_BG = 0x663B161C;
    private static final int COLOR_STATUS_MATCHES = 0xFF5AB87A;
    private static final int COLOR_STATUS_MATCHES_BG = 0x66142E1E;
    private static final int COLOR_STATUS_FILTERED = 0xFFE6B84D;
    private static final int COLOR_STATUS_FILTERED_BG = 0x66332712;

    private enum TipStatus {
        MUTED,
        MATCHES,
        FILTERED
    }

    private record ColoredSegment(String text, int color) {
    }

    private final Screen contextScreen;
    private final Supplier<Screen> onCloseScreenSupplier;

    private ConditionContext liveContext = ConditionContext.EMPTY;
    private String searchQuery = "";
    private List<TipSourceDescriptor> availableSources = List.of();
    private List<TipId> availableCategories = List.of();
    private int sourceIndex = -1;   // -1 = all
    private int categoryIndex = -1; // -1 = all

    private List<TipDefinition> filteredTips = List.of();
    private TipId selectedTipId;

    private EditBox searchBox;
    private Button sourceButton;
    private Button categoryButton;
    private TipListWidget tipList;
    private Button muteTipButton;
    private Button muteSourceButton;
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

    // Cached right-pane preview state (invalidated on selection, width, config, or reload changes)
    private TipId cachedPreviewTipId;
    private int cachedPreviewInnerW = -1;
    private int cachedPreviewCursorY = -1;
    private int cachedPreviewMetaLimitY = -1;
    private long cachedPreviewConfigVersion = -1L;
    private long cachedPreviewReloadVersion = -1L;
    private TipStatus cachedPreviewStatus = TipStatus.MATCHES;
    private String cachedPreviewHeaderTitle = "";
    private String cachedPreviewIdLabel = "";
    private boolean cachedPreviewInlineIdValue = true;
    private int cachedPreviewIdValueX;
    private List<FormattedCharSequence> cachedPreviewIdLines = List.of();
    private String cachedPreviewDurationStr = "";
    private int cachedPreviewDurationColor = COLOR_DURATION_DYNAMIC;
    private List<ColoredSegment> cachedPreviewSourceSegments = List.of();
    private List<ColoredSegment> cachedPreviewDurationSegments = List.of();
    private String cachedPreviewCategoryLabel = "";
    private String cachedPreviewCategoryName = "";
    private int cachedPreviewCategoryColor;
    private int cachedPreviewAccentColor;

    private Component pendingTooltip;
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
        int filterBtnWidth = Math.min(135, Math.max(84, (usableWidth - 110) / 3));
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

        int srcBtnX = PADDING + searchWidth + buttonGap;
        this.sourceButton = this.addRenderableWidget(Button.builder(
                        getSourceButtonLabel(),
                        btn -> {
                            cycleSource();
                            btn.setMessage(getSourceButtonLabel());
                            refreshFilteredTips();
                        }
                )
                .bounds(srcBtnX, filterY, filterBtnWidth, 20)
                .build());

        int catBtnX = srcBtnX + filterBtnWidth + buttonGap;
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

        // Right pane 2-button action row: Mute Tip | Mute Source
        int actionY = this.contentBottom - 26;
        int actionAreaWidth = Math.max(90, this.rightPaneWidth - 16);
        int actionGap = 6;
        int btnW = Math.max(40, (actionAreaWidth - actionGap) / 2);
        int rightBtnW = Math.max(40, actionAreaWidth - btnW - actionGap);

        int btn1X = this.rightPaneX + 8;
        int btn2X = btn1X + btnW + actionGap;

        this.muteTipButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.browser.mute_tip"),
                        btn -> toggleMuteSelectedTip()
                )
                .bounds(btn1X, actionY, btnW, 20)
                .build());

        this.muteSourceButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.browser.mute_source"),
                        btn -> toggleMuteSelectedSource()
                )
                .bounds(btn2X, actionY, rightBtnW, 20)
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
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        // Draw right-pane panel and border during background pass so action buttons render cleanly on top
        renderRightPaneBackground(graphics);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        this.pendingTooltip = null;
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        // Header title & count
        graphics.text(this.font, this.title, PADDING, 10, 0xFFFFFFFF, true);
        int totalTips = TipManager.INSTANCE.getAllTips().size();
        Component countLabel = Component.translatable("gui.tips_reborn.browser.count", this.filteredTips.size(), totalTips);
        int countWidth = this.font.width(countLabel);
        graphics.text(this.font, countLabel, this.width - PADDING - countWidth, 10, 0xFFB8C0D0, true);

        // Empty state over list if no results
        if (this.filteredTips.isEmpty()) {
            Component emptyText = Component.translatable("gui.tips_reborn.browser.empty");
            graphics.centeredText(
                    this.font,
                    emptyText,
                    PADDING + this.listWidth / 2,
                    this.contentTop + Math.max(16, (this.contentBottom - this.contentTop) / 2 - 4),
                    0xFFA0A8B8
            );
        }

        // Right detail / preview pane contents (panel backdrop already drawn in extractBackground)
        renderRightPaneContent(graphics, mouseX, mouseY);

        // Optional reload feedback in bottom bar
        if (this.statusFeedback != null && Util.getMillis() < this.statusFeedbackUntilMs) {
            graphics.centeredText(this.font, this.statusFeedback, this.width / 2, this.height - 20, 0xFF7EE081);
        }

        // Render hovered status icon tooltip on top of everything
        if (this.pendingTooltip != null) {
            graphics.setTooltipForNextFrame(this.font, this.pendingTooltip, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0
                && this.previewLayout != null
                && event.y() < this.previewClipBottom
                && this.previewLayout.isPointInsideCard(event.x(), event.y())) {
            Style clicked = TipCardRenderer.findClickedStyle(
                    this.font,
                    this.previewLayout,
                    this.previewTitleLines,
                    this.previewBodyLines,
                    event.x(),
                    event.y()
            );
            if (TipCardRenderer.handleComponentClickedSafely(this, clicked)) {
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.onCloseScreenSupplier.get());
        }
    }

    private void renderRightPaneBackground(GuiGraphicsExtractor graphics) {
        int paneX = this.rightPaneX;
        int paneY = this.contentTop;
        int paneW = this.rightPaneWidth;
        int paneH = Math.max(40, this.contentBottom - this.contentTop);
        if (paneW <= 0 || paneH <= 0) {
            return;
        }
        graphics.fill(paneX, paneY, paneX + paneW, paneY + paneH, 0xAA10131A);
        graphics.outline(paneX, paneY, paneW, paneH, 0xFF333A4A);
    }

    private void renderRightPaneContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int paneX = this.rightPaneX;
        int paneY = this.contentTop;
        int paneW = this.rightPaneWidth;
        int paneH = Math.max(40, this.contentBottom - this.contentTop);

        TipDefinition selected = getSelectedTip();
        if (selected == null) {
            invalidatePreviewCache();
            this.previewLayout = null;
            this.previewClipBottom = paneY;
            this.previewTitleLines = List.of();
            this.previewBodyLines = List.of();
            Component empty = Component.translatable("gui.tips_reborn.browser.empty");
            graphics.centeredText(this.font, empty, paneX + paneW / 2, paneY + paneH / 2 - 4, 0xFF8F97A8);
            return;
        }

        TipsRebornConfig config = TipsRebornConfig.get();
        int innerX = paneX + 10;
        int innerW = Math.max(60, paneW - 20);
        int cursorY = paneY + 10;
        int metaLimitY = this.contentBottom - 30;
        ensurePreviewCached(selected, config, innerX, innerW, cursorY, metaLimitY);

        // Right-pane header: tip title + crisp right-aligned 9x9 status icon (with hover tooltip)
        TipStatus status = this.cachedPreviewStatus;
        int statusIconX = innerX + innerW - STATUS_ICON_SIZE;
        int statusIconY = cursorY;
        renderStatusIcon(graphics, statusIconX, statusIconY, status);
        if (isHoveringStatusIcon(mouseX, mouseY, statusIconX, statusIconY)) {
            this.pendingTooltip = getStatusTooltip(status);
        }

        graphics.text(
                this.font,
                this.cachedPreviewHeaderTitle,
                innerX,
                cursorY,
                0xFF000000 | (this.cachedPreviewAccentColor & 0xFFFFFF),
                true
        );
        cursorY += 14;

        int maxPreviewBottom = Math.max(cursorY + 20, this.previewClipBottom);

        graphics.enableScissor(innerX, cursorY, innerX + innerW, maxPreviewBottom);
        TipCardRenderer.renderCard(
                graphics,
                this.font,
                this.previewLayout,
                this.previewTitleLines,
                this.previewBodyLines,
                this.cachedPreviewAccentColor,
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

        // Multi-color metadata section
        // 1. Source
        if (cursorY + 9 <= metaLimitY) {
            drawColoredSegments(graphics, innerX, cursorY, innerW, this.cachedPreviewSourceSegments);
            cursorY += 12;
        }

        // 2. Category (with 5x5 color swatch + category accent color)
        if (cursorY + 9 <= metaLimitY) {
            int xCursor = innerX;
            int remaining = innerW;
            String drawnLabel = this.font.plainSubstrByWidth(this.cachedPreviewCategoryLabel, remaining);
            graphics.text(this.font, drawnLabel, xCursor, cursorY, COLOR_LABEL, false);
            int labelW = this.font.width(drawnLabel);
            xCursor += labelW;
            remaining -= labelW;

            if (remaining >= 10) {
                graphics.fill(xCursor, cursorY + 2, xCursor + 5, cursorY + 7, this.cachedPreviewCategoryColor);
                xCursor += 8;
                remaining -= 8;
                String drawnCat = this.font.plainSubstrByWidth(this.cachedPreviewCategoryName, remaining);
                graphics.text(this.font, drawnCat, xCursor, cursorY, this.cachedPreviewCategoryColor, false);
            }
            cursorY += 12;
        }

        // 3. Duration (mint green for dynamic/global, warm amber for tip fixed cycle_time override)
        if (cursorY + 9 <= metaLimitY) {
            drawColoredSegments(graphics, innerX, cursorY, innerW, this.cachedPreviewDurationSegments);
            cursorY += 12;
        }

        // 4. ID (wrapped cleanly so long IDs never clip past the right pane border)
        int idLineStep = this.font.lineHeight + 1;
        if (cursorY + this.font.lineHeight <= metaLimitY) {
            graphics.text(this.font, this.cachedPreviewIdLabel, innerX, cursorY, COLOR_LABEL, false);
            if (!this.cachedPreviewInlineIdValue) {
                cursorY += idLineStep;
            }
            for (FormattedCharSequence idLine : this.cachedPreviewIdLines) {
                if (cursorY + this.font.lineHeight > metaLimitY) {
                    break;
                }
                graphics.text(this.font, idLine, this.cachedPreviewIdValueX, cursorY, COLOR_ID_VALUE, false);
                cursorY += idLineStep;
            }
        }
    }

    private void ensurePreviewCached(
            TipDefinition selected,
            TipsRebornConfig config,
            int innerX,
            int innerW,
            int headerY,
            int metaLimitY
    ) {
        long cfgVersion = TipsRebornConfig.getVersion();
        long relVersion = TipManager.INSTANCE.getReloadVersion();
        if (this.previewLayout != null
                && selected.id().equals(this.cachedPreviewTipId)
                && innerW == this.cachedPreviewInnerW
                && headerY == this.cachedPreviewCursorY
                && metaLimitY == this.cachedPreviewMetaLimitY
                && cfgVersion == this.cachedPreviewConfigVersion
                && relVersion == this.cachedPreviewReloadVersion) {
            return;
        }

        TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(selected);
        int headerTitleMaxW = Math.max(30, innerW - STATUS_ICON_SIZE - 8);
        this.cachedPreviewStatus = computeStatus(selected, config);
        this.cachedPreviewAccentColor = resolved.accentColor();
        this.cachedPreviewHeaderTitle = this.font.plainSubstrByWidth(resolved.plainTitleText(), headerTitleMaxW);

        int cardTopY = headerY + 14;
        String idLabel = Component.translatable("gui.tips_reborn.browser.label.id").getString() + " ";
        int idLabelW = this.font.width(idLabel);
        boolean inlineIdValue = innerW - idLabelW >= 48;
        int idValueX = inlineIdValue ? innerX + idLabelW : innerX;
        int availableIdValueWidth = Math.max(24, inlineIdValue ? (innerW - idLabelW) : innerW);
        List<FormattedCharSequence> idLines = this.font.split(
                Component.literal(selected.id().toString()),
                availableIdValueWidth
        );
        int idLineStep = this.font.lineHeight + 1;
        int idLineCount = Math.max(1, idLines.size()) + (inlineIdValue ? 0 : 1);
        int dynamicMetaReserve = Math.max(
                METADATA_RESERVE_HEIGHT,
                10 + 12 * 3 + idLineCount * idLineStep + 4
        );

        int cardMaxTextW = Math.max(40, innerW - TipLayoutCalculator.CARD_PADDING_X * 2);
        List<FormattedCharSequence> titleLines = this.font.split(resolved.title(), cardMaxTextW);
        List<FormattedCharSequence> bodyLines = this.font.split(resolved.body(), cardMaxTextW);
        int titleH = titleLines.size() * this.font.lineHeight;
        int bodyH = bodyLines.size() * this.font.lineHeight;

        LayoutResult preview = TipLayoutCalculator.calculateAt(
                innerX,
                cardTopY,
                innerW,
                titleH,
                bodyH,
                config.showProgressBar
        );
        int maxPreviewBottom = Math.max(cardTopY + 20, metaLimitY - dynamicMetaReserve);

        this.previewLayout = preview;
        this.previewClipBottom = Math.min(preview.cardRect().bottom(), maxPreviewBottom);
        this.previewTitleLines = titleLines;
        this.previewBodyLines = bodyLines;

        this.cachedPreviewIdLabel = idLabel;
        this.cachedPreviewInlineIdValue = inlineIdValue;
        this.cachedPreviewIdValueX = idValueX;
        this.cachedPreviewIdLines = idLines;

        TipSourceDescriptor source = TipSourceDescriptor.of(selected);
        List<ColoredSegment> segments = new ArrayList<>(4);
        segments.add(new ColoredSegment(
                Component.translatable("gui.tips_reborn.browser.label.source").getString() + " ",
                COLOR_LABEL
        ));
        String parentLabel = Component.translatable(source.parentTranslationKey()).getString();
        switch (source.sourceType()) {
            case BUILT_IN -> segments.add(new ColoredSegment(parentLabel, COLOR_SOURCE_BUILT_IN));
            case LOCAL_FILE -> {
                segments.add(new ColoredSegment(parentLabel, COLOR_SOURCE_LOCAL));
                if (source.hasSubLabel()) {
                    segments.add(new ColoredSegment(" / ", COLOR_SLASH));
                    segments.add(new ColoredSegment(source.subLabel(), COLOR_SOURCE_LOCAL_SUB));
                }
            }
            case RESOURCE_PACK -> {
                segments.add(new ColoredSegment(parentLabel, COLOR_SOURCE_PACK));
                if (source.hasSubLabel()) {
                    segments.add(new ColoredSegment(" / ", COLOR_SLASH));
                    segments.add(new ColoredSegment(source.subLabel(), COLOR_SOURCE_PACK_SUB));
                }
            }
        }
        this.cachedPreviewSourceSegments = List.copyOf(segments);

        TipCategory category = TipCategoryRegistry.INSTANCE.resolve(selected.category());
        this.cachedPreviewCategoryColor = 0xFF000000 | category.accentColor();
        this.cachedPreviewCategoryLabel = Component.translatable("gui.tips_reborn.browser.label.category").getString() + " ";
        this.cachedPreviewCategoryName = TipComponentResolver.resolveCategoryName(selected.category()).getString();

        int durationMs = TipBagScheduler.computeDurationMs(selected, resolved.plainBodyText(), config);
        this.cachedPreviewDurationStr = String.format(Locale.ROOT, "%.1fs", durationMs / 1000.0f);
        this.cachedPreviewDurationColor = selected.cycleTimeMs() != null ? COLOR_DURATION_FIXED : COLOR_DURATION_DYNAMIC;
        this.cachedPreviewDurationSegments = List.of(
                new ColoredSegment(
                        Component.translatable("gui.tips_reborn.browser.label.duration").getString() + " ",
                        COLOR_LABEL
                ),
                new ColoredSegment(this.cachedPreviewDurationStr, this.cachedPreviewDurationColor)
        );

        this.cachedPreviewTipId = selected.id();
        this.cachedPreviewInnerW = innerW;
        this.cachedPreviewCursorY = headerY;
        this.cachedPreviewMetaLimitY = metaLimitY;
        this.cachedPreviewConfigVersion = cfgVersion;
        this.cachedPreviewReloadVersion = relVersion;
    }

    private void invalidatePreviewCache() {
        this.cachedPreviewTipId = null;
        this.cachedPreviewInnerW = -1;
    }

    private void drawColoredSegments(GuiGraphicsExtractor graphics, int x, int y, int maxWidth, List<ColoredSegment> segments) {
        int cursorX = x;
        int remaining = maxWidth;
        for (ColoredSegment seg : segments) {
            if (remaining <= 0) {
                break;
            }
            String text = seg.text();
            if (text == null || text.isEmpty()) {
                continue;
            }
            String clipped = this.font.plainSubstrByWidth(text, remaining);
            if (clipped.isEmpty()) {
                break;
            }
            graphics.text(this.font, clipped, cursorX, y, seg.color(), false);
            int w = this.font.width(clipped);
            cursorX += w;
            remaining -= w;
            if (clipped.length() < text.length()) {
                break;
            }
        }
    }

    private TipStatus computeStatus(TipDefinition tip, TipsRebornConfig config) {
        if (config.isMuted(tip)) {
            return TipStatus.MUTED;
        }
        if (TipManager.INSTANCE.matchesConditions(tip, this.liveContext)) {
            return TipStatus.MATCHES;
        }
        return TipStatus.FILTERED;
    }

    private static Component getStatusTooltip(TipStatus status) {
        return switch (status) {
            case MUTED -> Component.translatable("gui.tips_reborn.browser.status.muted");
            case MATCHES -> Component.translatable("gui.tips_reborn.browser.status.matches");
            case FILTERED -> Component.translatable("gui.tips_reborn.browser.status.filtered");
        };
    }

    private static boolean isHoveringStatusIcon(int mouseX, int mouseY, int iconX, int iconY) {
        return mouseX >= iconX - 1 && mouseX < iconX + STATUS_ICON_SIZE + 1
                && mouseY >= iconY - 1 && mouseY < iconY + STATUS_ICON_SIZE + 1;
    }

    /**
     * Renders a crisp 9x9 font-independent pixel status badge using {@link GuiGraphicsExtractor#fill}.
     */
    private static void renderStatusIcon(GuiGraphicsExtractor graphics, int x, int y, TipStatus status) {
        int bgColor = switch (status) {
            case MUTED -> COLOR_STATUS_MUTED_BG;
            case MATCHES -> COLOR_STATUS_MATCHES_BG;
            case FILTERED -> COLOR_STATUS_FILTERED_BG;
        };
        // Rounded 9x9 subtle badge backdrop
        graphics.fill(x + 1, y, x + 8, y + 9, bgColor);
        graphics.fill(x, y + 1, x + 9, y + 8, bgColor);

        switch (status) {
            case MUTED -> {
                // Crisp 5x5 red X
                for (int d = 0; d < 5; d++) {
                    graphics.fill(x + 2 + d, y + 2 + d, x + 3 + d, y + 3 + d, COLOR_STATUS_MUTED);
                    graphics.fill(x + 6 - d, y + 2 + d, x + 7 - d, y + 3 + d, COLOR_STATUS_MUTED);
                }
            }
            case MATCHES -> {
                // Crisp green checkmark
                graphics.fill(x + 1, y + 4, x + 2, y + 6, COLOR_STATUS_MATCHES);
                graphics.fill(x + 2, y + 5, x + 3, y + 7, COLOR_STATUS_MATCHES);
                graphics.fill(x + 3, y + 6, x + 4, y + 7, COLOR_STATUS_MATCHES);
                graphics.fill(x + 4, y + 5, x + 5, y + 7, COLOR_STATUS_MATCHES);
                graphics.fill(x + 5, y + 4, x + 6, y + 6, COLOR_STATUS_MATCHES);
                graphics.fill(x + 6, y + 3, x + 7, y + 5, COLOR_STATUS_MATCHES);
                graphics.fill(x + 7, y + 2, x + 8, y + 4, COLOR_STATUS_MATCHES);
            }
            case FILTERED -> {
                // Crisp amber exclamation mark (!)
                graphics.fill(x + 4, y + 2, x + 5, y + 6, COLOR_STATUS_FILTERED);
                graphics.fill(x + 4, y + 7, x + 5, y + 8, COLOR_STATUS_FILTERED);
            }
        }
    }

    /**
     * Treats configuration, mod-list, and disabled-title screens as non-gameplay parent contexts
     * so built-in tips evaluate cleanly against live world/mod/biome/dimension/advancement state
     * instead of falsely failing screen target matching.
     */
    private static Screen resolveContextScreen(Screen screen) {
        if (VanillaScreenRegistry.isInternalOrConfigScreen(screen)) {
            return null;
        }
        if (screen instanceof TitleScreen && !TipsRebornConfig.get().showOnTitleScreen) {
            return null;
        }
        String className = screen.getClass().getName();
        if (className.startsWith("com.terraformersmc.modmenu.")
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
        Set<TipSourceDescriptor> sources = new LinkedHashSet<>();
        Set<TipId> categories = new LinkedHashSet<>();
        for (TipDefinition tip : TipManager.INSTANCE.getAllTips()) {
            sources.add(TipSourceDescriptor.of(tip));
            categories.add(TipsRebornConfig.effectiveCategoryId(tip.category()));
        }

        List<TipSourceDescriptor> sortedSources = new ArrayList<>(sources);
        sortedSources.sort(Comparator.naturalOrder());

        TipSourceDescriptor currentSource = (sourceIndex >= 0 && sourceIndex < availableSources.size())
                ? availableSources.get(sourceIndex)
                : null;
        TipId currentCat = (categoryIndex >= 0 && categoryIndex < availableCategories.size())
                ? availableCategories.get(categoryIndex)
                : null;

        this.availableSources = List.copyOf(sortedSources);
        this.availableCategories = List.copyOf(categories);
        this.sourceIndex = currentSource != null ? this.availableSources.indexOf(currentSource) : -1;
        this.categoryIndex = currentCat != null ? this.availableCategories.indexOf(currentCat) : -1;
    }

    private void cycleSource() {
        if (availableSources.isEmpty()) {
            sourceIndex = -1;
            return;
        }
        sourceIndex++;
        if (sourceIndex >= availableSources.size()) {
            sourceIndex = -1;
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

    private Component getSourceButtonLabel() {
        if (sourceIndex < 0 || sourceIndex >= availableSources.size()) {
            return Component.translatable("gui.tips_reborn.browser.all_sources");
        }
        TipSourceDescriptor desc = availableSources.get(sourceIndex);
        MutableComponent label = Component.translatable(desc.parentTranslationKey());
        if (desc.hasSubLabel()) {
            label.append(Component.literal(" / ").withStyle(style -> style.withColor(0x94A3B8)));
            label.append(Component.literal(desc.subLabel()));
        }
        return label;
    }

    private Component getCategoryButtonLabel() {
        if (categoryIndex < 0 || categoryIndex >= availableCategories.size()) {
            return Component.translatable("gui.tips_reborn.browser.all_categories");
        }
        return TipComponentResolver.resolveCategoryName(availableCategories.get(categoryIndex));
    }

    private void refreshFilteredTips() {
        String query = this.searchQuery == null ? "" : this.searchQuery.trim().toLowerCase(Locale.ROOT);
        TipSourceDescriptor sourceFilter = (sourceIndex >= 0 && sourceIndex < availableSources.size())
                ? availableSources.get(sourceIndex)
                : null;
        TipId catFilter = (categoryIndex >= 0 && categoryIndex < availableCategories.size())
                ? availableCategories.get(categoryIndex)
                : null;

        List<TipDefinition> matched = new ArrayList<>();
        for (TipDefinition tip : TipManager.INSTANCE.getAllTips()) {
            if (sourceFilter != null && !sourceFilter.equals(TipSourceDescriptor.of(tip))) {
                continue;
            }
            if (catFilter != null && !catFilter.equals(TipsRebornConfig.effectiveCategoryId(tip.category()))) {
                continue;
            }
            if (!query.isEmpty()) {
                TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(tip);
                String hayId = tip.id().toString().toLowerCase(Locale.ROOT);
                String hayTitle = resolved.plainTitleText().toLowerCase(Locale.ROOT);
                String hayBody = resolved.plainBodyText().toLowerCase(Locale.ROOT);
                String hayCat = TipComponentResolver.resolveCategoryName(tip.category())
                        .getString()
                        .toLowerCase(Locale.ROOT);
                if (!hayId.contains(query)
                        && !hayTitle.contains(query)
                        && !hayBody.contains(query)
                        && !hayCat.contains(query)) {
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
        TipsRebornConfig config = TipsRebornConfig.get();

        if (this.muteTipButton != null) {
            this.muteTipButton.active = hasSelection;
            if (hasSelection) {
                boolean tipMuted = config.isTipMuted(selected.id());
                this.muteTipButton.setMessage(Component.translatable(tipMuted
                        ? "gui.tips_reborn.browser.unmute_tip"
                        : "gui.tips_reborn.browser.mute_tip"));
            } else {
                this.muteTipButton.setMessage(Component.translatable("gui.tips_reborn.browser.mute_tip"));
            }
        }

        if (this.muteSourceButton != null) {
            this.muteSourceButton.active = hasSelection;
            if (hasSelection) {
                boolean srcMuted = config.isSourceMuted(selected.id().namespace());
                this.muteSourceButton.setMessage(Component.translatable(srcMuted
                        ? "gui.tips_reborn.browser.unmute_source"
                        : "gui.tips_reborn.browser.mute_source"));
            } else {
                this.muteSourceButton.setMessage(Component.translatable("gui.tips_reborn.browser.mute_source"));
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
        invalidatePreviewCache();
        if (this.tipList != null) {
            this.tipList.refreshStatuses();
        }
        updateActionButtons();
    }

    private void toggleMuteSelectedSource() {
        TipDefinition selected = getSelectedTip();
        if (selected == null) {
            return;
        }
        TipsRebornConfig.get().toggleMuteSource(selected.id().namespace());
        TipsRebornConfig.save();
        invalidatePreviewCache();
        if (this.tipList != null) {
            this.tipList.refreshStatuses();
        }
        updateActionButtons();
    }

    private void handleReload() {
        int count = TipManager.INSTANCE.reloadFromClient();
        this.liveContext = TipManager.INSTANCE.buildContext(this.minecraft, this.contextScreen);
        invalidatePreviewCache();
        rebuildFilterOptions();
        if (this.sourceButton != null) {
            this.sourceButton.setMessage(getSourceButtonLabel());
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
            TipsRebornConfig config = TipsRebornConfig.get();
            TipListEntry toSelect = null;
            for (TipDefinition tip : tips) {
                TipListEntry entry = new TipListEntry(tip, config);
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
            this.setScrollAmount(Math.min(this.scrollAmount(), this.maxScrollAmount()));
        }

        void refreshStatuses() {
            TipsRebornConfig config = TipsRebornConfig.get();
            for (TipListEntry entry : this.children()) {
                entry.refreshStatus(config);
            }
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
        protected int scrollBarX() {
            return this.getX() + this.width - 6;
        }
    }

    private final class TipListEntry extends ObjectSelectionList.Entry<TipListEntry> {
        final TipDefinition tip;
        private final int accentColor;
        private final String rawTitle;
        private final String rawBody;
        private TipStatus cachedStatus;
        private int cachedTitleMaxW = -1;
        private String cachedTitleSnippet = "";
        private int cachedBodyMaxW = -1;
        private String cachedBodySnippet = "";

        TipListEntry(TipDefinition tip, TipsRebornConfig config) {
            this.tip = tip;
            TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(tip);
            this.accentColor = resolved.accentColor();
            this.rawTitle = resolved.plainTitleText();
            this.rawBody = resolved.plainBodyText();
            this.cachedStatus = TipBrowserScreen.this.computeStatus(tip, config);
        }

        void refreshStatus(TipsRebornConfig config) {
            this.cachedStatus = TipBrowserScreen.this.computeStatus(this.tip, config);
        }

        @Override
        public void extractContent(
                GuiGraphicsExtractor graphics,
                int mouseX,
                int mouseY,
                boolean hovered,
                float partialTick
        ) {
            int left = this.getContentX();
            int top = this.getContentY();
            int width = this.getContentWidth();
            int height = this.getContentHeight();

            TipStatus status = this.cachedStatus;
            boolean muted = status == TipStatus.MUTED;

            // Left 2px category accent bar
            graphics.fill(left, top + 2, left + 2, top + height - 2, (0xFF << 24) | this.accentColor);

            // Right-aligned 9x9 crisp status icon (with hover tooltip inside list bounds)
            int statusX = left + width - STATUS_ICON_SIZE - 4;
            int statusY = top + 3;
            renderStatusIcon(graphics, statusX, statusY, status);

            boolean inListViewport = mouseY >= TipBrowserScreen.this.tipList.getY()
                    && mouseY < TipBrowserScreen.this.tipList.getBottom();
            if (inListViewport && isHoveringStatusIcon(mouseX, mouseY, statusX, statusY)) {
                TipBrowserScreen.this.pendingTooltip = getStatusTooltip(status);
            }

            // Line 1: tip title (cached per width)
            int titleMaxW = Math.max(30, statusX - (left + 6) - 6);
            if (titleMaxW != this.cachedTitleMaxW) {
                this.cachedTitleMaxW = titleMaxW;
                this.cachedTitleSnippet = TipBrowserScreen.this.font.plainSubstrByWidth(this.rawTitle, titleMaxW);
            }
            graphics.text(
                    TipBrowserScreen.this.font,
                    this.cachedTitleSnippet,
                    left + 6,
                    top + 3,
                    muted ? 0xFF8F95A3 : 0xFFF0F2F7,
                    false
            );

            // Line 2: body preview snippet (cached per width)
            int snippetMaxW = Math.max(30, width - 10);
            if (snippetMaxW != this.cachedBodyMaxW) {
                this.cachedBodyMaxW = snippetMaxW;
                this.cachedBodySnippet = TipBrowserScreen.this.font.plainSubstrByWidth(this.rawBody, snippetMaxW);
            }
            graphics.text(
                    TipBrowserScreen.this.font,
                    this.cachedBodySnippet,
                    left + 6,
                    top + 16,
                    muted ? 0xFF697080 : 0xFFAAB2C2,
                    false
            );
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() == 0) {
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
