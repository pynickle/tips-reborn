package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.mixin.ScreenInvoker;
import com.euphony.tips_reborn.service.TipLayoutCalculator.ControlAction;
import com.euphony.tips_reborn.service.TipLayoutCalculator.LayoutResult;
import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.Map;

/**
 * Stateless helper for rendering tip cards, hover controls, styled borders,
 * and safely handling clickable text component events across {@link TipRenderer}
 * and {@link com.euphony.tips_reborn.client.screen.TipBrowserScreen}.
 */
public final class TipCardRenderer {
    private TipCardRenderer() {
    }

    public static void renderCard(
            GuiGraphicsExtractor graphics,
            Font font,
            LayoutResult layout,
            List<FormattedCharSequence> titleLines,
            List<FormattedCharSequence> bodyLines,
            int accentRgb,
            boolean showBackgroundCard,
            boolean showProgressBar,
            float progress,
            float controlsAlpha,
            boolean paused,
            float alpha,
            int mouseX,
            int mouseY
    ) {
        float clampedAlpha = clampUnit(alpha);
        Rect card = layout.cardRect();
        float renderScale = layout.renderScale();
        float textScale = layout.textScale();
        int localW = layout.localCardWidth();
        int localH = layout.localCardHeight();
        int accent = accentRgb & 0xFFFFFF;

        graphics.pose().pushMatrix();
        graphics.pose().translate(card.x(), card.y());
        if (Math.abs(renderScale - 1.0f) > 1e-4f) {
            graphics.pose().scale(renderScale, renderScale);
        }

        if (showBackgroundCard) {
            int bgColor = withAlpha(0x12141A, Math.round(0xCC * clampedAlpha));
            int borderColor = withAlpha(0x363D4E, Math.round(0xAA * clampedAlpha));
            int accentBarColor = withAlpha(accent, Math.round(0xEE * clampedAlpha));

            graphics.fill(0, 0, localW, localH, bgColor);
            graphics.outline(0, 0, localW, localH, borderColor);
            // 2px left category accent bar
            graphics.fill(0, 0, 2, localH, accentBarColor);
        }

        int textAlpha = Math.max(8, Math.round(0xFF * clampedAlpha));
        int titleDefaultColor = withAlpha(accent, textAlpha);
        int bodyDefaultColor = withAlpha(0xEAECEF, textAlpha);

        if (titleLines != null && !titleLines.isEmpty()) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(layout.localTitleX(), layout.localTitleY());
            if (Math.abs(textScale - 1.0f) > 1e-4f) {
                graphics.pose().scale(textScale, textScale);
            }
            int yCursor = 0;
            for (FormattedCharSequence line : titleLines) {
                graphics.text(font, line, 0, yCursor, titleDefaultColor, true);
                yCursor += font.lineHeight;
            }
            graphics.pose().popMatrix();
        }

