package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.ScreenPositionOverride;
import com.euphony.tips_reborn.model.TipAnchor;
import com.euphony.tips_reborn.service.TipLayoutCalculator.ControlAction;
import com.euphony.tips_reborn.service.TipLayoutCalculator.LayoutResult;
import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import org.junit.jupiter.api.Test;

import java.util.List;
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
                80, 9, 500, 30, true, true, true
        );
        assertTrue(layout.cardRect().width() <= 250,
                "Card width should not exceed 25% of 1000px screen width, got: " + layout.cardRect().width());
    }

    @Test
    void handlesAllFourCombinationsOfPlaybackAndBrowserControls() {
        // 1. Both enabled: 4 buttons (PREV, PAUSE, NEXT, BROWSE)
        assertEquals(
                List.of(ControlAction.PREV, ControlAction.PAUSE, ControlAction.NEXT, ControlAction.BROWSE),
                TipLayoutCalculator.resolveActiveControls(true, true)
        );
        TipLayoutCalculator.LayoutResult both = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                70, 9, 180, 27, true, true, true
        );
        assertEquals(4, both.controlRects().size());
        verifyControlsFitAndHitTest(both);
        assertEquals(
                both.cardRect().right() - TipLayoutCalculator.CARD_PADDING_X,
                both.controlRects().get(ControlAction.BROWSE).right()
        );

        // 2. Default: Playback only (true, false) -> 3 buttons (PREV, PAUSE, NEXT), zero trailing gap
        assertEquals(
                List.of(ControlAction.PREV, ControlAction.PAUSE, ControlAction.NEXT),
                TipLayoutCalculator.resolveActiveControls(true, false)
        );
        TipLayoutCalculator.LayoutResult playbackOnly = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                70, 9, 180, 27, true, true, false
        );
        assertEquals(3, playbackOnly.controlRects().size());
        assertFalse(playbackOnly.controlRects().containsKey(ControlAction.BROWSE));
        verifyControlsFitAndHitTest(playbackOnly);
        assertEquals(
                playbackOnly.cardRect().right() - TipLayoutCalculator.CARD_PADDING_X,
                playbackOnly.controlRects().get(ControlAction.NEXT).right(),
                "NEXT button should align flush to right padding with zero wasted gap"
        );

        // 3. Browser button only (false, true) -> 1 button (BROWSE)
        assertEquals(
                List.of(ControlAction.BROWSE),
                TipLayoutCalculator.resolveActiveControls(false, true)
        );
        TipLayoutCalculator.LayoutResult browserOnly = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                70, 9, 180, 27, true, false, true
        );
        assertEquals(1, browserOnly.controlRects().size());
        assertTrue(browserOnly.controlRects().containsKey(ControlAction.BROWSE));
        verifyControlsFitAndHitTest(browserOnly);
        assertEquals(
                browserOnly.cardRect().right() - TipLayoutCalculator.CARD_PADDING_X,
                browserOnly.controlRects().get(ControlAction.BROWSE).right()
        );

        // 4. Both disabled (false, false) -> 0 buttons
        assertEquals(List.of(), TipLayoutCalculator.resolveActiveControls(false, false));
        TipLayoutCalculator.LayoutResult none = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                60, 9, 160, 24, false, false, false
        );
        assertTrue(none.controlRects().isEmpty());
        assertEquals(Optional.empty(), none.hitTestControl(none.cardRect().x() + 5, none.cardRect().y() + 5));
    }

    @Test
    void calculateAtAndMaxTitleWidthMatchSharedGeometry() {
        int maxText = 240;
        int none = TipLayoutCalculator.computeMaxTitleWidth(maxText, false, false);
        int browserOnly = TipLayoutCalculator.computeMaxTitleWidth(maxText, false, true);
        int playbackOnly = TipLayoutCalculator.computeMaxTitleWidth(maxText, true, false);
        int both = TipLayoutCalculator.computeMaxTitleWidth(maxText, true, true);

        assertEquals(maxText, none);
        assertTrue(browserOnly < none);
        assertTrue(playbackOnly < browserOnly);
        assertTrue(both < playbackOnly);

        TipLayoutCalculator.LayoutResult fixed = TipLayoutCalculator.calculateAt(20, 40, 220, 9, 27, true);
        assertEquals(20, fixed.cardRect().x());
        assertEquals(40, fixed.cardRect().y());
        assertEquals(220, fixed.cardRect().width());
        assertTrue(fixed.controlRects().isEmpty());
        assertTrue(fixed.progressBarRect().width() > 0);
        assertTrue(fixed.progressBarRect().bottom() <= fixed.cardRect().bottom());
    }

    @Test
    void independentCardScaleAndTextScalePreserveAccurateGeometryAndHitTesting() {
        int wrapAt1x = TipLayoutCalculator.computeMaxTextWidth(1000, 0.35f, 1.0f, 1.0f);
        int wrapAt125Text = TipLayoutCalculator.computeMaxTextWidth(1000, 0.35f, 1.0f, 1.25f);
        int wrapAt075Text = TipLayoutCalculator.computeMaxTextWidth(1000, 0.35f, 1.0f, 0.75f);
        assertTrue(wrapAt125Text < wrapAt1x, "Larger textScale must wrap text narrower in raw font units");
        assertTrue(wrapAt075Text > wrapAt1x, "Smaller textScale allows wider raw font lines inside the card");

        LayoutResult base = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.0f, 60, 9, 160, 27, true, true, true
        );
        LayoutResult largerCard = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.25f, 1.0f, 60, 9, 160, 27, true, true, true
        );
        LayoutResult largerText = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.25f, 60, 9, 160, 27, true, true, true
        );
        LayoutResult combined = TipLayoutCalculator.calculate(
                1000, 600, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                0.80f, 1.25f, 60, 9, 160, 27, true, true, true
        );

        // Card scale multiplies screen-space card size while keeping local card size identical
        assertEquals(base.localCardWidth(), largerCard.localCardWidth());
        assertEquals(base.localCardHeight(), largerCard.localCardHeight());
        assertEquals((int) Math.ceil(base.localCardWidth() * 1.25f), largerCard.cardRect().width());
        assertEquals((int) Math.ceil(base.localCardHeight() * 1.25f), largerCard.cardRect().height());
        assertEquals(1.25f, largerCard.renderScale(), 0.0001f);
        assertEquals(1.0f, largerCard.textScale(), 0.0001f);

        // Text scale expands local card dimensions while keeping outer renderScale at 1.0f
        assertTrue(largerText.localCardWidth() > base.localCardWidth());
        assertTrue(largerText.localCardHeight() > base.localCardHeight());
        assertEquals(1.0f, largerText.renderScale(), 0.0001f);
        assertEquals(1.25f, largerText.textScale(), 0.0001f);

        // Control button hit-testing works accurately at every combination of cardScale & textScale
        verifyControlsFitAndHitTest(largerCard);
        verifyControlsFitAndHitTest(largerText);
        verifyControlsFitAndHitTest(combined);

        // Inverse coordinate transforms map screen coordinates back into exact raw text-local units
        double sampleTextX = 42.0;
        double sampleTextY = 13.5;
        double screenX = combined.cardRect().x()
                + (combined.localTextX() + sampleTextX * combined.textScale()) * combined.renderScale();
        double screenY = combined.cardRect().y()
                + (combined.localTextY() + sampleTextY * combined.textScale()) * combined.renderScale();
        assertEquals(sampleTextX, combined.toBodyLocalX(screenX), 0.001);
        assertEquals(sampleTextY, combined.toBodyLocalY(screenY), 0.001);
    }

    @Test
    void shrinksAtPreferredAnchorToAvoidPauseScreenButtonsCleanly() {
        // Realistic 480x270 high-GUI-scale PauseScreen with Mod Menu button stack centered at x=138..342, y=76..210
        List<Rect> pauseButtons = List.of(
                new Rect(138, 76, 204, 20),  // Back to Game
                new Rect(138, 100, 98, 20),  // Advancements
                new Rect(244, 100, 98, 20),  // Statistics
                new Rect(138, 124, 98, 20),  // Send Feedback
                new Rect(244, 124, 98, 20),  // Report Bugs
                new Rect(138, 148, 98, 20),  // Options...
                new Rect(244, 148, 98, 20),  // Open to LAN
                new Rect(138, 172, 204, 20), // Mods (Mod Menu)
                new Rect(138, 190, 204, 20)  // Save and Quit
        );

        // Without avoidance (empty obstacles -> avoidScreenWidgets = false): exact unshifted placement overlaps Pause buttons
        LayoutResult unshifted = TipLayoutCalculator.calculateAvoidingObstacles(
                480, 270, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.0f, 60, 9, 152, 45, true, true, false,
                0.65f, List.of()
        ).orElseThrow();
        assertEquals(10, unshifted.cardRect().x());
        assertEquals(1.0f, unshifted.renderScale(), 0.0001f);
        assertTrue(
                pauseButtons.stream().anyMatch(btn -> unshifted.cardRect().intersects(btn)),
                "Baseline unshifted layout should overlap the PauseScreen button stack at 480x270"
        );

        // With avoidance enabled: shrinks at BOTTOM_LEFT so ZERO Pause buttons intersect (with 4px clearance)
        Optional<LayoutResult> avoidedOpt = TipLayoutCalculator.calculateAvoidingObstacles(
                480, 270, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.0f, 60, 9, 152, 45, true, true, false,
                0.65f, pauseButtons
        );
        assertTrue(avoidedOpt.isPresent(), "Expected shrunken tip card to fit cleanly at BOTTOM_LEFT");
        LayoutResult avoided = avoidedOpt.get();
        assertEquals(10, avoided.cardRect().x(), "Must remain at user's chosen BOTTOM_LEFT anchor");
        assertEquals(270 - avoided.cardRect().height() - 10, avoided.cardRect().y());
        assertTrue(avoided.renderScale() < 1.0f && avoided.renderScale() >= 0.65f,
                "Expected renderScale in [0.65, 1.0), got: " + avoided.renderScale());
        for (Rect btn : pauseButtons) {
            assertFalse(avoided.cardRect().intersects(btn), "Card must not overlap button " + btn);
            assertFalse(
                    avoided.cardRect().intersects(btn.expand(TipLayoutCalculator.OBSTACLE_CLEARANCE)),
                    "Card must maintain " + TipLayoutCalculator.OBSTACLE_CLEARANCE + "px clearance from " + btn
            );
        }
        verifyControlsFitAndHitTest(avoided);
    }

    @Test
    void respectsCustomMinAvoidanceScaleAndHidesWhenStillOverlapping() {
        // Button at x=120..360, y=150..250 leaves only x=10..116 (width <= 106px) at BOTTOM_LEFT
        // Card local width is 168px: 106 / 168 = 0.631 -> needs scale <= 0.60f to fit!
        List<Rect> obstacles = List.of(new Rect(120, 150, 240, 100));

        // With default minAvoidanceScale = 0.65f: still overlaps -> returns Optional.empty() (hidden, no corner jump!)
        Optional<LayoutResult> hiddenAt065 = TipLayoutCalculator.calculateAvoidingObstacles(
                480, 270, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.0f, 60, 9, 152, 36, true, true, false,
                0.65f, obstacles
        );
        assertTrue(hiddenAt065.isEmpty(), "Must hide tip (Optional.empty) instead of overlapping or jumping corners");

        // Lowering minAvoidanceScale to 0.50f allows shrinking to 0.60f and fitting cleanly at BOTTOM_LEFT
        Optional<LayoutResult> fitsAt050 = TipLayoutCalculator.calculateAvoidingObstacles(
                480, 270, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.0f, 60, 9, 152, 36, true, true, false,
                0.50f, obstacles
        );
        assertTrue(fitsAt050.isPresent(), "Expected card to fit when minAvoidanceScale is lowered to 0.50f");
        LayoutResult fitted = fitsAt050.get();
        assertEquals(10, fitted.cardRect().x());
        assertEquals(0.60f, fitted.renderScale(), 0.001f);
        assertFalse(fitted.cardRect().intersects(obstacles.get(0).expand(TipLayoutCalculator.OBSTACLE_CLEARANCE)));

        // Direct obstacle covering the anchor corner completely -> always returns Optional.empty() even at 0.40f
        List<Rect> cornerBlocker = List.of(new Rect(0, 200, 200, 70));
        Optional<LayoutResult> blocked = TipLayoutCalculator.calculateAvoidingObstacles(
                480, 270, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.0f, 60, 9, 152, 36, true, true, false,
                0.40f, cornerBlocker
        );
        assertTrue(blocked.isEmpty(), "Corner-covering widget must hide tip rather than jump to another corner");
    }

    @Test
    void fromCardPositionRoundTripsAllNineAnchorsAndOffsets() {
        int sw = 1000;
        int sh = 600;

        record Case(TipAnchor anchor, int offX, int offY) {
        }

        List<Case> cases = List.of(
                new Case(TipAnchor.TOP_LEFT, 20, 15),
                new Case(TipAnchor.TOP_CENTER, 12, 18),
                new Case(TipAnchor.TOP_RIGHT, 24, 16),
                new Case(TipAnchor.MIDDLE_LEFT, 18, -10),
                new Case(TipAnchor.MIDDLE_CENTER, -14, 12),
                new Case(TipAnchor.MIDDLE_RIGHT, 22, 8),
                new Case(TipAnchor.BOTTOM_LEFT, 16, 20),
                new Case(TipAnchor.BOTTOM_CENTER, -8, 14),
                new Case(TipAnchor.BOTTOM_RIGHT, 20, 22)
        );

        for (Case tc : cases) {
            LayoutResult forward = calc(sw, sh, tc.anchor(), tc.offX(), tc.offY());
            Rect card = forward.cardRect();

            ScreenPositionOverride inverse = TipLayoutCalculator.fromCardPosition(
                    sw, sh, card.x(), card.y(), card.width(), card.height()
            );
            assertEquals(tc.anchor(), inverse.anchor(), "Anchor mismatch for " + tc);
            assertEquals(tc.offX(), inverse.offsetX(), "offsetX mismatch for " + tc);
            assertEquals(tc.offY(), inverse.offsetY(), "offsetY mismatch for " + tc);

            LayoutResult roundTripped = calc(sw, sh, inverse.anchor(), inverse.offsetX(), inverse.offsetY());
            assertEquals(card, roundTripped.cardRect(), "Round-tripped card rect mismatch for " + tc);
        }
    }

    @Test
    void fromCardPositionClampsExtremeOffsets() {
        ScreenPositionOverride farNegative = TipLayoutCalculator.fromCardPosition(1000, 600, -1200, -900, 140, 40);
        assertEquals(TipAnchor.TOP_LEFT, farNegative.anchor());
        assertEquals(TipsRebornConfig.MIN_OFFSET, farNegative.offsetX());
        assertEquals(TipsRebornConfig.MIN_OFFSET, farNegative.offsetY());

        ScreenPositionOverride farPositive = TipLayoutCalculator.fromCardPosition(1000, 600, 2000, 1500, 140, 40);
        assertEquals(TipAnchor.BOTTOM_RIGHT, farPositive.anchor());
        assertEquals(TipsRebornConfig.MIN_OFFSET, farPositive.offsetX());
        assertEquals(TipsRebornConfig.MIN_OFFSET, farPositive.offsetY());

        ScreenPositionOverride hugeScreenCenter = TipLayoutCalculator.fromCardPosition(3000, 2000, 10, 10, 100, 40);
        assertEquals(TipAnchor.TOP_LEFT, hugeScreenCenter.anchor());
        assertEquals(10, hugeScreenCenter.offsetX());
        assertEquals(10, hugeScreenCenter.offsetY());

        ScreenPositionOverride largePositiveOffset = TipLayoutCalculator.fromCardPosition(3000, 2000, 700, 600, 100, 40);
        assertEquals(TipAnchor.TOP_LEFT, largePositiveOffset.anchor());
        assertEquals(TipsRebornConfig.MAX_OFFSET, largePositiveOffset.offsetX());
        assertEquals(TipsRebornConfig.MAX_OFFSET, largePositiveOffset.offsetY());
    }

    @Test
    void narrowScreenWithLargeTextScaleNeverOverflowsCardOrControls() {
        int sw = 320;
        int sh = 240;
        float maxWidthPct = 0.15f;
        float cardScale = 1.0f;
        float textScale = 1.5f;

        int localMaxCardWidth = TipLayoutCalculator.computeLocalMaxCardWidth(sw, maxWidthPct, cardScale);
        int localInnerWidth = localMaxCardWidth - TipLayoutCalculator.CARD_PADDING_X * 2;
        int maxTextWidth = TipLayoutCalculator.computeMaxTextWidth(sw, maxWidthPct, cardScale, textScale);
        int maxTitleWithPlayback = TipLayoutCalculator.computeMaxTitleWidth(
                sw, maxWidthPct, cardScale, textScale, true, false
        );

        assertTrue(
                Math.ceil(maxTextWidth * textScale) <= localInnerWidth,
                "Scaled wrapped body width (" + Math.ceil(maxTextWidth * textScale) + ") must fit in " + localInnerWidth
        );

        LayoutResult layout = TipLayoutCalculator.calculate(
                sw, sh, TipAnchor.BOTTOM_LEFT, 10, 10, maxWidthPct,
                cardScale, textScale,
                maxTitleWithPlayback, 9,
                maxTextWidth, 27,
                true, true, false
        );

        assertTrue(layout.localCardWidth() <= localMaxCardWidth);
        int scaledTitleRight = layout.localTitleX() + (int) Math.ceil(maxTitleWithPlayback * textScale);
        int leftmostControlX = layout.localControlRects().get(ControlAction.PREV).x();
        assertTrue(
                scaledTitleRight <= leftmostControlX,
                "Scaled title right (" + scaledTitleRight + ") must not overlap leftmost control (" + leftmostControlX + ")"
        );
        verifyControlsFitAndHitTest(layout);
    }

    @Test
    void sleepingScreenFitsAtBottomLeftWhenBorderlessChatBoxIsEmptyAndAvoidsTypedChat() {
        int sw = 480;
        int sh = 270;
        Rect leaveBedButton = new Rect(140, 210, 200, 20);
        Rect chatEditBox = new Rect(4, sh - 12, sw - 4, 12);

        // Empty borderless full-width chat EditBox is filtered out -> only Leave Bed button remains
        boolean skippedWhenEmpty = ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(
                false, "", chatEditBox.width(), chatEditBox.height(), sw
        );
        assertTrue(skippedWhenEmpty);
        List<Rect> obstaclesWhenEmpty = skippedWhenEmpty ? List.of(leaveBedButton) : List.of(leaveBedButton, chatEditBox);

        Optional<LayoutResult> visibleWhileSleeping = TipLayoutCalculator.calculateAvoidingObstacles(
                sw, sh, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.0f, 60, 9, 152, 27, true, true, false,
                0.65f, obstaclesWhenEmpty
        );
        assertTrue(visibleWhileSleeping.isPresent(), "Tip should remain visible at BOTTOM_LEFT on InBedChatScreen");
        assertFalse(visibleWhileSleeping.get().cardRect().intersects(leaveBedButton));

        // Once the player starts typing in bed chat, the EditBox is NOT skipped and blocks the bottom strip
        boolean skippedWhenTyping = ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(
                false, "good night", chatEditBox.width(), chatEditBox.height(), sw
        );
        assertFalse(skippedWhenTyping);
        Optional<LayoutResult> hiddenWhileTyping = TipLayoutCalculator.calculateAvoidingObstacles(
                sw, sh, TipAnchor.BOTTOM_LEFT, 10, 10, 0.35f,
                1.0f, 1.0f, 60, 9, 152, 27, true, true, false,
                0.65f, List.of(leaveBedButton, chatEditBox)
        );
        assertTrue(hiddenWhileTyping.isEmpty(), "Typed chat text at bottom should be avoided cleanly");
    }

    private static void verifyControlsFitAndHitTest(TipLayoutCalculator.LayoutResult layout) {
        TipLayoutCalculator.Rect card = layout.cardRect();
        assertTrue(layout.isPointInsideCard(card.x() + 5, card.y() + 5));
        assertFalse(layout.isPointInsideCard(card.x() - 1, card.y() + 5));

        for (var entry : layout.controlRects().entrySet()) {
            ControlAction action = entry.getKey();
            TipLayoutCalculator.Rect btn = entry.getValue();
            assertTrue(btn.x() >= card.x() && btn.right() <= card.right(), "Button " + action + " must fit horizontally in card");
            assertTrue(btn.y() >= card.y() && btn.bottom() <= card.bottom(), "Button " + action + " must fit vertically in card");

            double cx = btn.x() + btn.width() / 2.0;
            double cy = btn.y() + btn.height() / 2.0;
            assertEquals(Optional.of(action), layout.hitTestControl(cx, cy));
        }

        assertTrue(layout.progressBarRect().y() >= layout.textY());
        assertTrue(layout.progressBarRect().bottom() <= card.bottom());
    }

    private static TipLayoutCalculator.LayoutResult calc(int sw, int sh, TipAnchor anchor, int offX, int offY) {
        return TipLayoutCalculator.calculate(
                sw, sh, anchor, offX, offY, 0.35f,
                70, 9, 180, 27, true, true, true
        );
    }
}
