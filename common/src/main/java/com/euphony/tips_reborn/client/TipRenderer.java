package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import com.euphony.tips_reborn.config.TipsRebornConfig;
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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Renders the active {@link TipDefinition} card onto eligible screens, manages smooth
 * fade animations, hover controls, and clickable text link delegation.
 */
public final class TipRenderer {
    public static final TipRenderer INSTANCE = new TipRenderer();

    private static final long FADE_IN_MS = 250L;
    private static final long FADE_OUT_MS = 200L;
    private static final int OVERLAY_Z_OFFSET = 200;

    private final TipBagScheduler scheduler = new TipBagScheduler();

    private long lastFrameMs = -1L;
    private TipId lastTipId;
    private long fadeStartMs;

    private Screen lastScreen;
    private TipDefinition lastTip;
    private LayoutResult lastLayout;
    private List<FormattedCharSequence> lastTitleLines = List.of();
    private List<FormattedCharSequence> lastBodyLines = List.of();
    private boolean lastHoverControlsVisible;
    private List<TipDefinition> lastEligible = List.of();

    private TipRenderer() {
    }

    public void onReload() {
        scheduler.reset();
        lastFrameMs = -1L;
        lastTipId = null;
        clearHitState();
    }

    public void render(GuiGraphics graphics, Screen screen, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        TipsRebornConfig config = TipsRebornConfig.get();
        if (mc == null || graphics == null || screen == null || !config.enabled || screen instanceof TipBrowserScreen) {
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
        long deltaMs = lastFrameMs < 0L ? 0L : Math.max(0L, Math.min(1000L, nowMs - lastFrameMs));
        lastFrameMs = nowMs;

        boolean hoveredPrev = (lastScreen == screen && lastLayout != null && lastLayout.isPointInsideCard(mouseX, mouseY));
        scheduler.setHovered(config.showHoverControls && hoveredPrev);

        TipDefinition tip = scheduler.tick(deltaMs, eligible, TipComponentResolver::getPlainText, config);
        if (tip == null) {
            clearHitState();
            return;
        }

        if (!tip.id().equals(lastTipId)) {
            lastTipId = tip.id();
            fadeStartMs = nowMs;
        }

        Font font = mc.font;
        TipComponentResolver.ResolvedTip resolved = TipComponentResolver.resolve(tip);
        int maxTextWidth = TipLayoutCalculator.computeMaxTextWidth(screen.width, config.maxWidthPercent);
        int controlsReserve = config.showHoverControls
                ? (ControlAction.values().length * TipLayoutCalculator.CONTROL_BUTTON_SIZE
                + (ControlAction.values().length - 1) * TipLayoutCalculator.CONTROL_BUTTON_GAP
                + TipLayoutCalculator.HEADER_CONTROLS_GAP)
                : 0;
        int maxTitleWidth = Math.max(40, maxTextWidth - controlsReserve);

        List<FormattedCharSequence> titleLines = font.split(resolved.title(), maxTitleWidth);
        List<FormattedCharSequence> bodyLines = font.split(resolved.body(), maxTextWidth);

        int titleWidth = measureMaxLineWidth(font, titleLines);
        int titleHeight = titleLines.size() * font.lineHeight;
        int bodyWidth = measureMaxLineWidth(font, bodyLines);
        int bodyHeight = bodyLines.size() * font.lineHeight;

        LayoutResult layout = TipLayoutCalculator.calculate(
                screen.width,
                screen.height,
                config.anchor,
                config.offsetX,
                config.offsetY,
                config.maxWidthPercent,
                titleWidth,
                titleHeight,
                bodyWidth,
                bodyHeight,
                config.showProgressBar,
                config.showHoverControls
        );

        boolean isHovered = layout.isPointInsideCard(mouseX, mouseY);
        scheduler.setHovered(config.showHoverControls && isHovered);
        boolean showControlsNow = config.showHoverControls && isHovered;

        this.lastScreen = screen;
        this.lastTip = tip;
        this.lastLayout = layout;
        this.lastTitleLines = titleLines;
        this.lastBodyLines = bodyLines;
        this.lastHoverControlsVisible = showControlsNow;
        this.lastEligible = eligible;

        float alpha = computeAlpha(config, nowMs);

        graphics.pose().pushPose();
        graphics.pose().translate(0.0f, 0.0f, OVERLAY_Z_OFFSET);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        renderCard(
                graphics,
                font,
                layout,
                titleLines,
                bodyLines,
                resolved.accentColor(),
                config.showBackgroundCard,
                config.showProgressBar,
                scheduler.getProgress(),
                showControlsNow,
                scheduler.isPaused(),
                alpha,
                mouseX,
                mouseY
        );

        if (showControlsNow) {
            Optional<ControlAction> hoveredControl = layout.hitTestControl(mouseX, mouseY);
            if (hoveredControl.isPresent()) {
                Component tooltip = getControlTooltip(hoveredControl.get(), scheduler.isPaused());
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

        if (lastHoverControlsVisible) {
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
        Font font = mc.font;
        Style clickedStyle = findClickedStyle(
                font,
                lastTitleLines,
                lastLayout.titleX(),
                lastLayout.titleY(),
                mouseX,
                mouseY
        );
        if (clickedStyle == null) {
            clickedStyle = findClickedStyle(
                    font,
                    lastBodyLines,
                    lastLayout.textX(),
                    lastLayout.textY(),
                    mouseX,
                    mouseY
            );
        }
        if (clickedStyle != null && clickedStyle.getClickEvent() != null) {
            screen.handleComponentClicked(clickedStyle);
            return true;
        }
        return false;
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

    /**
     * Reusable styled card renderer shared by the in-game overlay and {@link TipBrowserScreen}.
     */
    public static void renderCard(
            GuiGraphics graphics,
            Font font,
            LayoutResult layout,
            List<FormattedCharSequence> titleLines,
            List<FormattedCharSequence> bodyLines,
            int accentRgb,
            boolean showBackgroundCard,
            boolean showProgressBar,
            float progress,
            boolean showControls,
            boolean paused,
            float alpha,
            int mouseX,
            int mouseY
    ) {
        float clampedAlpha = Math.max(0.0f, Math.min(1.0f, alpha));
        Rect card = layout.cardRect();
        int accent = accentRgb & 0xFFFFFF;

        if (showBackgroundCard) {
            int bgColor = withAlpha(0x12141A, Math.round(0xCC * clampedAlpha));
            int borderColor = withAlpha(0x363D4E, Math.round(0xAA * clampedAlpha));
            int accentBarColor = withAlpha(accent, Math.round(0xEE * clampedAlpha));

            graphics.fill(card.x(), card.y(), card.right(), card.bottom(), bgColor);
            // 1px border
            graphics.fill(card.x(), card.y(), card.right(), card.y() + 1, borderColor);
            graphics.fill(card.x(), card.bottom() - 1, card.right(), card.bottom(), borderColor);
            graphics.fill(card.x(), card.y(), card.x() + 1, card.bottom(), borderColor);
            graphics.fill(card.right() - 1, card.y(), card.right(), card.bottom(), borderColor);
            // 2px left category accent bar
            graphics.fill(card.x(), card.y(), card.x() + 2, card.bottom(), accentBarColor);
        }

        int textAlpha = Math.max(8, Math.round(0xFF * clampedAlpha));
        int titleDefaultColor = withAlpha(accent, textAlpha);
        int bodyDefaultColor = withAlpha(0xEAECEF, textAlpha);

        int yCursor = layout.titleY();
        for (FormattedCharSequence line : titleLines) {
            graphics.drawString(font, line, layout.titleX(), yCursor, titleDefaultColor, true);
            yCursor += font.lineHeight;
        }

        yCursor = layout.textY();
        for (FormattedCharSequence line : bodyLines) {
            graphics.drawString(font, line, layout.textX(), yCursor, bodyDefaultColor, true);
            yCursor += font.lineHeight;
        }

        if (showProgressBar && layout.progressBarRect().width() > 0 && layout.progressBarRect().height() > 0) {
            Rect bar = layout.progressBarRect();
            int trackColor = withAlpha(0x232834, Math.round(0x99 * clampedAlpha));
            int fillColor = withAlpha(accent, Math.round(0xDD * clampedAlpha));
            graphics.fill(bar.x(), bar.y(), bar.right(), bar.bottom(), trackColor);
            float remainingFraction = 1.0f - Math.max(0.0f, Math.min(1.0f, progress));
            int fillWidth = Math.round(bar.width() * remainingFraction);
            if (fillWidth > 0) {
                graphics.fill(bar.x(), bar.y(), bar.x() + fillWidth, bar.bottom(), fillColor);
            }
        }

        if (showControls && !layout.controlRects().isEmpty()) {
            for (Map.Entry<ControlAction, Rect> entry : layout.controlRects().entrySet()) {
                ControlAction action = entry.getKey();
                Rect rect = entry.getValue();
                boolean hovered = rect.contains(mouseX, mouseY);
                renderControlButton(graphics, action, rect, hovered, paused, accent, clampedAlpha);
            }
        }
    }

    public static Style findClickedStyle(
            Font font,
            List<FormattedCharSequence> lines,
            int startX,
            int startY,
            double mouseX,
            double mouseY
    ) {
        if (lines == null || lines.isEmpty() || mouseX < startX || mouseY < startY) {
            return null;
        }
        int lineIndex = (int) Math.floor((mouseY - startY) / font.lineHeight);
        if (lineIndex < 0 || lineIndex >= lines.size()) {
            return null;
        }
        int relX = (int) Math.floor(mouseX - startX);
        return font.getSplitter().componentStyleAtWidth(lines.get(lineIndex), relX);
    }

    public static int measureMaxLineWidth(Font font, List<FormattedCharSequence> lines) {
        int max = 0;
        for (FormattedCharSequence line : lines) {
            max = Math.max(max, font.width(line));
        }
        return max;
    }

    private static void renderControlButton(
            GuiGraphics graphics,
            ControlAction action,
            Rect rect,
            boolean hovered,
            boolean paused,
            int accentRgb,
            float alpha
    ) {
        int bg = hovered
                ? withAlpha(0x3A4256, Math.round(0xE8 * alpha))
                : withAlpha(0x1D212B, Math.round(0xCC * alpha));
        int border = hovered
                ? withAlpha(accentRgb, Math.round(0xEE * alpha))
                : withAlpha(0x454E63, Math.round(0xB0 * alpha));
        int iconColor = hovered
                ? withAlpha(0xFFFFFF, Math.round(0xFF * alpha))
                : withAlpha(0xD0D5E0, Math.round(0xEE * alpha));

        graphics.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), bg);
        graphics.fill(rect.x(), rect.y(), rect.right(), rect.y() + 1, border);
        graphics.fill(rect.x(), rect.bottom() - 1, rect.right(), rect.bottom(), border);
        graphics.fill(rect.x(), rect.y(), rect.x() + 1, rect.bottom(), border);
        graphics.fill(rect.right() - 1, rect.y(), rect.right(), rect.bottom(), border);

        int cx = rect.x() + rect.width() / 2;
        int cy = rect.y() + rect.height() / 2;

        switch (action) {
            case PREV -> {
                // Skip-previous icon: |<
                graphics.fill(cx - 3, cy - 3, cx - 2, cy + 3, iconColor);
                graphics.fill(cx - 1, cy - 1, cx, cy + 1, iconColor);
                graphics.fill(cx, cy - 2, cx + 1, cy + 2, iconColor);
                graphics.fill(cx + 1, cy - 3, cx + 2, cy + 3, iconColor);
            }
            case PAUSE -> {
                if (paused) {
                    // Play triangle >
                    graphics.fill(cx - 2, cy - 3, cx - 1, cy + 3, iconColor);
                    graphics.fill(cx - 1, cy - 2, cx, cy + 2, iconColor);
                    graphics.fill(cx, cy - 1, cx + 1, cy + 1, iconColor);
                    graphics.fill(cx + 1, cy, cx + 2, cy + 1, iconColor);
                } else {
                    // Pause bars ||
                    graphics.fill(cx - 3, cy - 3, cx - 1, cy + 3, iconColor);
                    graphics.fill(cx + 1, cy - 3, cx + 3, cy + 3, iconColor);
                }
            }
            case NEXT -> {
                // Skip-next icon: >|
                graphics.fill(cx - 2, cy - 3, cx - 1, cy + 3, iconColor);
                graphics.fill(cx - 1, cy - 2, cx, cy + 2, iconColor);
                graphics.fill(cx, cy - 1, cx + 1, cy + 1, iconColor);
                graphics.fill(cx + 2, cy - 3, cx + 3, cy + 3, iconColor);
            }
            case BROWSE -> {
                // Menu/list icon (3 crisp horizontal bars)
                graphics.fill(cx - 3, cy - 3, cx + 3, cy - 2, iconColor);
                graphics.fill(cx - 3, cy - 1, cx + 3, cy, iconColor);
                graphics.fill(cx - 3, cy + 1, cx + 3, cy + 2, iconColor);
            }
        }
    }

    private static Component getControlTooltip(ControlAction action, boolean paused) {
        return switch (action) {
            case PREV -> Component.translatable("gui.tips_reborn.controls.previous");
            case PAUSE -> Component.translatable(paused
                    ? "gui.tips_reborn.controls.resume"
                    : "gui.tips_reborn.controls.pause");
            case NEXT -> Component.translatable("gui.tips_reborn.controls.next");
            case BROWSE -> Component.translatable("gui.tips_reborn.controls.browse");
        };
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
        this.lastHoverControlsVisible = false;
        this.lastEligible = List.of();
    }

    private static int withAlpha(int rgb, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
