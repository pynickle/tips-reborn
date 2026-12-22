package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.client.screen.ChatFormatEditorScreen;
import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.mixin.AbstractContainerScreenAccessor;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.service.TipBagScheduler;
import com.euphony.tips_reborn.service.TipLayoutCalculator;
import com.euphony.tips_reborn.service.TipLayoutCalculator.ControlAction;
import com.euphony.tips_reborn.service.TipLayoutCalculator.LayoutResult;
import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Renders the active {@link TipDefinition} card onto eligible screens, manages smooth
 * fade animations, hover controls, and clickable text link delegation.
 */
public final class TipRenderer {
    public static final TipRenderer INSTANCE = new TipRenderer();

    private static final long FADE_IN_MS = 250L;
    private static final long FADE_OUT_MS = 200L;
    private static final long HOVER_FADE_MS = 150L;
    private static final long MAX_FRAME_GAP_MS = 1000L;
    private static final int OVERLAY_Z_OFFSET = 200;

    private final TipBagScheduler scheduler = new TipBagScheduler();

    private long lastFrameMs = -1L;
    private TipId lastTipId;
    private long fadeStartMs;
    private float hoverAlpha = 0.0f;

    private Screen lastScreen;
    private TipDefinition lastTip;
    private LayoutResult lastLayout;
    private List<FormattedCharSequence> lastTitleLines = List.of();
    private List<FormattedCharSequence> lastBodyLines = List.of();
    private boolean lastHoverControlsInteractive;
    private List<TipDefinition> lastEligible = List.of();

    private TipRenderer() {
    }

    public void onReload() {
        scheduler.reset();
        lastFrameMs = -1L;
        lastTipId = null;
        hoverAlpha = 0.0f;
        clearHitState();
    }

