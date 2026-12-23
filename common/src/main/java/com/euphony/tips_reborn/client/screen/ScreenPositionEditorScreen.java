package com.euphony.tips_reborn.client.screen;

import com.euphony.tips_reborn.client.ScreenLayoutSnapshotCache;
import com.euphony.tips_reborn.client.TipCardRenderer;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ScreenPositionOverride;
import com.euphony.tips_reborn.model.TipAnchor;
import com.euphony.tips_reborn.service.ScreenSnapshotStore.ScreenLayoutSnapshot;
import com.euphony.tips_reborn.service.ScreenSnapshotStore.WidgetBox;
import com.euphony.tips_reborn.service.TipLayoutCalculator;
import com.euphony.tips_reborn.service.TipLayoutCalculator.LayoutResult;
import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure vanilla interactive two-pane screen for configuring per-screen tip position overrides
 * with a live scaled layout preview, smooth card dragging, 9-point anchor snap dots, and
 * manual X/Y offset inputs.
 */
public final class ScreenPositionEditorScreen extends Screen {
    private static final int TOP_BAR_HEIGHT = 26;
    private static final int BOTTOM_BAR_HEIGHT = 32;
    private static final int PADDING = 10;
    private static final int CONTROLS_ROW_HEIGHT = 20;
    private static final int CUSTOM_ROW_HEIGHT = 20;
    private static final int STATUS_LINE_HEIGHT = 14;
    private static final int ANCHOR_DOT_HIT_RADIUS = 8;

    private static final int COLOR_PANEL_BG = 0xAA0F1218;
    private static final int COLOR_PANEL_BORDER = 0xFF343C4D;
    private static final int COLOR_CANVAS_BG = 0xDD0B0E14;
    private static final int COLOR_CANVAS_BORDER = 0xFF475269;
    private static final int COLOR_GRID_LINE = 0x33697691;
    private static final int COLOR_PANEL_BOX_FILL = 0x991E2533;
    private static final int COLOR_PANEL_BOX_BORDER = 0xFF56647D;
    private static final int COLOR_WIDGET_BOX_FILL = 0x99353C4B;
    private static final int COLOR_WIDGET_BOX_BORDER = 0xFF7B879E;
    private static final int COLOR_WIDGET_LABEL = 0xFFD8DFEB;
    private static final int COLOR_COLLIDE_AMBER = 0xFFE6B84D;
    private static final int COLOR_COLLIDE_RED = 0xFFE05A5A;
    private static final int COLOR_FIT_GREEN = 0xFF5AB87A;
    private static final int COLOR_ACCENT = 0xFFF0C674;
    private static final int COLOR_MUTED = 0xFF8C96AA;
    private static final int COLOR_BADGE_GLOBAL_BG = 0x66272D3B;
    private static final int COLOR_BADGE_OVERRIDE_BG = 0xAA3A2E14;

    private record PresetScreen(String key, String translationKey) {
    }

    private static final List<PresetScreen> BUILT_IN_PRESETS = List.of(
            new PresetScreen("minecraft:loading", "gui.tips_reborn.screen_positions.preset.loading"),
            new PresetScreen("minecraft:pause", "gui.tips_reborn.screen_positions.preset.pause"),
            new PresetScreen("minecraft:death", "gui.tips_reborn.screen_positions.preset.death"),
            new PresetScreen("minecraft:sleeping", "gui.tips_reborn.screen_positions.preset.sleeping"),
            new PresetScreen("minecraft:title", "gui.tips_reborn.screen_positions.preset.title"),
            new PresetScreen("minecraft:container", "gui.tips_reborn.screen_positions.preset.container")
    );

    private static final Set<String> PRESET_KEY_SET;

    static {
        Set<String> keys = new LinkedHashSet<>();
        for (PresetScreen preset : BUILT_IN_PRESETS) {
            keys.add(preset.key());
        }
        PRESET_KEY_SET = Set.copyOf(keys);
    }

    private record ScreenItem(String key, Component label, boolean builtIn) {
    }

    private final Screen parent;
    private final Map<String, ScreenPositionOverride> workingOverrides = new LinkedHashMap<>();
    private final Set<String> sessionCustomKeys = new LinkedHashSet<>();
    private final Set<String> removedRecentKeys = new LinkedHashSet<>();

    private String selectedKey = BUILT_IN_PRESETS.get(0).key();
    private boolean syncingControls;
    private String lastValidOffsetX = "0";
    private String lastValidOffsetY = "0";

    private ScreenListWidget screenList;
    private EditBox customTargetBox;
    private Button addCustomButton;
    private Button removeCustomButton;

    private Button anchorButton;
    private EditBox offsetXBox;
    private EditBox offsetYBox;
    private Button useGlobalButton;

    private int leftPaneWidth;
    private int rightPaneX;
    private int rightPaneWidth;
    private int contentTop;
    private int contentBottom;

    private int rightHeaderY;
    private int canvasAvailX;
    private int canvasAvailY;
    private int canvasAvailW;
    private int canvasAvailH;
    private int statusLineY;
    private int controlsRowY;
    private int offsetXLabelX;
    private int offsetYLabelX;

    // Last-frame canvas geometry for hit-testing and dragging
    private int canvasX;
    private int canvasY;
    private int canvasW;
    private int canvasH;
    private int virtualScreenW = 480;
    private int virtualScreenH = 270;
    private float canvasScale = 1.0f;

    private int miniCardX;
    private int miniCardY;
    private int miniCardW;
    private int miniCardH;
    private int activeVirtualCardW = 140;
    private int activeVirtualCardH = 44;

    private boolean draggingCard;
    private double dragGrabOffsetX;
    private double dragGrabOffsetY;

    // Cached sample wrapped lines & snapshot obstacle rects (zero per-frame re-wrapping/allocation)
    private int cachedSampleVirtualW = -1;
    private float cachedSampleMaxWidthPct = -1.0f;
    private float cachedSampleCardScale = -1.0f;
    private float cachedSampleTextScale = -1.0f;
    private boolean cachedSampleShowHover;
    private boolean cachedSampleShowBrowser;
    private List<FormattedCharSequence> cachedSampleTitleLines = List.of();
    private List<FormattedCharSequence> cachedSampleBodyLines = List.of();
    private int cachedSampleTitleW;
    private int cachedSampleTitleH;
    private int cachedSampleBodyW;
    private int cachedSampleBodyH;

