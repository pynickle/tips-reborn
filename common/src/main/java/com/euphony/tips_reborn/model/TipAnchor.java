package com.euphony.tips_reborn.model;

public enum TipAnchor {
    TOP_LEFT(HorizontalAlignment.LEFT, VerticalAlignment.TOP, "TL"),
    TOP_CENTER(HorizontalAlignment.CENTER, VerticalAlignment.TOP, "TC"),
    TOP_RIGHT(HorizontalAlignment.RIGHT, VerticalAlignment.TOP, "TR"),
    MIDDLE_LEFT(HorizontalAlignment.LEFT, VerticalAlignment.MIDDLE, "ML"),
    MIDDLE_CENTER(HorizontalAlignment.CENTER, VerticalAlignment.MIDDLE, "MC"),
    MIDDLE_RIGHT(HorizontalAlignment.RIGHT, VerticalAlignment.MIDDLE, "MR"),
    BOTTOM_LEFT(HorizontalAlignment.LEFT, VerticalAlignment.BOTTOM, "BL"),
    BOTTOM_CENTER(HorizontalAlignment.CENTER, VerticalAlignment.BOTTOM, "BC"),
    BOTTOM_RIGHT(HorizontalAlignment.RIGHT, VerticalAlignment.BOTTOM, "BR");

    public enum HorizontalAlignment {
        LEFT,
        CENTER,
        RIGHT
    }

    public enum VerticalAlignment {
        TOP,
        MIDDLE,
        BOTTOM
    }

    private final HorizontalAlignment horizontal;
    private final VerticalAlignment vertical;
    private final String shortCode;

    TipAnchor(HorizontalAlignment horizontal, VerticalAlignment vertical, String shortCode) {
        this.horizontal = horizontal;
        this.vertical = vertical;
        this.shortCode = shortCode;
    }

    public HorizontalAlignment horizontal() {
        return horizontal;
    }

    public VerticalAlignment vertical() {
        return vertical;
    }

    public String shortCode() {
        return shortCode;
    }

    public static TipAnchor fromGrid(int row, int col) {
        int r = Math.max(0, Math.min(2, row));
        int c = Math.max(0, Math.min(2, col));
        return values()[r * 3 + c];
    }
}
