package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ScreenPositionOverride;
import com.euphony.tips_reborn.model.TipAnchor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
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
    public static final int OBSTACLE_CLEARANCE = 4;
    public static final float AVOIDANCE_SCALE_STEP = 0.05f;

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

        public boolean isEmpty() {
            return width <= 0 || height <= 0;
        }

        public boolean contains(double mx, double my) {
            return width > 0 && height > 0
                    && mx >= x && mx < x + width
                    && my >= y && my < y + height;
        }

        public Rect expand(int margin) {
            if (isEmpty() || margin <= 0) {
                return this;
            }
            return new Rect(x - margin, y - margin, width + margin * 2, height + margin * 2);
        }

        public boolean intersects(Rect other) {
            if (other == null || isEmpty() || other.isEmpty()) {
                return false;
            }
            return x < other.right() && right() > other.x()
                    && y < other.bottom() && bottom() > other.y();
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
            int localCardWidth,
            int localCardHeight,
            float renderScale,
            float textScale,
            int localTitleX,
            int localTitleY,
            int localTextX,
            int localTextY,
            Rect localProgressBarRect,
            Map<ControlAction, Rect> localControlRects,
            Map<ControlAction, Rect> controlRects
    ) {
        public LayoutResult {
            renderScale = (Float.isFinite(renderScale) && renderScale > 0.0f) ? renderScale : 1.0f;
            textScale = (Float.isFinite(textScale) && textScale > 0.0f) ? textScale : 1.0f;
            localControlRects = localControlRects == null ? Map.of() : Collections.unmodifiableMap(localControlRects);
            controlRects = controlRects == null ? Map.of() : Collections.unmodifiableMap(controlRects);
        }

        public int titleX() {
            return cardRect.x() + Math.round(localTitleX * renderScale);
        }

        public int titleY() {
            return cardRect.y() + Math.round(localTitleY * renderScale);
        }

        public int textX() {
            return cardRect.x() + Math.round(localTextX * renderScale);
        }

        public int textY() {
            return cardRect.y() + Math.round(localTextY * renderScale);
        }

        public Rect progressBarRect() {
            return toScreenRect(cardRect.x(), cardRect.y(), localProgressBarRect, renderScale);
        }

        public double toCardLocalX(double screenX) {
            return (screenX - cardRect.x()) / renderScale;
        }

        public double toCardLocalY(double screenY) {
            return (screenY - cardRect.y()) / renderScale;
        }

        public double toTextLocalX(double screenX, int originLocalX) {
            return (toCardLocalX(screenX) - originLocalX) / textScale;
        }

        public double toTextLocalY(double screenY, int originLocalY) {
            return (toCardLocalY(screenY) - originLocalY) / textScale;
        }

        public double toTitleLocalX(double screenX) {
            return toTextLocalX(screenX, localTitleX);
        }

        public double toTitleLocalY(double screenY) {
            return toTextLocalY(screenY, localTitleY);
        }

        public double toBodyLocalX(double screenX) {
            return toTextLocalX(screenX, localTextX);
        }

        public double toBodyLocalY(double screenY) {
            return toTextLocalY(screenY, localTextY);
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

    private record LocalCardGeometry(
            int localCardWidth,
            int localCardHeight,
            int localTitleX,
            int localTitleY,
            int localTextX,
            int localTextY,
            Rect localProgressBarRect,
            Map<ControlAction, Rect> localControlRects
    ) {
    }

    public static float sanitizeScale(float scale) {
        if (!Float.isFinite(scale)) {
            return 1.0f;
        }
        return Math.max(TipsRebornConfig.MIN_SCALE, Math.min(TipsRebornConfig.MAX_SCALE, scale));
    }

    public static float sanitizeMinAvoidanceScale(float minAvoidanceScale) {
        if (!Float.isFinite(minAvoidanceScale)) {
            return TipsRebornConfig.DEFAULT_MIN_AVOIDANCE_SCALE;
        }
        return Math.max(
                TipsRebornConfig.MIN_AVOIDANCE_SCALE_LOWER,
                Math.min(TipsRebornConfig.MIN_AVOIDANCE_SCALE_UPPER, minAvoidanceScale)
        );
    }

    public static List<ControlAction> resolveActiveControls(boolean showPlaybackControls, boolean showBrowserButton) {
        if (!showPlaybackControls && !showBrowserButton) {
            return List.of();
        }
        List<ControlAction> controls = new ArrayList<>(4);
        if (showPlaybackControls) {
            controls.add(ControlAction.PREV);
            controls.add(ControlAction.PAUSE);
            controls.add(ControlAction.NEXT);
        }
        if (showBrowserButton) {
            controls.add(ControlAction.BROWSE);
        }
        return List.copyOf(controls);
    }

    public static int computeLocalMaxCardWidth(int screenWidth, float maxWidthPercent, float cardScale) {
        float safeCardScale = sanitizeScale(cardScale);
        int baseMax = computeMaxCardWidth(screenWidth, maxWidthPercent);
        int available = Math.max(MIN_CARD_WIDTH, screenWidth - DEFAULT_MARGIN * 2);
        int maxUnscaledToFit = Math.max(MIN_CARD_WIDTH, (int) Math.floor(available / safeCardScale));
        return Math.min(baseMax, maxUnscaledToFit);
    }

    public static int computeMaxTextWidth(int screenWidth, float maxWidthPercent) {
        return computeMaxTextWidth(screenWidth, maxWidthPercent, 1.0f, 1.0f);
    }

    public static int computeMaxTextWidth(
            int screenWidth,
            float maxWidthPercent,
            float cardScale,
            float textScale
    ) {
        float safeTextScale = sanitizeScale(textScale);
        int localMaxCardWidth = computeLocalMaxCardWidth(screenWidth, maxWidthPercent, cardScale);
        int localMaxTextWidth = Math.max(MIN_TEXT_WIDTH, localMaxCardWidth - CARD_PADDING_X * 2);
        return Math.max(MIN_TEXT_WIDTH, (int) Math.floor(localMaxTextWidth / safeTextScale));
    }

    public static int computeMaxTitleWidth(
            int localMaxTextWidth,
            boolean showPlaybackControls,
            boolean showBrowserButton
    ) {
        List<ControlAction> activeControls = resolveActiveControls(showPlaybackControls, showBrowserButton);
        int controlsReserve = activeControls.isEmpty()
                ? 0
                : (computeControlsRowWidth(activeControls.size()) + HEADER_CONTROLS_GAP);
        return Math.max(MIN_TEXT_WIDTH, localMaxTextWidth - controlsReserve);
    }

    public static int computeMaxTitleWidth(
            int screenWidth,
            float maxWidthPercent,
            float cardScale,
            float textScale,
            boolean showPlaybackControls,
            boolean showBrowserButton
    ) {
        float safeTextScale = sanitizeScale(textScale);
        int localMaxCardWidth = computeLocalMaxCardWidth(screenWidth, maxWidthPercent, cardScale);
        int localMaxTextWidth = Math.max(MIN_TEXT_WIDTH, localMaxCardWidth - CARD_PADDING_X * 2);
        int localMaxTitleWidth = computeMaxTitleWidth(localMaxTextWidth, showPlaybackControls, showBrowserButton);
        return Math.max(MIN_TEXT_WIDTH, (int) Math.floor(localMaxTitleWidth / safeTextScale));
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
        LocalCardGeometry local = buildLocalGeometry(
                safeCardWidth,
                safeTitleHeight,
                safeTextHeight,
                showProgressBar,
                List.of()
        );
        return materializeLayout(x, y, local, 1.0f, 1.0f);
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
            boolean showPlaybackControls,
            boolean showBrowserButton
    ) {
        return calculate(
                screenWidth,
                screenHeight,
                anchor,
                offsetX,
                offsetY,
                maxWidthPercent,
                1.0f,
                1.0f,
                titleWidth,
                titleHeight,
                textWidth,
                textHeight,
                showProgressBar,
                showPlaybackControls,
                showBrowserButton
        );
    }

    public static LayoutResult calculate(
            int screenWidth,
            int screenHeight,
            TipAnchor anchor,
            int offsetX,
            int offsetY,
            float maxWidthPercent,
            float cardScale,
            float textScale,
            int rawTitleWidth,
            int rawTitleHeight,
            int rawTextWidth,
            int rawTextHeight,
            boolean showProgressBar,
            boolean showPlaybackControls,
            boolean showBrowserButton
    ) {
        return calculateAvoidingObstacles(
                screenWidth,
                screenHeight,
                anchor,
                offsetX,
                offsetY,
                maxWidthPercent,
                cardScale,
                textScale,
                rawTitleWidth,
                rawTitleHeight,
                rawTextWidth,
                rawTextHeight,
                showProgressBar,
                showPlaybackControls,
                showBrowserButton,
                TipsRebornConfig.DEFAULT_MIN_AVOIDANCE_SCALE,
                List.of()
        ).orElseThrow();
    }

    /**
     * Computes card layout at the user's exact {@code anchor} while avoiding visible screen widgets:
     * <ol>
     *     <li>Evaluate at {@code avoidanceScale = 1.0f}. If zero intersection with all padded obstacles, return immediately.</li>
     *     <li>Step down {@code avoidanceScale} in {@code 0.05f} increments down to {@code minAvoidanceScale}
     *         (always testing {@code minAvoidanceScale} itself last) and return the largest scale with zero intersection.</li>
     *     <li>If even {@code minAvoidanceScale} still intersects an obstacle, return {@link Optional#empty()} so the tip is hidden
     *         instead of overlapping buttons or jumping corners.</li>
     * </ol>
     */
    public static Optional<LayoutResult> calculateAvoidingObstacles(
            int screenWidth,
            int screenHeight,
            TipAnchor anchor,
            int offsetX,
            int offsetY,
            float maxWidthPercent,
            float cardScale,
            float textScale,
            int rawTitleWidth,
            int rawTitleHeight,
            int rawTextWidth,
            int rawTextHeight,
            boolean showProgressBar,
            boolean showPlaybackControls,
            boolean showBrowserButton,
            float minAvoidanceScale,
            List<Rect> obstacles
    ) {
        TipAnchor effectiveAnchor = anchor == null ? TipAnchor.BOTTOM_LEFT : anchor;
        int safeScreenWidth = Math.max(1, screenWidth);
        int safeScreenHeight = Math.max(1, screenHeight);
        float safeCardScale = sanitizeScale(cardScale);
        float safeTextScale = sanitizeScale(textScale);
        float safeMinAvoidance = sanitizeMinAvoidanceScale(minAvoidanceScale);

        int scaledTitleWidth = (int) Math.ceil(Math.max(0, rawTitleWidth) * safeTextScale);
        int scaledTitleHeight = (int) Math.ceil(Math.max(0, rawTitleHeight) * safeTextScale);
        int scaledTextWidth = (int) Math.ceil(Math.max(0, rawTextWidth) * safeTextScale);
        int scaledTextHeight = (int) Math.ceil(Math.max(0, rawTextHeight) * safeTextScale);

        List<ControlAction> activeControls = resolveActiveControls(showPlaybackControls, showBrowserButton);
        boolean hasControls = !activeControls.isEmpty();
        int controlsRowWidth = computeControlsRowWidth(activeControls.size());

        int headerWidth = scaledTitleWidth;
        if (hasControls) {
            headerWidth = scaledTitleWidth > 0
                    ? scaledTitleWidth + HEADER_CONTROLS_GAP + controlsRowWidth
                    : controlsRowWidth;
        }

        int localMaxCardWidth = computeLocalMaxCardWidth(safeScreenWidth, maxWidthPercent, safeCardScale);
        int desiredCardWidth = Math.max(MIN_CARD_WIDTH, Math.max(scaledTextWidth, headerWidth) + CARD_PADDING_X * 2);
        int localCardWidth = Math.min(localMaxCardWidth, desiredCardWidth);

        LocalCardGeometry local = buildLocalGeometry(
                localCardWidth,
                scaledTitleHeight,
                scaledTextHeight,
                showProgressBar,
                activeControls
        );

        List<Rect> paddedObstacles = padNonEmptyObstacles(obstacles);
        if (paddedObstacles.isEmpty()) {
            return Optional.of(placeAtAnchor(
                    safeScreenWidth,
                    safeScreenHeight,
                    effectiveAnchor,
                    offsetX,
                    offsetY,
                    local,
                    safeCardScale,
                    safeTextScale
            ));
        }

        for (int step = 0; ; step++) {
            float avoidanceScale = Math.max(safeMinAvoidance, 1.0f - step * AVOIDANCE_SCALE_STEP);
            LayoutResult candidate = placeAtAnchor(
                    safeScreenWidth,
                    safeScreenHeight,
                    effectiveAnchor,
                    offsetX,
                    offsetY,
                    local,
                    safeCardScale * avoidanceScale,
                    safeTextScale
            );
            if (!intersectsAny(candidate.cardRect(), paddedObstacles)) {
                return Optional.of(candidate);
            }
            if (avoidanceScale <= safeMinAvoidance + 1e-4f) {
                break;
            }
        }

        return Optional.empty();
    }

    /**
     * Inverse of {@code placeAtAnchor}: converts a screen-space card top-left position and size
     * into the most natural {@link TipAnchor} (based on screen thirds) and matching clamped offsets.
     */
    public static ScreenPositionOverride fromCardPosition(
            int screenWidth,
            int screenHeight,
            int cardX,
            int cardY,
            int cardWidth,
            int cardHeight
    ) {
        int safeScreenWidth = Math.max(1, screenWidth);
        int safeScreenHeight = Math.max(1, screenHeight);
        int safeCardWidth = Math.max(1, cardWidth);
        int safeCardHeight = Math.max(1, cardHeight);

        double centerX = cardX + safeCardWidth / 2.0;
        double centerY = cardY + safeCardHeight / 2.0;

        int col;
        if (centerX < safeScreenWidth / 3.0) {
            col = 0;
        } else if (centerX > safeScreenWidth * 2.0 / 3.0) {
            col = 2;
        } else {
            col = 1;
        }

        int row;
        if (centerY < safeScreenHeight / 3.0) {
            row = 0;
        } else if (centerY > safeScreenHeight * 2.0 / 3.0) {
            row = 2;
        } else {
            row = 1;
        }

        TipAnchor anchor = switch (row * 3 + col) {
            case 0 -> TipAnchor.TOP_LEFT;
            case 1 -> TipAnchor.TOP_CENTER;
            case 2 -> TipAnchor.TOP_RIGHT;
            case 3 -> TipAnchor.MIDDLE_LEFT;
            case 4 -> TipAnchor.MIDDLE_CENTER;
            case 5 -> TipAnchor.MIDDLE_RIGHT;
            case 6 -> TipAnchor.BOTTOM_LEFT;
            case 7 -> TipAnchor.BOTTOM_CENTER;
            default -> TipAnchor.BOTTOM_RIGHT;
        };

        int offsetX = switch (anchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> cardX;
            case TOP_CENTER, MIDDLE_CENTER, BOTTOM_CENTER -> cardX - (safeScreenWidth - safeCardWidth) / 2;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> safeScreenWidth - safeCardWidth - cardX;
        };

        int offsetY = switch (anchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> cardY;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT -> cardY - (safeScreenHeight - safeCardHeight) / 2;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> safeScreenHeight - safeCardHeight - cardY;
        };

        return new ScreenPositionOverride(anchor, offsetX, offsetY);
    }

    private static LayoutResult placeAtAnchor(
            int screenWidth,
            int screenHeight,
            TipAnchor anchor,
            int offsetX,
            int offsetY,
            LocalCardGeometry local,
            float renderScale,
            float textScale
    ) {
        int cardWidth = Math.max(1, (int) Math.ceil(local.localCardWidth() * renderScale));
        int cardHeight = Math.max(1, (int) Math.ceil(local.localCardHeight() * renderScale));

        int x = switch (anchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> offsetX;
            case TOP_CENTER, MIDDLE_CENTER, BOTTOM_CENTER -> (screenWidth - cardWidth) / 2 + offsetX;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> screenWidth - cardWidth - offsetX;
        };

        int y = switch (anchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> offsetY;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT -> (screenHeight - cardHeight) / 2 + offsetY;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> screenHeight - cardHeight - offsetY;
        };

        int minX = Math.min(DEFAULT_MARGIN, Math.max(0, screenWidth - cardWidth));
        int maxX = Math.max(minX, screenWidth - DEFAULT_MARGIN - cardWidth);
        x = clamp(x, minX, maxX);

        int minY = Math.min(DEFAULT_MARGIN, Math.max(0, screenHeight - cardHeight));
        int maxY = Math.max(minY, screenHeight - DEFAULT_MARGIN - cardHeight);
        y = clamp(y, minY, maxY);

        return materializeLayout(x, y, local, renderScale, textScale);
    }

    private static LocalCardGeometry buildLocalGeometry(
            int localCardWidth,
            int scaledTitleHeight,
            int scaledTextHeight,
            boolean showProgressBar,
            List<ControlAction> activeControls
    ) {
        boolean hasControls = !activeControls.isEmpty();
        int controlsRowWidth = computeControlsRowWidth(activeControls.size());
        int headerHeight = Math.max(scaledTitleHeight, hasControls ? CONTROL_BUTTON_SIZE : 0);
        int bodyGap = (headerHeight > 0 && scaledTextHeight > 0) ? TITLE_BODY_GAP : 0;
        int progressSectionHeight = showProgressBar ? (PROGRESS_BAR_GAP + PROGRESS_BAR_HEIGHT) : 0;
        int localCardHeight = CARD_PADDING_Y * 2 + headerHeight + bodyGap + scaledTextHeight + progressSectionHeight;

        int localTitleX = CARD_PADDING_X;
        int localTitleY = CARD_PADDING_Y + Math.max(0, (headerHeight - scaledTitleHeight) / 2);
        int localTextX = CARD_PADDING_X;
        int localTextY = CARD_PADDING_Y + headerHeight + bodyGap;

        Rect localProgressBarRect = showProgressBar
                ? new Rect(
                CARD_PADDING_X,
                localCardHeight - CARD_PADDING_Y - PROGRESS_BAR_HEIGHT,
                Math.max(1, localCardWidth - CARD_PADDING_X * 2),
                PROGRESS_BAR_HEIGHT
        )
                : new Rect(CARD_PADDING_X, localCardHeight - CARD_PADDING_Y, 0, 0);

        Map<ControlAction, Rect> localControlRects;
        if (hasControls) {
            Map<ControlAction, Rect> map = new EnumMap<>(ControlAction.class);
            int controlY = CARD_PADDING_Y + Math.max(0, (headerHeight - CONTROL_BUTTON_SIZE) / 2);
            int startX = localCardWidth - CARD_PADDING_X - controlsRowWidth;
            int cursorX = Math.max(CARD_PADDING_X, startX);
            for (ControlAction action : activeControls) {
                map.put(action, new Rect(cursorX, controlY, CONTROL_BUTTON_SIZE, CONTROL_BUTTON_SIZE));
                cursorX += CONTROL_BUTTON_SIZE + CONTROL_BUTTON_GAP;
            }
            localControlRects = map;
        } else {
            localControlRects = Map.of();
        }

        return new LocalCardGeometry(
                localCardWidth,
                localCardHeight,
                localTitleX,
                localTitleY,
                localTextX,
                localTextY,
                localProgressBarRect,
                localControlRects
        );
    }

    private static LayoutResult materializeLayout(
            int screenX,
            int screenY,
            LocalCardGeometry local,
            float renderScale,
            float textScale
    ) {
        int screenWidth = Math.max(1, (int) Math.ceil(local.localCardWidth() * renderScale));
        int screenHeight = Math.max(1, (int) Math.ceil(local.localCardHeight() * renderScale));
        Rect cardRect = new Rect(screenX, screenY, screenWidth, screenHeight);

        Map<ControlAction, Rect> screenControlRects;
        if (local.localControlRects().isEmpty()) {
            screenControlRects = Map.of();
        } else {
            Map<ControlAction, Rect> map = new EnumMap<>(ControlAction.class);
            for (Map.Entry<ControlAction, Rect> entry : local.localControlRects().entrySet()) {
                map.put(entry.getKey(), toScreenRect(screenX, screenY, entry.getValue(), renderScale));
            }
            screenControlRects = map;
        }

        return new LayoutResult(
                cardRect,
                local.localCardWidth(),
                local.localCardHeight(),
                renderScale,
                textScale,
                local.localTitleX(),
                local.localTitleY(),
                local.localTextX(),
                local.localTextY(),
                local.localProgressBarRect(),
                local.localControlRects(),
                screenControlRects
        );
    }

    private static Rect toScreenRect(int originX, int originY, Rect local, float renderScale) {
        if (local == null || local.isEmpty()) {
            return new Rect(originX, originY, 0, 0);
        }
        int sx = originX + (int) Math.floor(local.x() * renderScale);
        int sy = originY + (int) Math.floor(local.y() * renderScale);
        int sr = originX + (int) Math.ceil(local.right() * renderScale);
        int sb = originY + (int) Math.ceil(local.bottom() * renderScale);
        return new Rect(sx, sy, Math.max(1, sr - sx), Math.max(1, sb - sy));
    }

    private static boolean intersectsAny(Rect card, List<Rect> obstacles) {
        for (Rect obstacle : obstacles) {
            if (card.intersects(obstacle)) {
                return true;
            }
        }
        return false;
    }

    private static List<Rect> padNonEmptyObstacles(List<Rect> obstacles) {
        if (obstacles == null || obstacles.isEmpty()) {
            return List.of();
        }
        List<Rect> padded = new ArrayList<>(obstacles.size());
        for (Rect r : obstacles) {
            if (r != null && !r.isEmpty()) {
                padded.add(r.expand(OBSTACLE_CLEARANCE));
            }
        }
        return padded;
    }

    private static int computeControlsRowWidth(int count) {
        if (count <= 0) {
            return 0;
        }
        return count * CONTROL_BUTTON_SIZE + (count - 1) * CONTROL_BUTTON_GAP;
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