    public void render(GuiGraphics graphics, Screen screen, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        TipsRebornConfig config = TipsRebornConfig.get();
        if (mc == null
                || graphics == null
                || screen == null
                || !config.enabled
                || screen instanceof TipBrowserScreen
                || screen instanceof ChatFormatEditorScreen) {
            clearHitState();
            return;
        }

        ConditionContext context = TipManager.INSTANCE.buildContext(mc, screen);
        if (VanillaScreenRegistry.isBlacklisted(context.screenTarget(), config, TipManager.INSTANCE.getEvaluator())) {
            clearHitState();
            return;
        }

        List<TipDefinition> eligible = TipManager.INSTANCE.getEligibleTips(context, config);
        if (eligible.isEmpty()) {
            clearHitState();
            return;
        }

        long nowMs = Util.getMillis();
        long rawDeltaMs = lastFrameMs < 0L ? 0L : nowMs - lastFrameMs;
        long deltaMs = (rawDeltaMs < 0L || rawDeltaMs > MAX_FRAME_GAP_MS) ? 0L : rawDeltaMs;
        lastFrameMs = nowMs;

        boolean hoveredPrev = (lastScreen == screen && lastLayout != null && lastLayout.isPointInsideCard(mouseX, mouseY));
        scheduler.setHovered(hoveredPrev);

        TipDefinition tip = scheduler.tick(deltaMs, eligible, TipComponentResolver::getPlainText, config);
        if (tip == null) {
            clearHitState();
            return;
        }

        if (!tip.id().equals(lastTipId)) {
            lastTipId = tip.id();
            fadeStartMs = nowMs;
        }

        boolean showPlaybackControls = config.showHoverControls;
        boolean showBrowserButton = config.showBrowserButton;
        boolean hasAnyControls = showPlaybackControls || showBrowserButton;

        Font font = mc.font;
        TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(tip);
        float cardScale = TipLayoutCalculator.sanitizeScale(config.cardScale);
        float textScale = TipLayoutCalculator.sanitizeScale(config.textScale);
        int maxTextWidth = TipLayoutCalculator.computeMaxTextWidth(
                screen.width,
                config.maxWidthPercent,
                cardScale,
                textScale
        );
        int maxTitleWidth = TipLayoutCalculator.computeMaxTitleWidth(
                screen.width,
                config.maxWidthPercent,
                cardScale,
                textScale,
                showPlaybackControls,
                showBrowserButton
        );

        List<FormattedCharSequence> titleLines = font.split(resolved.title(), maxTitleWidth);
        List<FormattedCharSequence> bodyLines = font.split(resolved.body(), maxTextWidth);

        int titleWidth = TipCardRenderer.measureMaxLineWidth(font, titleLines);
        int titleHeight = titleLines.size() * font.lineHeight;
        int bodyWidth = TipCardRenderer.measureMaxLineWidth(font, bodyLines);
        int bodyHeight = bodyLines.size() * font.lineHeight;

        List<Rect> obstacles = config.avoidScreenWidgets ? collectWidgetObstacles(screen) : List.of();

        Optional<LayoutResult> layoutOpt = TipLayoutCalculator.calculateAvoidingObstacles(
                screen.width,
                screen.height,
                config.anchor,
                config.offsetX,
                config.offsetY,
                config.maxWidthPercent,
                cardScale,
                textScale,
                titleWidth,
                titleHeight,
                bodyWidth,
                bodyHeight,
                config.showProgressBar,
                showPlaybackControls,
                showBrowserButton,
                config.minAvoidanceScale,
                obstacles
        );
        if (layoutOpt.isEmpty()) {
            clearHitState();
            return;
        }
        LayoutResult layout = layoutOpt.get();

        boolean isHovered = layout.isPointInsideCard(mouseX, mouseY);
        scheduler.setHovered(isHovered);
        updateHoverAlpha(config, hasAnyControls, isHovered, deltaMs);

        this.lastScreen = screen;
        this.lastTip = tip;
        this.lastLayout = layout;
        this.lastTitleLines = titleLines;
        this.lastBodyLines = bodyLines;
        this.lastHoverControlsInteractive = hasAnyControls && (isHovered || hoverAlpha > 0.1f);
        this.lastEligible = eligible;

        float alpha = computeAlpha(config, nowMs);

        graphics.pose().pushPose();
        graphics.pose().translate(0.0f, 0.0f, OVERLAY_Z_OFFSET);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        TipCardRenderer.renderCard(
                graphics,
                font,
                layout,
                titleLines,
                bodyLines,
                resolved.accentColor(),
                config.showBackgroundCard,
                config.showProgressBar,
                scheduler.getProgress(),
                hoverAlpha,
                scheduler.isPaused(),
                alpha,
                mouseX,
                mouseY
        );

        if (hasAnyControls && isHovered) {
            Optional<ControlAction> hoveredControl = layout.hitTestControl(mouseX, mouseY);
            if (hoveredControl.isPresent()) {
                Component tooltip = TipCardRenderer.getControlTooltip(hoveredControl.get(), scheduler.isPaused());
                graphics.renderTooltip(font, tooltip, mouseX, mouseY);
            }
        }

        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        graphics.pose().popPose();
    }

