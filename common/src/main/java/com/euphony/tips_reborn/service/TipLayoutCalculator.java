package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.TipAnchor;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

public final class TipLayoutCalculator {
    public static final int DEFAULT_MARGIN = 6;
    public static final int CARD_PADDING_X = 8;
    public static final int CARD_PADDING_Y = 6;
    public static final int TITLE_BODY_GAP = 4;
    public static final int PROGRESS_BAR_HEIGHT = 2;
    public static final int PROGRESS_BAR_GAP = 4;
    public static final int CONTROL_BUTTON_SIZE = 12;
    public static final int CONTROL_BUTTON_GAP = 3;
    public static final int HEADER_CONTROLS_GAP = 6;

    private static final int MIN_CARD_WIDTH = 80;
    private static final int MIN_TEXT_WIDTH = 40;

    private TipLayoutCalculator() {
    }

    public record Rect(int x, int y, int width, int height) {
        public int right() {
            return x + width;
        }

        public int bottom() {
            return y + height;
        }

        public boolean contains(double mx, double my) {
            return width > 0 && height > 0
                    && mx >= x && mx < x + width
                    && my >= y && my < y + height;
        }
    }

    public enum ControlAction {
        PREV,
        PAUSE,
        NEXT,
        BROWSE
    }

    public record LayoutResult(
            Rect cardRect,
            int titleX,
            int titleY,
            int textX,
            int textY,
            Rect progressBarRect,
            Map<ControlAction, Rect> controlRects
    ) {
        public LayoutResult {
            controlRects = controlRects == null ? Map.of() : Collections.unmodifiableMap(controlRects);
        }

        public boolean isPointInsideCard(double mx, double my) {
            return cardRect.contains(mx, my);
        }

        public Optional<ControlAction> hitTestControl(double mx, double my) {
            for (Map.Entry<ControlAction, Rect> entry : controlRects.entrySet()) {
                if (entry.getValue().contains(mx, my)) {
                    return Optional.of(entry.getKey());
                }
            }
            return Optional.empty();
        }
    }

    public static int computeMaxTextWidth(int screenWidth, float maxWidthPercent) {
        int maxCardWidth = computeMaxCardWidth(screenWidth, maxWidthPercent);
        return Math.max(MIN_TEXT_WIDTH, maxCardWidth - CARD_PADDING_X * 2);
    }

    public static int computeMaxTitleWidth(int maxTextWidth, boolean showHoverControls) {
        int controlsReserve = showHoverControls
                ? (computeControlsRowWidth() + HEADER_CONTROLS_GAP)
                : 0;
        return Math.max(MIN_TEXT_WIDTH, maxTextWidth - controlsReserve);
    }

    /**
     * Computes a fixed-position card layout (e.g. for the Tip Browser preview pane)
     * reusing the same padding, header, and progress bar geometry as the in-game overlay.
     */
    public static LayoutResult calculateAt(
            int x,
            int y,
            int cardWidth,
            int titleHeight,
            int textHeight,
            boolean showProgressBar
    ) {
        int safeCardWidth = Math.max(MIN_CARD_WIDTH, cardWidth);
        int safeTitleHeight = Math.max(0, titleHeight);
        int safeTextHeight = Math.max(0, textHeight);
        return buildLayoutResult(x, y, safeCardWidth, safeTitleHeight, safeTextHeight, showProgressBar, false);
    }

    public static LayoutResult calculate(
            int screenWidth,
            int screenHeight,
            TipAnchor anchor,
            int offsetX,
            int offsetY,
            float maxWidthPercent,
            int titleWidth,
            int titleHeight,
            int textWidth,
            int textHeight,
            boolean showProgressBar,
            boolean showHoverControls
    ) {
        TipAnchor effectiveAnchor = anchor == null ? TipAnchor.BOTTOM_LEFT : anchor;
        int safeScreenWidth = Math.max(1, screenWidth);
        int safeScreenHeight = Math.max(1, screenHeight);
        int safeTitleWidth = Math.max(0, titleWidth);
        int safeTitleHeight = Math.max(0, titleHeight);
        int safeTextWidth = Math.max(0, textWidth);
        int safeTextHeight = Math.max(0, textHeight);

        int controlsRowWidth = showHoverControls ? computeControlsRowWidth() : 0;

        int headerWidth = safeTitleWidth;
        if (showHoverControls) {
            headerWidth = safeTitleWidth > 0
                    ? safeTitleWidth + HEADER_CONTROLS_GAP + controlsRowWidth
                    : controlsRowWidth;
        }

        int maxCardWidth = computeMaxCardWidth(safeScreenWidth, maxWidthPercent);
        int desiredCardWidth = Math.max(MIN_CARD_WIDTH, Math.max(safeTextWidth, headerWidth) + CARD_PADDING_X * 2);
        int cardWidth = Math.min(maxCardWidth, desiredCardWidth);

        int headerHeight = Math.max(safeTitleHeight, showHoverControls ? CONTROL_BUTTON_SIZE : 0);
        int bodyGap = (headerHeight > 0 && safeTextHeight > 0) ? TITLE_BODY_GAP : 0;
        int progressSectionHeight = showProgressBar ? (PROGRESS_BAR_GAP + PROGRESS_BAR_HEIGHT) : 0;
        int cardHeight = CARD_PADDING_Y * 2 + headerHeight + bodyGap + safeTextHeight + progressSectionHeight;

        int x = switch (effectiveAnchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> offsetX;
            case TOP_CENTER, MIDDLE_CENTER, BOTTOM_CENTER -> (safeScreenWidth - cardWidth) / 2 + offsetX;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> safeScreenWidth - cardWidth - offsetX;
        };

        int y = switch (effectiveAnchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> offsetY;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT -> (safeScreenHeight - cardHeight) / 2 + offsetY;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> safeScreenHeight - cardHeight - offsetY;
        };

        int minX = Math.min(DEFAULT_MARGIN, Math.max(0, safeScreenWidth - cardWidth));
        int maxX = Math.max(minX, safeScreenWidth - DEFAULT_MARGIN - cardWidth);
        x = clamp(x, minX, maxX);

        int minY = Math.min(DEFAULT_MARGIN, Math.max(0, safeScreenHeight - cardHeight));
        int maxY = Math.max(minY, safeScreenHeight - DEFAULT_MARGIN - cardHeight);
        y = clamp(y, minY, maxY);

        return buildLayoutResult(x, y, cardWidth, safeTitleHeight, safeTextHeight, showProgressBar, showHoverControls);
    }

