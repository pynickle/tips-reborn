package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ConditionContext;
import com.euphony.tips_reborn.model.ScreenPositionOverride;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.service.ScreenSnapshotStore.WidgetBox;
import com.euphony.tips_reborn.service.TipBagScheduler;
import com.euphony.tips_reborn.service.TipCategoryRegistry;
import com.euphony.tips_reborn.service.TipLayoutCalculator;
import com.euphony.tips_reborn.service.TipLayoutCalculator.ControlAction;
import com.euphony.tips_reborn.service.TipLayoutCalculator.LayoutResult;
import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.Objects;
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

    private Screen lastEvaluatedScreen;
    private boolean hiddenByAvoidanceLastFrame;

    // Wrapped text cache (invalidated on tip, width, language, reload, or category change)
    private TipId cachedWrapTipId;
    private int cachedWrapMaxTitleW = -1;
    private int cachedWrapMaxTextW = -1;
    private String cachedWrapLanguage;
    private long cachedWrapReloadVersion = -1L;
    private long cachedWrapCategoryVersion = -1L;
    private TipComponentResolver.ResolvedTip cachedResolvedTip;
    private List<FormattedCharSequence> cachedTitleLines = List.of();
    private List<FormattedCharSequence> cachedBodyLines = List.of();
    private int cachedTitleWidth;
    private int cachedTitleHeight;
    private int cachedBodyWidth;
    private int cachedBodyHeight;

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
        lastEvaluatedScreen = null;
        hiddenByAvoidanceLastFrame = false;
        clearWrapCache();
        clearHitState();
    }

    public void render(GuiGraphics graphics, Screen screen, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        TipsRebornConfig config = TipsRebornConfig.get();
        if (mc == null
                || graphics == null
                || !config.enabled
                || VanillaScreenRegistry.isInternalOrConfigScreen(screen)) {
            hiddenByAvoidanceLastFrame = false;
            lastEvaluatedScreen = null;
            clearHitState();
            return;
        }

        if (lastEvaluatedScreen != screen) {
            lastEvaluatedScreen = screen;
            hiddenByAvoidanceLastFrame = false;
        }

        TipManager.FrameEvaluation frameEval = TipManager.INSTANCE.evaluateScreenFrame(mc, screen, config);
        ConditionContext context = frameEval.context();

        List<WidgetBox> capturedWidgets = null;
        if (ScreenLayoutSnapshotCache.INSTANCE.needsCaptureCheck(screen)) {
            capturedWidgets = ScreenLayoutSnapshotCache.collectWidgetBoxes(screen);
            ScreenLayoutSnapshotCache.INSTANCE.captureIfNeeded(screen, context.screenTarget(), capturedWidgets);
        }

        if (frameEval.blacklisted()) {
            hiddenByAvoidanceLastFrame = false;
            clearHitState();
            return;
        }

        List<TipDefinition> eligible = frameEval.eligible();
        if (eligible.isEmpty()) {
            hiddenByAvoidanceLastFrame = false;
            clearHitState();
            return;
        }

        long nowMs = Util.getMillis();
        long rawDeltaMs = lastFrameMs < 0L ? 0L : nowMs - lastFrameMs;
        long deltaMs = (rawDeltaMs < 0L || rawDeltaMs > MAX_FRAME_GAP_MS) ? 0L : rawDeltaMs;
        lastFrameMs = nowMs;

        boolean hoveredPrev = (lastScreen == screen && lastLayout != null && lastLayout.isPointInsideCard(mouseX, mouseY));
        scheduler.setHovered(hoveredPrev);

        // Pause shuffle-bag timer progression while the tip was hidden by widget avoidance
        long schedulerDeltaMs = hiddenByAvoidanceLastFrame ? 0L : deltaMs;
        TipDefinition tip = scheduler.tick(schedulerDeltaMs, eligible, TipComponentResolver::getPlainText, config);
        if (tip == null) {
            hiddenByAvoidanceLastFrame = false;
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

        String languageCode = mc.getLanguageManager() != null ? mc.getLanguageManager().getSelected() : "";
        ensureWrappedTextCached(tip, font, maxTitleWidth, maxTextWidth, languageCode);

        List<Rect> obstacles;
        if (config.avoidScreenWidgets) {
            obstacles = capturedWidgets != null
                    ? ScreenLayoutSnapshotCache.toRects(capturedWidgets)
                    : ScreenLayoutSnapshotCache.collectObstacleRects(screen);
        } else {
            obstacles = List.of();
        }

        ScreenPositionOverride effectivePos = frameEval.effectivePosition();

        Optional<LayoutResult> layoutOpt = TipLayoutCalculator.calculateAvoidingObstacles(
                screen.width,
                screen.height,
                effectivePos.anchor(),
                effectivePos.offsetX(),
                effectivePos.offsetY(),
                config.maxWidthPercent,
                cardScale,
                textScale,
                cachedTitleWidth,
                cachedTitleHeight,
                cachedBodyWidth,
                cachedBodyHeight,
                config.showProgressBar,
                showPlaybackControls,
                showBrowserButton,
                config.minAvoidanceScale,
                obstacles
        );
        if (layoutOpt.isEmpty()) {
            hiddenByAvoidanceLastFrame = true;
            clearHitState();
            return;
        }
        hiddenByAvoidanceLastFrame = false;
        LayoutResult layout = layoutOpt.get();

        boolean isHovered = layout.isPointInsideCard(mouseX, mouseY);
        scheduler.setHovered(isHovered);
        updateHoverAlpha(config, hasAnyControls, isHovered, deltaMs);

        this.lastScreen = screen;
        this.lastTip = tip;
        this.lastLayout = layout;
        this.lastTitleLines = cachedTitleLines;
        this.lastBodyLines = cachedBodyLines;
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
                cachedTitleLines,
                cachedBodyLines,
                cachedResolvedTip.accentColor(),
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

    private void ensureWrappedTextCached(
            TipDefinition tip,
            Font font,
            int maxTitleWidth,
            int maxTextWidth,
            String languageCode
    ) {
        long reloadVer = TipManager.INSTANCE.getReloadVersion();
        long categoryVer = TipCategoryRegistry.INSTANCE.getVersion();
        if (cachedResolvedTip != null
                && tip.id().equals(cachedWrapTipId)
                && maxTitleWidth == cachedWrapMaxTitleW
                && maxTextWidth == cachedWrapMaxTextW
                && Objects.equals(languageCode, cachedWrapLanguage)
                && reloadVer == cachedWrapReloadVersion
                && categoryVer == cachedWrapCategoryVersion) {
            return;
        }

        TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(tip);
        List<FormattedCharSequence> titleLines = font.split(resolved.title(), maxTitleWidth);
        List<FormattedCharSequence> bodyLines = font.split(resolved.body(), maxTextWidth);

        cachedWrapTipId = tip.id();
        cachedWrapMaxTitleW = maxTitleWidth;
        cachedWrapMaxTextW = maxTextWidth;
        cachedWrapLanguage = languageCode;
        cachedWrapReloadVersion = reloadVer;
        cachedWrapCategoryVersion = categoryVer;
        cachedResolvedTip = resolved;
        cachedTitleLines = titleLines;
        cachedBodyLines = bodyLines;
        cachedTitleWidth = TipCardRenderer.measureMaxLineWidth(font, titleLines);
        cachedTitleHeight = titleLines.size() * font.lineHeight;
        cachedBodyWidth = TipCardRenderer.measureMaxLineWidth(font, bodyLines);
        cachedBodyHeight = bodyLines.size() * font.lineHeight;
    }

    private void clearWrapCache() {
        cachedWrapTipId = null;
        cachedWrapMaxTitleW = -1;
        cachedWrapMaxTextW = -1;
        cachedWrapLanguage = null;
        cachedWrapReloadVersion = -1L;
        cachedWrapCategoryVersion = -1L;
        cachedResolvedTip = null;
        cachedTitleLines = List.of();
        cachedBodyLines = List.of();
        cachedTitleWidth = 0;
        cachedTitleHeight = 0;
        cachedBodyWidth = 0;
        cachedBodyHeight = 0;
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