    public boolean mouseClicked(Screen screen, double mouseX, double mouseY, int button) {
        if (button != 0 || screen == null || screen != lastScreen || lastLayout == null || lastTip == null) {
            return false;
        }

        if (lastHoverControlsInteractive) {
            Optional<ControlAction> action = lastLayout.hitTestControl(mouseX, mouseY);
            if (action.isPresent()) {
                handleControlClick(screen, action.get());
                return true;
            }
        }

        if (!lastLayout.isPointInsideCard(mouseX, mouseY)) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return false;
        }
        Style clickedStyle = TipCardRenderer.findClickedStyle(
                mc.font,
                lastLayout,
                lastTitleLines,
                lastBodyLines,
                mouseX,
                mouseY
        );
        return TipCardRenderer.handleComponentClickedSafely(screen, clickedStyle);
    }

    public boolean nextTip() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || lastScreen == null || mc.screen != lastScreen || lastEligible.isEmpty()) {
            return false;
        }
        TipDefinition advanced = scheduler.next(lastEligible);
        if (advanced != null) {
            lastTipId = advanced.id();
            fadeStartMs = Util.getMillis();
            return true;
        }
        return false;
    }

    public boolean previousTip() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || lastScreen == null || mc.screen != lastScreen || lastEligible.isEmpty()) {
            return false;
        }
        TipDefinition prev = scheduler.previous(lastEligible);
        if (prev != null) {
            lastTipId = prev.id();
            fadeStartMs = Util.getMillis();
            return true;
        }
        return false;
    }

    private void handleControlClick(Screen screen, ControlAction action) {
        switch (action) {
            case PREV -> {
                TipDefinition prev = scheduler.previous(lastEligible);
                if (prev != null) {
                    lastTipId = prev.id();
                    fadeStartMs = Util.getMillis();
                }
            }
            case PAUSE -> scheduler.togglePaused();
            case NEXT -> {
                TipDefinition next = scheduler.next(lastEligible);
                if (next != null) {
                    lastTipId = next.id();
                    fadeStartMs = Util.getMillis();
                }
            }
            case BROWSE -> Minecraft.getInstance().setScreen(new TipBrowserScreen(screen));
        }
    }

    private void updateHoverAlpha(TipsRebornConfig config, boolean hasAnyControls, boolean isHovered, long deltaMs) {
        if (!hasAnyControls) {
            hoverAlpha = 0.0f;
            return;
        }
        if (!config.enableFadeAnimation) {
            hoverAlpha = isHovered ? 1.0f : 0.0f;
            return;
        }
        if (deltaMs <= 0L) {
            if (!isHovered) {
                hoverAlpha = 0.0f;
            }
            return;
        }
        float step = deltaMs / (float) HOVER_FADE_MS;
        if (isHovered) {
            hoverAlpha = Math.min(1.0f, hoverAlpha + step);
        } else {
            hoverAlpha = Math.max(0.0f, hoverAlpha - step);
        }
    }

    private float computeAlpha(TipsRebornConfig config, long nowMs) {
        if (!config.enableFadeAnimation) {
            return 1.0f;
        }
        long sinceStart = Math.max(0L, nowMs - fadeStartMs);
        float alpha = Math.min(1.0f, sinceStart / (float) FADE_IN_MS);

        if (!scheduler.isEffectivelyPaused() && scheduler.getCurrentDurationMs() > FADE_IN_MS + FADE_OUT_MS) {
            long remaining = scheduler.getCurrentDurationMs() - scheduler.getElapsedMs();
            if (remaining < FADE_OUT_MS) {
                alpha = Math.min(alpha, Math.max(0.15f, remaining / (float) FADE_OUT_MS));
            }
        }
        return alpha;
    }

    private static List<Rect> collectWidgetObstacles(Screen screen) {
        List<Rect> obstacles = new ArrayList<>();
        if (screen instanceof AbstractContainerScreen<?> container) {
            AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) container;
            int imageWidth = accessor.tips_reborn$getImageWidth();
            int imageHeight = accessor.tips_reborn$getImageHeight();
            if (imageWidth > 0 && imageHeight > 0) {
                obstacles.add(new Rect(
                        accessor.tips_reborn$getLeftPos(),
                        accessor.tips_reborn$getTopPos(),
                        imageWidth,
                        imageHeight
                ));
            }
        }

        List<? extends GuiEventListener> children = screen.children();
        if (children == null || children.isEmpty()) {
            return obstacles;
        }
        float backdropThresholdW = screen.width * 0.85f;
        float backdropThresholdH = screen.height * 0.85f;
        for (GuiEventListener child : children) {
            if (!(child instanceof AbstractWidget widget)
                    || !widget.visible
                    || widget instanceof AbstractStringWidget
                    || widget instanceof PlainTextButton) {
                continue;
            }
            int w = widget.getWidth();
            int h = widget.getHeight();
            if (w <= 0 || h <= 0) {
                continue;
            }
            if (w >= backdropThresholdW && h >= backdropThresholdH) {
                continue;
            }
            obstacles.add(new Rect(widget.getX(), widget.getY(), w, h));
        }
        return obstacles;
    }

    private void clearHitState() {
        this.lastScreen = null;
        this.lastTip = null;
        this.lastLayout = null;
        this.lastTitleLines = List.of();
        this.lastBodyLines = List.of();
        this.lastHoverControlsInteractive = false;
        this.lastEligible = List.of();
        this.hoverAlpha = 0.0f;
    }
}