    private ScreenLayoutSnapshot cachedObstacleSnapshot;
    private List<Rect> cachedObstacleRects = List.of();

    public ScreenPositionEditorScreen(Screen parent) {
        super(Component.translatable("gui.tips_reborn.screen_positions.title"));
        this.parent = parent;
        TipsRebornConfig config = TipsRebornConfig.get();
        if (config.screenPositions != null) {
            for (Map.Entry<String, ScreenPositionOverride> entry : config.screenPositions.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null) {
                    putWorkingOverride(entry.getKey(), entry.getValue());
                }
            }
        }
    }

    @Override
    protected void init() {
        this.contentTop = TOP_BAR_HEIGHT;
        this.contentBottom = this.height - BOTTOM_BAR_HEIGHT;
        int usableWidth = Math.max(260, this.width - PADDING * 2);
        this.leftPaneWidth = Math.max(132, Math.min(220, Math.round(usableWidth * 0.36f)));
        this.rightPaneX = PADDING + this.leftPaneWidth + PADDING;
        this.rightPaneWidth = Math.max(150, this.width - this.rightPaneX - PADDING);

        // Left pane scrollable list + bottom custom target row
        int customRowY = this.contentBottom - CUSTOM_ROW_HEIGHT;
        int listHeight = Math.max(40, customRowY - 4 - this.contentTop);
        this.screenList = new ScreenListWidget(this.minecraft, this.leftPaneWidth, listHeight, this.contentTop, 24);
        this.screenList.setX(PADDING);
        this.addRenderableWidget(this.screenList);

        int btnSize = 20;
        int smallGap = 3;
        int customBoxWidth = Math.max(40, this.leftPaneWidth - btnSize * 2 - smallGap * 2);
        this.customTargetBox = new EditBox(
                this.font,
                PADDING,
                customRowY,
                customBoxWidth,
                CUSTOM_ROW_HEIGHT,
                Component.translatable("gui.tips_reborn.screen_positions.custom_hint")
        );
        this.customTargetBox.setMaxLength(160);
        this.customTargetBox.setHint(Component.translatable("gui.tips_reborn.screen_positions.custom_hint"));
        this.addRenderableWidget(this.customTargetBox);

        int addBtnX = PADDING + customBoxWidth + smallGap;
        this.addCustomButton = this.addRenderableWidget(Button.builder(
                        Component.literal("+"),
                        btn -> addCustomTarget()
                )
                .bounds(addBtnX, customRowY, btnSize, CUSTOM_ROW_HEIGHT)
                .build());

        int removeBtnX = addBtnX + btnSize + smallGap;
        this.removeCustomButton = this.addRenderableWidget(Button.builder(
                        Component.literal("-"),
                        btn -> removeSelectedCustomTarget()
                )
                .bounds(removeBtnX, customRowY, btnSize, CUSTOM_ROW_HEIGHT)
                .build());

        // Right pane vertical layout: header -> canvas -> status -> manual controls row
        int innerX = this.rightPaneX + 8;
        int innerW = Math.max(120, this.rightPaneWidth - 16);
        this.rightHeaderY = this.contentTop + 6;
        this.controlsRowY = this.contentBottom - CONTROLS_ROW_HEIGHT - 6;
        this.statusLineY = this.controlsRowY - STATUS_LINE_HEIGHT - 3;

        this.canvasAvailX = innerX;
        this.canvasAvailY = this.rightHeaderY + 13;
        this.canvasAvailW = innerW;
        this.canvasAvailH = Math.max(48, this.statusLineY - 4 - this.canvasAvailY);

        // Manual precision controls row: [Anchor]  X:[box]  Y:[box]  [Use Global]
        int gap = 4;
        int xyLabelW = Math.max(this.font.width("X:"), this.font.width("Y:")) + 2;
        int numBoxW = Math.min(44, Math.max(30, innerW / 7));
        int resetW = Math.min(82, Math.max(54, this.font.width(Component.translatable("gui.tips_reborn.screen_positions.reset")) + 12));
        int remainingForAnchor = innerW - resetW - (xyLabelW + numBoxW) * 2 - gap * 4;
        int anchorW = Math.max(56, remainingForAnchor);
        if (remainingForAnchor < 56) {
            int deficit = 56 - remainingForAnchor;
            resetW = Math.max(44, resetW - deficit / 2);
            numBoxW = Math.max(26, numBoxW - (deficit - deficit / 2) / 2);
            anchorW = Math.max(48, innerW - resetW - (xyLabelW + numBoxW) * 2 - gap * 4);
        }

        int cursorX = innerX;
        this.anchorButton = this.addRenderableWidget(Button.builder(
                        Component.empty(),
                        btn -> cycleSelectedAnchor()
                )
                .bounds(cursorX, this.controlsRowY, anchorW, CONTROLS_ROW_HEIGHT)
                .build());
        cursorX += anchorW + gap;

        this.offsetXLabelX = cursorX;
        cursorX += xyLabelW;
        this.offsetXBox = new EditBox(this.font, cursorX, this.controlsRowY, numBoxW, CONTROLS_ROW_HEIGHT, Component.literal("X"));
        this.offsetXBox.setMaxLength(5);
        this.offsetXBox.setResponder(this::onOffsetXEdited);
        this.addRenderableWidget(this.offsetXBox);
        cursorX += numBoxW + gap;

        this.offsetYLabelX = cursorX;
        cursorX += xyLabelW;
        this.offsetYBox = new EditBox(this.font, cursorX, this.controlsRowY, numBoxW, CONTROLS_ROW_HEIGHT, Component.literal("Y"));
        this.offsetYBox.setMaxLength(5);
        this.offsetYBox.setResponder(this::onOffsetYEdited);
        this.addRenderableWidget(this.offsetYBox);
        cursorX += numBoxW + gap;

        int finalResetW = Math.max(40, innerX + innerW - cursorX);
        this.useGlobalButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("gui.tips_reborn.screen_positions.reset"),
                        btn -> clearSelectedOverride()
                )
                .bounds(cursorX, this.controlsRowY, finalResetW, CONTROLS_ROW_HEIGHT)
                .build());

        // Bottom bar: Cancel | Save
        int bottomY = this.height - 25;
        int bottomBtnW = 100;
        int bottomGap = 8;
        int totalBottomW = bottomBtnW * 2 + bottomGap;
        int bottomStartX = (this.width - totalBottomW) / 2;

        this.addRenderableWidget(Button.builder(
                        CommonComponents.GUI_CANCEL,
                        btn -> this.onClose()
                )
                .bounds(bottomStartX, bottomY, bottomBtnW, 20)
                .build());

        this.addRenderableWidget(Button.builder(
                        CommonComponents.GUI_DONE,
                        btn -> saveAndClose()
                )
                .bounds(bottomStartX + bottomBtnW + bottomGap, bottomY, bottomBtnW, 20)
                .build());

        rebuildScreenList();
        syncControlsFromSelection(true);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        // Right pane backdrop drawn in background pass so interactive widgets render cleanly on top
        graphics.fill(this.rightPaneX, this.contentTop, this.rightPaneX + this.rightPaneWidth, this.contentBottom, COLOR_PANEL_BG);
        graphics.outline(this.rightPaneX, this.contentTop, this.rightPaneWidth, this.contentBottom - this.contentTop, COLOR_PANEL_BORDER);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        graphics.centeredText(this.font, this.title, this.width / 2, 9, 0xFFFFFFFF);

        renderRightPane(graphics, mouseX, mouseY);

        // X: and Y: labels next to offset EditBoxes
        int labelY = this.controlsRowY + (CONTROLS_ROW_HEIGHT - this.font.lineHeight) / 2;
        graphics.text(this.font, "X:", this.offsetXLabelX, labelY, 0xFFB8C0D0, false);
        graphics.text(this.font, "Y:", this.offsetYLabelX, labelY, 0xFFB8C0D0, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && isPointInsideMiniCard(event.x(), event.y())) {
            this.setFocused(null);
            this.draggingCard = true;
            this.dragGrabOffsetX = event.x() - this.miniCardX;
            this.dragGrabOffsetY = event.y() - this.miniCardY;
            return true;
        }

        if (event.button() == 0 && isPointInsideCanvas(event.x(), event.y())) {
            TipAnchor snapped = hitTestAnchorDot(event.x(), event.y());
            if (snapped != null) {
                this.setFocused(null);
                snapToAnchor(snapped);
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.draggingCard && event.button() == 0) {
            updatePositionFromDrag(event.x(), event.y());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0 && this.draggingCard) {
            this.draggingCard = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if ((keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)
                && this.customTargetBox != null
                && this.customTargetBox.isFocused()) {
            addCustomTarget();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    private void renderRightPane(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        TipsRebornConfig config = TipsRebornConfig.get();
        Optional<ScreenLayoutSnapshot> snapshotOpt = ScreenLayoutSnapshotCache.INSTANCE.getOrProbeSnapshot(
                this.selectedKey,
                this.minecraft
        );

        // Header row: Selected screen name + layout badge
        Component layoutBadge = snapshotOpt.isPresent()
                ? Component.translatable("gui.tips_reborn.screen_positions.layout.real")
                : Component.translatable("gui.tips_reborn.screen_positions.layout.unvisited");
        int layoutBadgeColor = snapshotOpt.isPresent() ? 0xFF7CE0B8 : 0xFFE6B84D;
        int badgeW = this.font.width(layoutBadge);
        int headerRight = this.rightPaneX + this.rightPaneWidth - 8;
        int maxTitleW = Math.max(40, (headerRight - badgeW - 8) - this.canvasAvailX);
        String headerName = this.font.plainSubstrByWidth(getDisplayLabel(this.selectedKey).getString(), maxTitleW);
        graphics.text(this.font, headerName, this.canvasAvailX, this.rightHeaderY, 0xFFF2F5FA, true);
        graphics.text(this.font, layoutBadge, headerRight - badgeW, this.rightHeaderY, layoutBadgeColor, false);

        // Compute virtual dimensions & centered aspect-preserving canvas rect
        int fallbackW = (this.minecraft != null && this.minecraft.getWindow() != null)
                ? Math.max(1, this.minecraft.getWindow().getGuiScaledWidth())
                : Math.max(1, this.width);
        int fallbackH = (this.minecraft != null && this.minecraft.getWindow() != null)
                ? Math.max(1, this.minecraft.getWindow().getGuiScaledHeight())
                : Math.max(1, this.height);

        this.virtualScreenW = snapshotOpt.map(ScreenLayoutSnapshot::screenWidth).orElse(fallbackW);
        this.virtualScreenH = snapshotOpt.map(ScreenLayoutSnapshot::screenHeight).orElse(fallbackH);

        double scaleD = Math.min(
                this.canvasAvailW / (double) this.virtualScreenW,
                this.canvasAvailH / (double) this.virtualScreenH
        );
        this.canvasScale = (float) Math.max(0.05, scaleD);
        this.canvasW = Math.max(24, (int) Math.round(this.virtualScreenW * this.canvasScale));
        this.canvasH = Math.max(24, (int) Math.round(this.virtualScreenH * this.canvasScale));
        this.canvasX = this.canvasAvailX + (this.canvasAvailW - this.canvasW) / 2;
        this.canvasY = this.canvasAvailY + (this.canvasAvailH - this.canvasH) / 2;

        // Canvas background + 3x3 anchor thirds grid
        graphics.fill(this.canvasX, this.canvasY, this.canvasX + this.canvasW, this.canvasY + this.canvasH, COLOR_CANVAS_BG);
        int thirdX1 = this.canvasX + this.canvasW / 3;
        int thirdX2 = this.canvasX + (this.canvasW * 2) / 3;
        int thirdY1 = this.canvasY + this.canvasH / 3;
        int thirdY2 = this.canvasY + (this.canvasH * 2) / 3;
        graphics.fill(thirdX1, this.canvasY + 1, thirdX1 + 1, this.canvasY + this.canvasH - 1, COLOR_GRID_LINE);
        graphics.fill(thirdX2, this.canvasY + 1, thirdX2 + 1, this.canvasY + this.canvasH - 1, COLOR_GRID_LINE);
        graphics.fill(this.canvasX + 1, thirdY1, this.canvasX + this.canvasW - 1, thirdY1 + 1, COLOR_GRID_LINE);
        graphics.fill(this.canvasX + 1, thirdY2, this.canvasX + this.canvasW - 1, thirdY2 + 1, COLOR_GRID_LINE);

        // Compute realistic sample tip layout at effective override (reusing cached wrapped lines & obstacles)
        ScreenPositionOverride effective = getEffectivePosition(this.selectedKey);
        float cardScale = TipLayoutCalculator.sanitizeScale(config.cardScale);
        float textScale = TipLayoutCalculator.sanitizeScale(config.textScale);
        ensureSampleWrappedCached(
                this.virtualScreenW,
                config.maxWidthPercent,
                cardScale,
                textScale,
                config.showHoverControls,
                config.showBrowserButton
        );

        ScreenLayoutSnapshot snapshot = snapshotOpt.orElse(null);
        List<WidgetBox> widgets = snapshot != null ? snapshot.widgets() : List.of();
        List<Rect> obstacleRects = getCachedObstacleRects(snapshot, widgets);

        LayoutResult preferredLayout = TipLayoutCalculator.calculate(
                this.virtualScreenW,
                this.virtualScreenH,
                effective.anchor(),
                effective.offsetX(),
                effective.offsetY(),
                config.maxWidthPercent,
                cardScale,
                textScale,
                this.cachedSampleTitleW,
                this.cachedSampleTitleH,
                this.cachedSampleBodyW,
                this.cachedSampleBodyH,
                config.showProgressBar,
                config.showHoverControls,
                config.showBrowserButton
        );

        Optional<LayoutResult> avoidedOpt = config.avoidScreenWidgets
                ? TipLayoutCalculator.calculateAvoidingObstacles(
                this.virtualScreenW,
                this.virtualScreenH,
                effective.anchor(),
                effective.offsetX(),
                effective.offsetY(),
                config.maxWidthPercent,
                cardScale,
                textScale,
                this.cachedSampleTitleW,
                this.cachedSampleTitleH,
                this.cachedSampleBodyW,
                this.cachedSampleBodyH,
                config.showProgressBar,
                config.showHoverControls,
                config.showBrowserButton,
                config.minAvoidanceScale,
                obstacleRects
        )
                : Optional.of(preferredLayout);

        boolean hiddenByOverlap = avoidedOpt.isEmpty();
        LayoutResult displayLayout = avoidedOpt.orElse(preferredLayout);
        boolean shrunkByAvoidance = !hiddenByOverlap
                && displayLayout.renderScale() < preferredLayout.renderScale() - 1e-3f;

        // Track displayed card bounds for dragging so avoidance-shrunk cards never jump on first pixel
        Rect activeCard = displayLayout.cardRect();
        this.activeVirtualCardW = activeCard.width();
        this.activeVirtualCardH = activeCard.height();
        this.miniCardX = this.canvasX + Math.round(activeCard.x() * this.canvasScale);
        this.miniCardY = this.canvasY + Math.round(activeCard.y() * this.canvasScale);
        this.miniCardW = Math.max(12, Math.round(activeCard.width() * this.canvasScale));
        this.miniCardH = Math.max(8, Math.round(activeCard.height() * this.canvasScale));

        graphics.enableScissor(this.canvasX + 1, this.canvasY + 1, this.canvasX + this.canvasW - 1, this.canvasY + this.canvasH - 1);

        // Render generic captured/probed WidgetBoxes
        for (WidgetBox box : widgets) {
            Rect boxRect = box.toRect();
            boolean collidesPreferred = config.avoidScreenWidgets
                    && preferredLayout.cardRect().intersects(boxRect.expand(TipLayoutCalculator.OBSTACLE_CLEARANCE));
            renderWidgetBox(graphics, box, collidesPreferred, hiddenByOverlap, shrunkByAvoidance);
        }

        // Clean Tier-3 unvisited hint centered inside empty canvas
        if (snapshotOpt.isEmpty()) {
            Component hint = Component.translatable("gui.tips_reborn.screen_positions.layout.unvisited");
            List<FormattedCharSequence> hintLines = this.font.split(hint, Math.max(40, this.canvasW - 20));
            int totalH = hintLines.size() * (this.font.lineHeight + 1);
            int hy = this.canvasY + (this.canvasH - totalH) / 2;
            for (FormattedCharSequence line : hintLines) {
                int lw = this.font.width(line);
                graphics.text(this.font, line, this.canvasX + (this.canvasW - lw) / 2, hy, 0xFF7B8599, false);
                hy += this.font.lineHeight + 1;
            }
        }

        // Render 9 anchor snap dots
        renderAnchorDots(graphics, effective.anchor(), mouseX, mouseY);

        // Render scaled miniature Tip Card
        graphics.pose().pushMatrix();
        graphics.pose().translate(this.canvasX, this.canvasY);
        graphics.pose().scale(this.canvasScale, this.canvasScale);
        TipCardRenderer.renderCard(
                graphics,
                this.font,
                displayLayout,
                this.cachedSampleTitleLines,
                this.cachedSampleBodyLines,
                hiddenByOverlap ? 0xE05A5A : 0xF0C674,
                config.showBackgroundCard,
                config.showProgressBar,
                0.35f,
                0.0f,
                false,
                hiddenByOverlap ? 0.50f : 1.0f,
                -1000,
                -1000
        );
        graphics.pose().popMatrix();

        // Highlight card outline on hover/drag/overlap
        boolean hoveringCard = isPointInsideMiniCard(mouseX, mouseY);
        if (hiddenByOverlap) {
            graphics.fill(this.miniCardX, this.miniCardY, this.miniCardX + this.miniCardW, this.miniCardY + this.miniCardH, 0x44E05A5A);
            graphics.outline(this.miniCardX, this.miniCardY, this.miniCardW, this.miniCardH, COLOR_COLLIDE_RED);
        } else if (this.draggingCard || hoveringCard) {
            graphics.outline(
                    this.miniCardX - 1,
                    this.miniCardY - 1,
                    this.miniCardW + 2,
                    this.miniCardH + 2,
                    this.draggingCard ? 0xFFFFFFFF : COLOR_ACCENT
            );
        }

        graphics.disableScissor();

        // Crisp outer canvas frame
        graphics.outline(this.canvasX, this.canvasY, this.canvasW, this.canvasH, COLOR_CANVAS_BORDER);

        // Status line below canvas
        Component statusText;
        int statusColor;
        if (hiddenByOverlap) {
            statusText = Component.translatable("gui.tips_reborn.screen_positions.status.hidden");
            statusColor = COLOR_COLLIDE_RED;
        } else if (shrunkByAvoidance) {
            int pct = Math.round((displayLayout.renderScale() / preferredLayout.renderScale()) * 100.0f);
            statusText = Component.translatable("gui.tips_reborn.screen_positions.status.avoidance", pct);
            statusColor = COLOR_COLLIDE_AMBER;
        } else {
            statusText = Component.translatable("gui.tips_reborn.screen_positions.status.fits");
            statusColor = COLOR_FIT_GREEN;
        }
        graphics.text(this.font, statusText, this.canvasAvailX, this.statusLineY, statusColor, false);

        Component dragHint = Component.translatable("gui.tips_reborn.screen_positions.drag_hint");
        int statusW = this.font.width(statusText);
        int hintW = this.font.width(dragHint);
        if (statusW + hintW + 10 <= this.canvasAvailW) {
            graphics.text(
                    this.font,
                    dragHint,
                    this.canvasAvailX + this.canvasAvailW - hintW,
                    this.statusLineY,
                    COLOR_MUTED,
                    false
            );
        }
    }

    private void renderWidgetBox(
            GuiGraphicsExtractor graphics,
            WidgetBox box,
            boolean collidesPreferred,
            boolean hiddenByOverlap,
            boolean shrunkByAvoidance
    ) {
        int rx = this.canvasX + Math.round(box.x() * this.canvasScale);
        int ry = this.canvasY + Math.round(box.y() * this.canvasScale);
        int rw = Math.max(2, Math.round(box.width() * this.canvasScale));
        int rh = Math.max(2, Math.round(box.height() * this.canvasScale));

        int fill = box.panel() ? COLOR_PANEL_BOX_FILL : COLOR_WIDGET_BOX_FILL;
        int border = box.panel() ? COLOR_PANEL_BOX_BORDER : COLOR_WIDGET_BOX_BORDER;
        if (collidesPreferred) {
            if (hiddenByOverlap) {
                fill = 0x774A181E;
                border = COLOR_COLLIDE_RED;
            } else if (shrunkByAvoidance) {
                fill = 0x77473818;
                border = COLOR_COLLIDE_AMBER;
            }
        }

        graphics.fill(rx, ry, rx + rw, ry + rh, fill);
        graphics.outline(rx, ry, rw, rh, border);

        if (!box.panel() && box.label() != null && !box.label().isBlank() && rw >= 16 && rh >= 7) {
            float textScale = Math.min(1.0f, Math.max(0.45f, (rh - 2) / (float) this.font.lineHeight));
            int availTextW = Math.max(4, (int) Math.floor((rw - 4) / textScale));
            String clipped = this.font.plainSubstrByWidth(box.label(), availTextW);
            if (!clipped.isEmpty()) {
                int tw = this.font.width(clipped);
                float drawX = rx + (rw - tw * textScale) / 2.0f;
                float drawY = ry + (rh - this.font.lineHeight * textScale) / 2.0f;
                graphics.pose().pushMatrix();
                graphics.pose().translate(drawX, drawY);
                graphics.pose().scale(textScale, textScale);
                graphics.text(this.font, clipped, 0, 0, COLOR_WIDGET_LABEL, false);
                graphics.pose().popMatrix();
            }
        }
    }

    private void ensureSampleWrappedCached(
            int screenW,
            float maxWidthPct,
            float cardScale,
            float textScale,
            boolean showHover,
            boolean showBrowser
    ) {
        if (this.cachedSampleVirtualW == screenW
                && Float.compare(this.cachedSampleMaxWidthPct, maxWidthPct) == 0
                && Float.compare(this.cachedSampleCardScale, cardScale) == 0
                && Float.compare(this.cachedSampleTextScale, textScale) == 0
                && this.cachedSampleShowHover == showHover
                && this.cachedSampleShowBrowser == showBrowser
                && !this.cachedSampleBodyLines.isEmpty()) {
            return;
        }
        int maxTextWidth = TipLayoutCalculator.computeMaxTextWidth(screenW, maxWidthPct, cardScale, textScale);
        int maxTitleWidth = TipLayoutCalculator.computeMaxTitleWidth(
                screenW, maxWidthPct, cardScale, textScale, showHover, showBrowser
        );
        Component sampleTitle = Component.translatable("gui.tips_reborn.chat_format.sample_title");
        Component sampleBody = Component.translatable("gui.tips_reborn.chat_format.sample_text");
        List<FormattedCharSequence> titleLines = this.font.split(sampleTitle, maxTitleWidth);
        List<FormattedCharSequence> bodyLines = this.font.split(sampleBody, maxTextWidth);

        this.cachedSampleVirtualW = screenW;
        this.cachedSampleMaxWidthPct = maxWidthPct;
        this.cachedSampleCardScale = cardScale;
        this.cachedSampleTextScale = textScale;
        this.cachedSampleShowHover = showHover;
        this.cachedSampleShowBrowser = showBrowser;
        this.cachedSampleTitleLines = titleLines;
        this.cachedSampleBodyLines = bodyLines;
        this.cachedSampleTitleW = TipCardRenderer.measureMaxLineWidth(this.font, titleLines);
        this.cachedSampleTitleH = titleLines.size() * this.font.lineHeight;
        this.cachedSampleBodyW = TipCardRenderer.measureMaxLineWidth(this.font, bodyLines);
        this.cachedSampleBodyH = bodyLines.size() * this.font.lineHeight;
    }

    private List<Rect> getCachedObstacleRects(ScreenLayoutSnapshot snapshot, List<WidgetBox> widgets) {
        if (snapshot == null || widgets.isEmpty()) {
            this.cachedObstacleSnapshot = null;
            this.cachedObstacleRects = List.of();
            return List.of();
        }
        if (snapshot != this.cachedObstacleSnapshot) {
            this.cachedObstacleSnapshot = snapshot;
            this.cachedObstacleRects = ScreenLayoutSnapshotCache.toRects(widgets);
        }
        return this.cachedObstacleRects;
    }

    private void renderAnchorDots(GuiGraphicsExtractor graphics, TipAnchor activeAnchor, int mouseX, int mouseY) {
        for (TipAnchor anchor : TipAnchor.values()) {
            int dotX = getAnchorDotX(anchor);
            int dotY = getAnchorDotY(anchor);
            boolean active = anchor == activeAnchor;
            boolean hovered = isNearDot(mouseX, mouseY, dotX, dotY);
            int radius = (active || hovered) ? 3 : 2;
            int color = active ? COLOR_ACCENT : (hovered ? 0xFFDCE4F2 : 0x889AA8C4);
            graphics.fill(dotX - radius, dotY - radius, dotX + radius + 1, dotY + radius + 1, color);
            if (active) {
                graphics.outline(dotX - radius - 1, dotY - radius - 1, radius * 2 + 3, radius * 2 + 3, 0xCCFFFFFF);
            }
        }
    }

    private int getAnchorDotPad() {
        return Math.max(6, Math.min(12, Math.round(10 * this.canvasScale)));
    }

    private int getAnchorDotX(TipAnchor anchor) {
        int pad = getAnchorDotPad();
        return switch (anchor.horizontal()) {
            case LEFT -> this.canvasX + pad;
            case CENTER -> this.canvasX + this.canvasW / 2;
            case RIGHT -> this.canvasX + this.canvasW - pad;
        };
    }

    private int getAnchorDotY(TipAnchor anchor) {
        int pad = getAnchorDotPad();
        return switch (anchor.vertical()) {
            case TOP -> this.canvasY + pad;
            case MIDDLE -> this.canvasY + this.canvasH / 2;
            case BOTTOM -> this.canvasY + this.canvasH - pad;
        };
    }

    private TipAnchor hitTestAnchorDot(double mouseX, double mouseY) {
        TipAnchor closest = null;
        double bestDistSq = ANCHOR_DOT_HIT_RADIUS * ANCHOR_DOT_HIT_RADIUS;
        for (TipAnchor anchor : TipAnchor.values()) {
            double dx = mouseX - getAnchorDotX(anchor);
            double dy = mouseY - getAnchorDotY(anchor);
            double distSq = dx * dx + dy * dy;
            if (distSq <= bestDistSq) {
                bestDistSq = distSq;
                closest = anchor;
            }
        }
        return closest;
    }

    private static boolean isNearDot(double mx, double my, int dotX, int dotY) {
        double dx = mx - dotX;
        double dy = my - dotY;
        return dx * dx + dy * dy <= ANCHOR_DOT_HIT_RADIUS * ANCHOR_DOT_HIT_RADIUS;
    }

    private boolean isPointInsideCanvas(double mx, double my) {
        return mx >= this.canvasX && mx < this.canvasX + this.canvasW
                && my >= this.canvasY && my < this.canvasY + this.canvasH;
    }

    private boolean isPointInsideMiniCard(double mx, double my) {
        return mx >= this.miniCardX && mx < this.miniCardX + this.miniCardW
                && my >= this.miniCardY && my < this.miniCardY + this.miniCardH;
    }

    private void updatePositionFromDrag(double mouseX, double mouseY) {
        double targetMiniX = mouseX - this.dragGrabOffsetX;
        double targetMiniY = mouseY - this.dragGrabOffsetY;
        int rawVirtualX = (int) Math.round((targetMiniX - this.canvasX) / this.canvasScale);
        int rawVirtualY = (int) Math.round((targetMiniY - this.canvasY) / this.canvasScale);

        int cardW = Math.max(1, this.activeVirtualCardW);
        int cardH = Math.max(1, this.activeVirtualCardH);

        int minX = Math.min(TipLayoutCalculator.DEFAULT_MARGIN, Math.max(0, this.virtualScreenW - cardW));
        int maxX = Math.max(minX, this.virtualScreenW - TipLayoutCalculator.DEFAULT_MARGIN - cardW);
        int clampedX = Math.max(minX, Math.min(maxX, rawVirtualX));

        int minY = Math.min(TipLayoutCalculator.DEFAULT_MARGIN, Math.max(0, this.virtualScreenH - cardH));
        int maxY = Math.max(minY, this.virtualScreenH - TipLayoutCalculator.DEFAULT_MARGIN - cardH);
        int clampedY = Math.max(minY, Math.min(maxY, rawVirtualY));

        ScreenPositionOverride override = TipLayoutCalculator.fromCardPosition(
                this.virtualScreenW,
                this.virtualScreenH,
                clampedX,
                clampedY,
                cardW,
                cardH
        );
        putWorkingOverride(this.selectedKey, override);
        syncControlsFromSelection(true);
    }

    private void snapToAnchor(TipAnchor anchor) {
        int offX = anchor.horizontal() == TipAnchor.HorizontalAlignment.CENTER
                ? 0
                : TipsRebornConfig.DEFAULT_OFFSET_X;
        int offY = anchor.vertical() == TipAnchor.VerticalAlignment.MIDDLE
                ? 0
                : TipsRebornConfig.DEFAULT_OFFSET_Y;
        putWorkingOverride(this.selectedKey, new ScreenPositionOverride(anchor, offX, offY));
        syncControlsFromSelection(true);
    }

    private void cycleSelectedAnchor() {
        ScreenPositionOverride current = getEffectivePosition(this.selectedKey);
        TipAnchor[] values = TipAnchor.values();
        TipAnchor next = values[(current.anchor().ordinal() + 1) % values.length];
        putWorkingOverride(
                this.selectedKey,
                new ScreenPositionOverride(next, current.offsetX(), current.offsetY())
        );
        syncControlsFromSelection(true);
    }

    private void onOffsetXEdited(String raw) {
        if (this.syncingControls) {
            return;
        }
        if (!isSignedIntegerPrefix(raw)) {
            if (this.offsetXBox != null) {
                this.syncingControls = true;
                try {
                    this.offsetXBox.setValue(this.lastValidOffsetX);
                } finally {
                    this.syncingControls = false;
                }
            }
            return;
        }
        this.lastValidOffsetX = raw == null ? "" : raw;
        Integer parsed = tryParseInt(raw);
        if (parsed == null) {
            return;
        }
        ScreenPositionOverride current = getEffectivePosition(this.selectedKey);
        putWorkingOverride(
                this.selectedKey,
                new ScreenPositionOverride(current.anchor(), parsed, current.offsetY())
        );
        syncControlsFromSelection(false);
    }

    private void onOffsetYEdited(String raw) {
        if (this.syncingControls) {
            return;
        }
        if (!isSignedIntegerPrefix(raw)) {
            if (this.offsetYBox != null) {
                this.syncingControls = true;
                try {
                    this.offsetYBox.setValue(this.lastValidOffsetY);
                } finally {
                    this.syncingControls = false;
                }
            }
            return;
        }
        this.lastValidOffsetY = raw == null ? "" : raw;
        Integer parsed = tryParseInt(raw);
        if (parsed == null) {
            return;
        }
        ScreenPositionOverride current = getEffectivePosition(this.selectedKey);
        putWorkingOverride(
                this.selectedKey,
                new ScreenPositionOverride(current.anchor(), current.offsetX(), parsed)
        );
        syncControlsFromSelection(false);
    }

    private void clearSelectedOverride() {
        removeWorkingOverride(this.selectedKey);
        syncControlsFromSelection(true);
    }

    private void addCustomTarget() {
        if (this.customTargetBox == null) {
            return;
        }
        String raw = this.customTargetBox.getValue();
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        String canonical = TipsRebornConfig.canonicalizeScreenPositionKey(trimmed);
        String existingKey = findMatchingListKey(canonical);
        String targetKey = existingKey != null ? existingKey : canonical;
        if (!isBuiltInPreset(targetKey)) {
            this.sessionCustomKeys.add(targetKey);
            this.removedRecentKeys.remove(targetKey.toLowerCase(Locale.ROOT));
        }
        this.selectedKey = targetKey;
        this.customTargetBox.setValue("");
        rebuildScreenList();
        syncControlsFromSelection(true);
    }

    private void removeSelectedCustomTarget() {
        if (isBuiltInPreset(this.selectedKey)) {
            return;
        }
        String keyToRemove = this.selectedKey;
        removeWorkingOverride(keyToRemove);
        this.sessionCustomKeys.removeIf(k -> k.equalsIgnoreCase(keyToRemove));
        this.removedRecentKeys.add(keyToRemove.toLowerCase(Locale.ROOT));
        this.selectedKey = BUILT_IN_PRESETS.get(0).key();
        rebuildScreenList();
        syncControlsFromSelection(true);
    }

    private void saveAndClose() {
        TipsRebornConfig config = TipsRebornConfig.get();
        config.screenPositions = new LinkedHashMap<>(this.workingOverrides);
        config.normalize();
        TipsRebornConfig.save();
        if (!this.removedRecentKeys.isEmpty()) {
            ScreenLayoutSnapshotCache.INSTANCE.removeRecentCustomKeys(this.removedRecentKeys);
        }
        this.onClose();
    }

    private void selectKey(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        this.selectedKey = key;
        this.draggingCard = false;
        syncControlsFromSelection(true);
    }

    private void syncControlsFromSelection(boolean updateEditBoxes) {
        ScreenPositionOverride effective = getEffectivePosition(this.selectedKey);
        boolean hasOverride = hasWorkingOverride(this.selectedKey);

        this.syncingControls = true;
        try {
            if (this.anchorButton != null) {
                this.anchorButton.setMessage(getAnchorLabel(effective.anchor()));
            }
            if (updateEditBoxes) {
                String xStr = Integer.toString(effective.offsetX());
                String yStr = Integer.toString(effective.offsetY());
                this.lastValidOffsetX = xStr;
                this.lastValidOffsetY = yStr;
                if (this.offsetXBox != null) {
                    this.offsetXBox.setValue(xStr);
                }
                if (this.offsetYBox != null) {
                    this.offsetYBox.setValue(yStr);
                }
            }
            if (this.useGlobalButton != null) {
                this.useGlobalButton.active = hasOverride;
            }
            if (this.removeCustomButton != null) {
                this.removeCustomButton.active = !isBuiltInPreset(this.selectedKey);
            }
        } finally {
            this.syncingControls = false;
        }
    }

    private void rebuildScreenList() {
        List<ScreenItem> items = buildScreenItems();
        if (this.screenList != null) {
            this.screenList.setItems(items, this.selectedKey);
        }
    }

    private List<ScreenItem> buildScreenItems() {
        List<ScreenItem> items = new ArrayList<>();
        Set<String> seenLower = new LinkedHashSet<>();

        for (PresetScreen preset : BUILT_IN_PRESETS) {
            items.add(new ScreenItem(preset.key(), Component.translatable(preset.translationKey()), true));
            seenLower.add(preset.key().toLowerCase(Locale.ROOT));
        }

        for (String key : this.workingOverrides.keySet()) {
            String lower = key.toLowerCase(Locale.ROOT);
            if (seenLower.add(lower)) {
                items.add(new ScreenItem(key, getDisplayLabel(key), false));
            }
        }

        for (String key : this.sessionCustomKeys) {
            String lower = key.toLowerCase(Locale.ROOT);
            if (seenLower.add(lower)) {
                items.add(new ScreenItem(key, getDisplayLabel(key), false));
            }
        }

        for (String key : ScreenLayoutSnapshotCache.INSTANCE.getRecentCustomKeys()) {
            String lower = key.toLowerCase(Locale.ROOT);
            if (!this.removedRecentKeys.contains(lower) && seenLower.add(lower)) {
                items.add(new ScreenItem(key, getDisplayLabel(key), false));
            }
        }

        return items;
    }

    private String findMatchingListKey(String candidate) {
        for (PresetScreen preset : BUILT_IN_PRESETS) {
            if (preset.key().equalsIgnoreCase(candidate)) {
                return preset.key();
            }
        }
        for (String key : this.workingOverrides.keySet()) {
            if (key.equalsIgnoreCase(candidate)) {
                return key;
            }
        }
        for (String key : this.sessionCustomKeys) {
            if (key.equalsIgnoreCase(candidate)) {
                return key;
            }
        }
        for (String key : ScreenLayoutSnapshotCache.INSTANCE.getRecentCustomKeys()) {
            if (key.equalsIgnoreCase(candidate)) {
                return key;
            }
        }
        return null;
    }

    private ScreenPositionOverride getWorkingOverride(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        ScreenPositionOverride exact = this.workingOverrides.get(key);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, ScreenPositionOverride> entry : this.workingOverrides.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private boolean hasWorkingOverride(String key) {
        return getWorkingOverride(key) != null;
    }

    private void putWorkingOverride(String key, ScreenPositionOverride value) {
        if (key == null || key.isBlank() || value == null) {
            return;
        }
        String canonical = TipsRebornConfig.canonicalizeScreenPositionKey(key);
        String existingKey = null;
        for (String existing : this.workingOverrides.keySet()) {
            if (existing.equalsIgnoreCase(canonical)) {
                existingKey = existing;
                break;
            }
        }
        String targetKey = existingKey != null && !canonical.contains(":") ? existingKey : canonical;
        if (existingKey != null && !existingKey.equals(targetKey)) {
            this.workingOverrides.remove(existingKey);
        }
        this.workingOverrides.put(targetKey, value);
    }

    private void removeWorkingOverride(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        this.workingOverrides.entrySet().removeIf(entry -> entry.getKey().equalsIgnoreCase(key));
    }

    private ScreenPositionOverride getEffectivePosition(String key) {
        ScreenPositionOverride override = getWorkingOverride(key);
        if (override != null) {
            return override;
        }
        TipsRebornConfig config = TipsRebornConfig.get();
        return new ScreenPositionOverride(config.anchor, config.offsetX, config.offsetY);
    }

    private static boolean isBuiltInPreset(String key) {
        return key != null && PRESET_KEY_SET.contains(key.toLowerCase(Locale.ROOT));
    }

    private static Component getDisplayLabel(String key) {
        for (PresetScreen preset : BUILT_IN_PRESETS) {
            if (preset.key().equalsIgnoreCase(key)) {
                return Component.translatable(preset.translationKey());
            }
        }
        if (key == null || key.isBlank()) {
            return Component.empty();
        }
        int lastDot = key.lastIndexOf('.');
        if (lastDot >= 0 && lastDot < key.length() - 1) {
            return Component.literal(key.substring(lastDot + 1));
        }
        return Component.literal(key);
    }

    private static Component getAnchorLabel(TipAnchor anchor) {
        TipAnchor safe = anchor == null ? TipAnchor.BOTTOM_LEFT : anchor;
        return Component.translatable("yacl3.config.tips_reborn:enum.anchor." + safe.name().toLowerCase(Locale.ROOT));
    }

    private static String shortAnchorBadge(TipAnchor anchor) {
        return (anchor == null ? TipAnchor.BOTTOM_LEFT : anchor).shortCode();
    }

    private static boolean isSignedIntegerPrefix(String text) {
        if (text == null || text.isEmpty() || "-".equals(text)) {
            return true;
        }
        return text.matches("-?\\d{1,4}");
    }

    private static Integer tryParseInt(String text) {
        if (text == null || text.isBlank() || "-".equals(text)) {
            return null;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private final class ScreenListWidget extends ObjectSelectionList<ScreenListEntry> {
        ScreenListWidget(Minecraft mc, int width, int height, int y, int itemHeight) {
            super(mc, width, height, y, itemHeight);
        }

        void setItems(List<ScreenItem> items, String keepSelectedKey) {
            this.clearEntries();
            ScreenListEntry toSelect = null;
            for (ScreenItem item : items) {
                ScreenListEntry entry = new ScreenListEntry(item);
                this.addEntry(entry);
                if (keepSelectedKey != null && item.key().equalsIgnoreCase(keepSelectedKey)) {
                    toSelect = entry;
                }
            }
            if (toSelect != null) {
                this.setSelected(toSelect);
            } else if (!this.children().isEmpty()) {
                ScreenListEntry first = this.children().get(0);
                this.setSelected(first);
                ScreenPositionEditorScreen.this.selectedKey = first.item.key();
            }
            this.setScrollAmount(Math.min(this.scrollAmount(), this.maxScrollAmount()));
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

    private final class ScreenListEntry extends ObjectSelectionList.Entry<ScreenListEntry> {
        final ScreenItem item;

        ScreenListEntry(ScreenItem item) {
            this.item = item;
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

            ScreenPositionOverride override = ScreenPositionEditorScreen.this.getWorkingOverride(this.item.key());
            boolean hasOverride = override != null;

            String badgeText = hasOverride
                    ? shortAnchorBadge(override.anchor())
                    : Component.translatable("gui.tips_reborn.screen_positions.badge.global").getString();
            int badgeTextW = ScreenPositionEditorScreen.this.font.width(badgeText);
            int badgePadX = 4;
            int badgeW = badgeTextW + badgePadX * 2;
            int badgeH = 12;
            int badgeX = left + width - badgeW - 3;
            int badgeY = top + (height - badgeH) / 2;

            graphics.fill(
                    badgeX,
                    badgeY,
                    badgeX + badgeW,
                    badgeY + badgeH,
                    hasOverride ? COLOR_BADGE_OVERRIDE_BG : COLOR_BADGE_GLOBAL_BG
            );
            graphics.outline(
                    badgeX,
                    badgeY,
                    badgeW,
                    badgeH,
                    hasOverride ? COLOR_ACCENT : 0xFF454E61
            );
            graphics.text(
                    ScreenPositionEditorScreen.this.font,
                    badgeText,
                    badgeX + badgePadX,
                    badgeY + 2,
                    hasOverride ? COLOR_ACCENT : COLOR_MUTED,
                    false
            );

            // Left accent indicator when overridden
            if (hasOverride) {
                graphics.fill(left, top + 2, left + 2, top + height - 2, COLOR_ACCENT);
            }

            int nameMaxW = Math.max(24, badgeX - (left + 6) - 4);
            String name = ScreenPositionEditorScreen.this.font.plainSubstrByWidth(
                    this.item.label().getString(),
                    nameMaxW
            );
            graphics.text(
                    ScreenPositionEditorScreen.this.font,
                    name,
                    left + 6,
                    top + (height - ScreenPositionEditorScreen.this.font.lineHeight) / 2,
                    hasOverride ? 0xFFF5F7FC : 0xFFD0D6E3,
                    false
            );
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() == 0) {
                ScreenPositionEditorScreen.this.screenList.setSelected(this);
                ScreenPositionEditorScreen.this.selectKey(this.item.key());
                return true;
            }
            return false;
        }

        @Override
        public Component getNarration() {
            return this.item.label();
        }
    }
}
