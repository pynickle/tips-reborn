package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.model.TipAnchor;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TipLayoutCalculatorTest {

    @Test
    void positionsCardCorrectlyForAllNineAnchors() {
        int sw = 1000;
        int sh = 600;
        int offX = 20;
        int offY = 15;

        TipLayoutCalculator.LayoutResult topLeft = calc(sw, sh, TipAnchor.TOP_LEFT, offX, offY);
        assertEquals(offX, topLeft.cardRect().x());
        assertEquals(offY, topLeft.cardRect().y());

        TipLayoutCalculator.LayoutResult topCenter = calc(sw, sh, TipAnchor.TOP_CENTER, 0, offY);
        assertEquals((sw - topCenter.cardRect().width()) / 2, topCenter.cardRect().x());
        assertEquals(offY, topCenter.cardRect().y());

        TipLayoutCalculator.LayoutResult topRight = calc(sw, sh, TipAnchor.TOP_RIGHT, offX, offY);
        assertEquals(sw - topRight.cardRect().width() - offX, topRight.cardRect().x());
        assertEquals(offY, topRight.cardRect().y());

        TipLayoutCalculator.LayoutResult midLeft = calc(sw, sh, TipAnchor.MIDDLE_LEFT, offX, 0);
        assertEquals(offX, midLeft.cardRect().x());
        assertEquals((sh - midLeft.cardRect().height()) / 2, midLeft.cardRect().y());

        TipLayoutCalculator.LayoutResult midCenter = calc(sw, sh, TipAnchor.MIDDLE_CENTER, 0, 0);
        assertEquals((sw - midCenter.cardRect().width()) / 2, midCenter.cardRect().x());
        assertEquals((sh - midCenter.cardRect().height()) / 2, midCenter.cardRect().y());

        TipLayoutCalculator.LayoutResult midRight = calc(sw, sh, TipAnchor.MIDDLE_RIGHT, offX, 0);
        assertEquals(sw - midRight.cardRect().width() - offX, midRight.cardRect().x());
        assertEquals((sh - midRight.cardRect().height()) / 2, midRight.cardRect().y());

        TipLayoutCalculator.LayoutResult botLeft = calc(sw, sh, TipAnchor.BOTTOM_LEFT, offX, offY);
        assertEquals(offX, botLeft.cardRect().x());
        assertEquals(sh - botLeft.cardRect().height() - offY, botLeft.cardRect().y());

        TipLayoutCalculator.LayoutResult botCenter = calc(sw, sh, TipAnchor.BOTTOM_CENTER, 0, offY);
        assertEquals((sw - botCenter.cardRect().width()) / 2, botCenter.cardRect().x());
        assertEquals(sh - botCenter.cardRect().height() - offY, botCenter.cardRect().y());

        TipLayoutCalculator.LayoutResult botRight = calc(sw, sh, TipAnchor.BOTTOM_RIGHT, offX, offY);
        assertEquals(sw - botRight.cardRect().width() - offX, botRight.cardRect().x());
        assertEquals(sh - botRight.cardRect().height() - offY, botRight.cardRect().y());
    }

    @Test
    void clampsCardSafelyInsideViewportOnExtremeOffsets() {
        int sw = 640;
        int sh = 360;

        TipLayoutCalculator.LayoutResult farNegative = calc(sw, sh, TipAnchor.TOP_LEFT, -500, -500);
        assertTrue(farNegative.cardRect().x() >= TipLayoutCalculator.DEFAULT_MARGIN);
        assertTrue(farNegative.cardRect().y() >= TipLayoutCalculator.DEFAULT_MARGIN);

        TipLayoutCalculator.LayoutResult farPositive = calc(sw, sh, TipAnchor.TOP_LEFT, 5000, 5000);
        assertTrue(farPositive.cardRect().right() <= sw - TipLayoutCalculator.DEFAULT_MARGIN);
        assertTrue(farPositive.cardRect().bottom() <= sh - TipLayoutCalculator.DEFAULT_MARGIN);
    }

    @Test
    void respectsMaxWidthPercentForTextWrappingAndCardBounds() {
        int narrowMax = TipLayoutCalculator.computeMaxTextWidth(1000, 0.20f);
        int wideMax = TipLayoutCalculator.computeMaxTextWidth(1000, 0.50f);
        assertTrue(wideMax > narrowMax);

        TipLayoutCalculator.LayoutResult layout = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.25f,
                80, 9, 500, 30, true, true
        );
        assertTrue(layout.cardRect().width() <= 250,
                "Card width should not exceed 25% of 1000px screen width, got: " + layout.cardRect().width());
    }

    @Test
    void computesHoverControlRectsAndHitTestsAccurately() {
        TipLayoutCalculator.LayoutResult layout = calc(1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10);

        assertEquals(4, layout.controlRects().size());
        TipLayoutCalculator.Rect card = layout.cardRect();

        // Point inside card
        assertTrue(layout.isPointInsideCard(card.x() + 5, card.y() + 5));
        assertFalse(layout.isPointInsideCard(card.x() - 1, card.y() + 5));
        assertFalse(layout.isPointInsideCard(card.right() + 1, card.y() + 5));

        // Every control button sits inside card bounds and hit-tests to its own action
        for (TipLayoutCalculator.ControlAction action : TipLayoutCalculator.ControlAction.values()) {
            TipLayoutCalculator.Rect btn = layout.controlRects().get(action);
            assertNotNull(btn);
            assertTrue(btn.x() >= card.x() && btn.right() <= card.right(), "Button " + action + " must fit horizontally in card");
            assertTrue(btn.y() >= card.y() && btn.bottom() <= card.bottom(), "Button " + action + " must fit vertically in card");

            double cx = btn.x() + btn.width() / 2.0;
            double cy = btn.y() + btn.height() / 2.0;
            assertEquals(Optional.of(action), layout.hitTestControl(cx, cy));
        }

        // Progress bar sits inside card below text
        assertTrue(layout.progressBarRect().y() >= layout.textY());
        assertTrue(layout.progressBarRect().bottom() <= card.bottom());

        // When hover controls disabled, no control buttons are emitted
        TipLayoutCalculator.LayoutResult noControls = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                60, 9, 160, 24, false, false
        );
        assertTrue(noControls.controlRects().isEmpty());
        assertEquals(Optional.empty(), noControls.hitTestControl(noControls.cardRect().x() + 5, noControls.cardRect().y() + 5));
    }

    @Test
    void calculateAtAndMaxTitleWidthMatchSharedGeometry() {
        int maxText = 240;
        int titleWithoutControls = TipLayoutCalculator.computeMaxTitleWidth(maxText, false);
        int titleWithControls = TipLayoutCalculator.computeMaxTitleWidth(maxText, true);
        assertEquals(maxText, titleWithoutControls);
        assertTrue(titleWithControls < titleWithoutControls);

        TipLayoutCalculator.LayoutResult fixed = TipLayoutCalculator.calculateAt(20, 40, 220, 9, 27, true);
        assertEquals(20, fixed.cardRect().x());
        assertEquals(40, fixed.cardRect().y());
        assertEquals(220, fixed.cardRect().width());
        assertTrue(fixed.controlRects().isEmpty());
        assertTrue(fixed.progressBarRect().width() > 0);
        assertTrue(fixed.progressBarRect().bottom() <= fixed.cardRect().bottom());
    }

    private static TipLayoutCalculator.LayoutResult calc(int sw, int sh, TipAnchor anchor, int offX, int offY) {
        return TipLayoutCalculator.calculate(
                sw, sh, anchor, offX, offY, 0.35f,
                70, 9, 180, 27, true, true
        );
    }
}