        if (bodyLines != null && !bodyLines.isEmpty()) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(layout.localTextX(), layout.localTextY());
            if (Math.abs(textScale - 1.0f) > 1e-4f) {
                graphics.pose().scale(textScale, textScale);
            }
            int yCursor = 0;
            for (FormattedCharSequence line : bodyLines) {
                graphics.text(font, line, 0, yCursor, bodyDefaultColor, true);
                yCursor += font.lineHeight;
            }
            graphics.pose().popMatrix();
        }

        Rect localBar = layout.localProgressBarRect();
        if (showProgressBar && localBar.width() > 0 && localBar.height() > 0) {
            int trackColor = withAlpha(0x232834, Math.round(0x99 * clampedAlpha));
            int fillColor = withAlpha(accent, Math.round(0xDD * clampedAlpha));
            graphics.fill(localBar.x(), localBar.y(), localBar.right(), localBar.bottom(), trackColor);
            float remainingFraction = 1.0f - clampUnit(progress);
            int fillWidth = Math.round(localBar.width() * remainingFraction);
            if (fillWidth > 0) {
                graphics.fill(localBar.x(), localBar.y(), localBar.x() + fillWidth, localBar.bottom(), fillColor);
            }
        }

        float effectiveControlsAlpha = clampUnit(controlsAlpha) * clampedAlpha;
        if (effectiveControlsAlpha > 0.02f && !layout.localControlRects().isEmpty()) {
            for (Map.Entry<ControlAction, Rect> entry : layout.localControlRects().entrySet()) {
                ControlAction action = entry.getKey();
                Rect localRect = entry.getValue();
                Rect screenRect = layout.controlRects().get(action);
                boolean hovered = screenRect != null && screenRect.contains(mouseX, mouseY);
                renderControlButton(graphics, action, localRect, hovered, paused, accent, effectiveControlsAlpha);
            }
        }

        graphics.pose().popMatrix();
    }

    public static Style findClickedStyle(
            Font font,
            LayoutResult layout,
            List<FormattedCharSequence> titleLines,
            List<FormattedCharSequence> bodyLines,
            double mouseX,
            double mouseY
    ) {
        if (font == null || layout == null) {
            return null;
        }
        Style clicked = findClickedStyleAtLocal(
                font,
                titleLines,
                layout.toTitleLocalX(mouseX),
                layout.toTitleLocalY(mouseY)
        );
        if (clicked != null) {
            return clicked;
        }
        return findClickedStyleAtLocal(
                font,
                bodyLines,
                layout.toBodyLocalX(mouseX),
                layout.toBodyLocalY(mouseY)
        );
    }

    public static Style findClickedStyle(
            Font font,
            List<FormattedCharSequence> lines,
            int startX,
            int startY,
            double mouseX,
            double mouseY
    ) {
        return findClickedStyleAtLocal(font, lines, mouseX - startX, mouseY - startY);
    }

    private static Style findClickedStyleAtLocal(
            Font font,
            List<FormattedCharSequence> lines,
            double textLocalX,
            double textLocalY
    ) {
        if (font == null || lines == null || lines.isEmpty() || textLocalX < 0.0 || textLocalY < 0.0) {
            return null;
        }
        int lineIndex = (int) Math.floor(textLocalY / font.lineHeight);
        if (lineIndex < 0 || lineIndex >= lines.size()) {
            return null;
        }
        int relX = (int) Math.floor(textLocalX);
        int relY = (int) Math.floor(textLocalY - lineIndex * (double) font.lineHeight);
        ActiveTextCollector.ClickableStyleFinder finder = new ActiveTextCollector.ClickableStyleFinder(font, relX, relY);
        finder.accept(0, 0, lines.get(lineIndex));
        return finder.result();
    }

    /**
     * Delegates a text component click to vanilla {@link Screen} click handlers safely,
     * preventing crashes when in-world events (e.g. {@code run_command}) are clicked outside
     * an active world and returning the actual handled state so unhandled clicks pass through.
     */
    public static boolean handleComponentClickedSafely(Screen screen, Style clickedStyle) {
        if (screen == null || clickedStyle == null || clickedStyle.getClickEvent() == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return false;
        }
        ClickEvent event = clickedStyle.getClickEvent();
        return switch (event) {
            case ClickEvent.OpenUrl openUrl -> ScreenInvoker.tips_reborn$clickUrlAction(mc, screen, openUrl.uri());
            case ClickEvent.OpenFile ignored -> {
                ScreenInvoker.tips_reborn$defaultHandleClickEvent(event, mc, screen);
                yield true;
            }
            case ClickEvent.SuggestCommand ignored -> {
                ScreenInvoker.tips_reborn$defaultHandleClickEvent(event, mc, screen);
                yield true;
            }
            case ClickEvent.CopyToClipboard ignored -> {
                ScreenInvoker.tips_reborn$defaultHandleClickEvent(event, mc, screen);
                yield true;
            }
            case ClickEvent.RunCommand ignored -> {
                if (mc.player == null) {
                    yield false;
                }
                ScreenInvoker.tips_reborn$defaultHandleGameClickEvent(event, mc, screen);
                yield true;
            }
            case ClickEvent.ShowDialog ignored -> {
                if (mc.player == null) {
                    yield false;
                }
                ScreenInvoker.tips_reborn$defaultHandleGameClickEvent(event, mc, screen);
                yield true;
            }
            case ClickEvent.Custom ignored -> {
                if (mc.player == null) {
                    yield false;
                }
                ScreenInvoker.tips_reborn$defaultHandleGameClickEvent(event, mc, screen);
                yield true;
            }
            default -> false;
        };
    }

    public static int measureMaxLineWidth(Font font, List<FormattedCharSequence> lines) {
        int max = 0;
        for (FormattedCharSequence line : lines) {
            max = Math.max(max, font.width(line));
        }
        return max;
    }

    public static Component getControlTooltip(ControlAction action, boolean paused) {
        return switch (action) {
            case PREV -> Component.translatable("gui.tips_reborn.controls.previous");
            case PAUSE -> Component.translatable(paused
                    ? "gui.tips_reborn.controls.resume"
                    : "gui.tips_reborn.controls.pause");
            case NEXT -> Component.translatable("gui.tips_reborn.controls.next");
            case BROWSE -> Component.translatable("gui.tips_reborn.controls.browse");
        };
    }

    private static void renderControlButton(
            GuiGraphicsExtractor graphics,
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
        graphics.outline(rect.x(), rect.y(), rect.width(), rect.height(), border);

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

    private static float clampUnit(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static int withAlpha(int rgb, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