    private static LayoutResult buildLayoutResult(
            int x,
            int y,
            int cardWidth,
            int safeTitleHeight,
            int safeTextHeight,
            boolean showProgressBar,
            boolean showHoverControls
    ) {
        int controlsRowWidth = showHoverControls ? computeControlsRowWidth() : 0;
        int headerHeight = Math.max(safeTitleHeight, showHoverControls ? CONTROL_BUTTON_SIZE : 0);
        int bodyGap = (headerHeight > 0 && safeTextHeight > 0) ? TITLE_BODY_GAP : 0;
        int progressSectionHeight = showProgressBar ? (PROGRESS_BAR_GAP + PROGRESS_BAR_HEIGHT) : 0;
        int cardHeight = CARD_PADDING_Y * 2 + headerHeight + bodyGap + safeTextHeight + progressSectionHeight;

        Rect cardRect = new Rect(x, y, cardWidth, cardHeight);
        int titleX = x + CARD_PADDING_X;
        int titleY = y + CARD_PADDING_Y + Math.max(0, (headerHeight - safeTitleHeight) / 2);
        int textX = x + CARD_PADDING_X;
        int textY = y + CARD_PADDING_Y + headerHeight + bodyGap;

        Rect progressBarRect = showProgressBar
                ? new Rect(
                x + CARD_PADDING_X,
                y + cardHeight - CARD_PADDING_Y - PROGRESS_BAR_HEIGHT,
                Math.max(1, cardWidth - CARD_PADDING_X * 2),
                PROGRESS_BAR_HEIGHT
        )
                : new Rect(x + CARD_PADDING_X, y + cardHeight - CARD_PADDING_Y, 0, 0);

        Map<ControlAction, Rect> controlRects;
        if (showHoverControls) {
            Map<ControlAction, Rect> map = new EnumMap<>(ControlAction.class);
            int controlY = y + CARD_PADDING_Y + Math.max(0, (headerHeight - CONTROL_BUTTON_SIZE) / 2);
            int startX = x + cardWidth - CARD_PADDING_X - controlsRowWidth;
            int cursorX = Math.max(x + CARD_PADDING_X, startX);
            for (ControlAction action : ControlAction.values()) {
                map.put(action, new Rect(cursorX, controlY, CONTROL_BUTTON_SIZE, CONTROL_BUTTON_SIZE));
                cursorX += CONTROL_BUTTON_SIZE + CONTROL_BUTTON_GAP;
            }
            controlRects = map;
        } else {
            controlRects = Map.of();
        }

        return new LayoutResult(cardRect, titleX, titleY, textX, textY, progressBarRect, controlRects);
    }

    private static int computeControlsRowWidth() {
        return ControlAction.values().length * CONTROL_BUTTON_SIZE
                + (ControlAction.values().length - 1) * CONTROL_BUTTON_GAP;
    }

    private static int computeMaxCardWidth(int screenWidth, float maxWidthPercent) {
        float pct = Float.isFinite(maxWidthPercent)
                ? Math.max(TipsRebornConfig.MIN_MAX_WIDTH_PERCENT,
                Math.min(TipsRebornConfig.MAX_MAX_WIDTH_PERCENT, maxWidthPercent))
                : TipsRebornConfig.DEFAULT_MAX_WIDTH_PERCENT;
        int available = Math.max(MIN_CARD_WIDTH, screenWidth - DEFAULT_MARGIN * 2);
        int pctWidth = Math.round(screenWidth * pct);
        return Math.max(Math.min(MIN_CARD_WIDTH, available), Math.min(available, pctWidth));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
