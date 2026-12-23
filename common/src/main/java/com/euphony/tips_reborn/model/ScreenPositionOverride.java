package com.euphony.tips_reborn.model;

import com.euphony.tips_reborn.config.TipsRebornConfig;

public record ScreenPositionOverride(TipAnchor anchor, int offsetX, int offsetY) {
    public ScreenPositionOverride {
        anchor = anchor == null ? TipAnchor.BOTTOM_LEFT : anchor;
        offsetX = clamp(offsetX, TipsRebornConfig.MIN_OFFSET, TipsRebornConfig.MAX_OFFSET);
        offsetY = clamp(offsetY, TipsRebornConfig.MIN_OFFSET, TipsRebornConfig.MAX_OFFSET);
    }

    public ScreenPositionOverride normalized() {
        return new ScreenPositionOverride(anchor, offsetX, offsetY);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
