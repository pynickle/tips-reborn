package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.service.TipLayoutCalculator.ControlAction;
import com.euphony.tips_reborn.service.TipLayoutCalculator.LayoutResult;
import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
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
            GuiGraphics graphics,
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
        int accent = accentRgb & 0xFFFFFF;

        if (showBackgroundCard) {
            int bgColor = withAlpha(0x12141A, Math.round(0xCC * clampedAlpha));
            int borderColor = withAlpha(0x363D4E, Math.round(0xAA * clampedAlpha));
            int accentBarColor = withAlpha(accent, Math.round(0xEE * clampedAlpha));

            graphics.fill(card.x(), card.y(), card.right(), card.bottom(), bgColor);
            graphics.renderOutline(card.x(), card.y(), card.width(), card.height(), borderColor);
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
            float remainingFraction = 1.0f - clampUnit(progress);
            int fillWidth = Math.round(bar.width() * remainingFraction);
            if (fillWidth > 0) {
                graphics.fill(bar.x(), bar.y(), bar.x() + fillWidth, bar.bottom(), fillColor);
            }
        }

        float effectiveControlsAlpha = clampUnit(controlsAlpha) * clampedAlpha;
        if (effectiveControlsAlpha > 0.02f && !layout.controlRects().isEmpty()) {
            for (Map.Entry<ControlAction, Rect> entry : layout.controlRects().entrySet()) {
                ControlAction action = entry.getKey();
                Rect rect = entry.getValue();
                boolean hovered = rect.contains(mouseX, mouseY);
                renderControlButton(graphics, action, rect, hovered, paused, accent, effectiveControlsAlpha);
            }
        }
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
        Style clicked = findClickedStyle(font, titleLines, layout.titleX(), layout.titleY(), mouseX, mouseY);
        if (clicked != null) {
            return clicked;
        }
        return findClickedStyle(font, bodyLines, layout.textX(), layout.textY(), mouseX, mouseY);
    }

    public static Style findClickedStyle(
            Font font,
            List<FormattedCharSequence> lines,
            int startX,
            int startY,
            double mouseX,
            double mouseY
    ) {
        if (font == null || lines == null || lines.isEmpty() || mouseX < startX || mouseY < startY) {
            return null;
        }
        int lineIndex = (int) Math.floor((mouseY - startY) / font.lineHeight);
        if (lineIndex < 0 || lineIndex >= lines.size()) {
            return null;
        }
        int relX = (int) Math.floor(mouseX - startX);
        return font.getSplitter().componentStyleAtWidth(lines.get(lineIndex), relX);
    }

    /**
     * Delegates a text component click to {@link Screen#handleComponentClicked(Style)} safely,
     * preventing crashes when {@code run_command} is clicked outside an active world and
     * returning the actual handled state so unhandled clicks pass through.
     */
    public static boolean handleComponentClickedSafely(Screen screen, Style clickedStyle) {
        if (screen == null || clickedStyle == null || clickedStyle.getClickEvent() == null) {
            return false;
        }
        ClickEvent event = clickedStyle.getClickEvent();
        if (event.getAction() == ClickEvent.Action.RUN_COMMAND) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.player == null) {
                return false;
            }
        }
        return screen.handleComponentClicked(clickedStyle);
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
        graphics.renderOutline(rect.x(), rect.y(), rect.width(), rect.height(), border);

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
