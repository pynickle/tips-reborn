package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.model.CyclePolicy;
import com.euphony.tips_reborn.model.DisplayConditionSet;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceType;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TipBagSchedulerTest {

    private static TipDefinition tip(String path, int weight, Integer cycleTimeMs) {
        return new TipDefinition(
                TipId.of("tips_reborn", path),
                new JsonPrimitive("Tip text for " + path),
                null,
                null,
                weight,
                cycleTimeMs,
                DisplayConditionSet.EMPTY,
                TipSourceType.BUILT_IN,
                "test"
        );
    }

    @Test
    void drawsAllEligibleTipsWithoutReplacementBeforeReshuffling() {
        TipBagScheduler scheduler = new TipBagScheduler(new Random(42L));
        List<TipDefinition> eligible = List.of(
                tip("a", 1, null),
                tip("b", 1, null),
                tip("c", 1, null),
                tip("d", 1, null)
        );

        Set<TipId> firstCycle = new HashSet<>();
        TipDefinition first = scheduler.syncEligible(eligible);
        assertNotNull(first);
        firstCycle.add(first.id());

        for (int i = 1; i < eligible.size(); i++) {
            TipDefinition next = scheduler.next(eligible);
            assertNotNull(next);
            firstCycle.add(next.id());
        }

        assertEquals(4, firstCycle.size(), "Every eligible tip should appear once before bag reshuffles");
    }

    @Test
    void reshuffleNeverRepeatsLastTipImmediatelyWhenMultipleTipsExist() {
        TipBagScheduler scheduler = new TipBagScheduler(new Random(12345L));
        List<TipDefinition> eligible = List.of(
                tip("one", 1, null),
                tip("two", 10, null)
        );

        TipDefinition prev = scheduler.syncEligible(eligible);
        for (int i = 0; i < 40; i++) {
            TipDefinition current = scheduler.next(eligible);
            assertNotEquals(prev.id(), current.id(), "Tip should never repeat back-to-back across reshuffle at step " + i);
            prev = current;
        }
    }

    @Test
    void higherWeightTipsAreDrawnEarlierMoreOften() {
        List<TipDefinition> eligible = List.of(
                tip("common", 8, null),
                tip("rare", 1, null),
                tip("rare2", 1, null)
        );

        Map<TipId, Integer> firstDrawCounts = new HashMap<>();
        for (int seed = 0; seed < 500; seed++) {
            TipBagScheduler scheduler = new TipBagScheduler(new Random(seed));
            TipDefinition first = scheduler.syncEligible(eligible);
            firstDrawCounts.merge(first.id(), 1, Integer::sum);
        }

        int commonCount = firstDrawCounts.getOrDefault(TipId.of("tips_reborn", "common"), 0);
        int rareCount = firstDrawCounts.getOrDefault(TipId.of("tips_reborn", "rare"), 0);
        assertTrue(commonCount > rareCount * 4,
                "Expected weight-8 tip (" + commonCount + ") to be drawn first far more often than weight-1 tip (" + rareCount + ")");
    }

    @Test
    void previousAndNextNavigateHistoryCleanly() {
        TipBagScheduler scheduler = new TipBagScheduler(new Random(7L));
        List<TipDefinition> eligible = List.of(
                tip("first", 1, null),
                tip("second", 1, null),
                tip("third", 1, null)
        );

        TipDefinition t1 = scheduler.syncEligible(eligible);
        TipDefinition t2 = scheduler.next(eligible);
        TipDefinition t3 = scheduler.next(eligible);

        assertEquals(t2.id(), scheduler.previous(eligible).id());
        assertEquals(t1.id(), scheduler.previous(eligible).id());
        // At start of history, previous keeps current tip
        assertEquals(t1.id(), scheduler.previous(eligible).id());

        // Next steps forward back through history before drawing fresh
        assertEquals(t2.id(), scheduler.next(eligible).id());
        assertEquals(t3.id(), scheduler.next(eligible).id());
    }

    @Test
    void pauseAndHoverStopElapsedTimerProgression() {
        TipBagScheduler scheduler = new TipBagScheduler(new Random(99L));
        TipsRebornConfig config = new TipsRebornConfig();
        config.cycleMode = CyclePolicy.FIXED;
        config.defaultCycleTimeMs = 5000;

        List<TipDefinition> eligible = List.of(tip("a", 1, null), tip("b", 1, null));
        TipDefinition initial = scheduler.tick(0, eligible, t -> "Hello world", config);

        scheduler.setPaused(true);
        scheduler.tick(10000, eligible, t -> "Hello world", config);
        assertEquals(initial.id(), scheduler.getCurrentTip().id());
        assertEquals(0L, scheduler.getElapsedMs());

        scheduler.setPaused(false);
        scheduler.setHovered(true);
        scheduler.tick(10000, eligible, t -> "Hello world", config);
        assertEquals(initial.id(), scheduler.getCurrentTip().id());
        assertEquals(0L, scheduler.getElapsedMs());

        scheduler.setHovered(false);
        scheduler.tick(3000, eligible, t -> "Hello world", config);
        assertEquals(initial.id(), scheduler.getCurrentTip().id());
        assertEquals(3000L, scheduler.getElapsedMs());

        TipDefinition afterAdvance = scheduler.tick(2500, eligible, t -> "Hello world", config);
        assertNotEquals(initial.id(), afterAdvance.id());
        assertEquals(0L, scheduler.getElapsedMs());
    }

    @Test
    void preservesCurrentTipAcrossContextTransitionIfStillEligibleElseSwitchesImmediately() {
        TipBagScheduler scheduler = new TipBagScheduler(new Random(5L));
        TipsRebornConfig config = new TipsRebornConfig();
        config.cycleMode = CyclePolicy.FIXED;
        config.defaultCycleTimeMs = 8000;

        TipDefinition a = tip("a", 1, null);
        TipDefinition b = tip("b", 1, null);
        TipDefinition c = tip("c", 1, null);

        TipDefinition shown = scheduler.tick(0, List.of(a, b), t -> "text", config);
        scheduler.tick(3000, List.of(a, b), t -> "text", config);
        assertEquals(3000L, scheduler.getElapsedMs());

        // New screen where current tip is still eligible -> keep tip & elapsed timer (fixes Issue #158)
        List<TipDefinition> overlapping = new ArrayList<>();
        overlapping.add(shown);
        overlapping.add(c);
        TipDefinition afterSame = scheduler.tick(1000, overlapping, t -> "text", config);
        assertEquals(shown.id(), afterSame.id());
        assertEquals(4000L, scheduler.getElapsedMs());

        // New screen where current tip is NOT eligible -> immediately draw eligible tip & reset timer
        TipDefinition afterChange = scheduler.tick(100, List.of(c), t -> "text", config);
        assertEquals(c.id(), afterChange.id());
        assertEquals(0L, scheduler.getElapsedMs());

        // Empty eligible list -> returns null
        assertNull(scheduler.tick(100, List.of(), t -> "text", config));
        assertNull(scheduler.getCurrentTip());
    }

    @Test
    void computesCycleDurationForTipOverrideFixedAndDynamicLatinAndCjk() {
        TipsRebornConfig config = new TipsRebornConfig();
        config.cycleMode = CyclePolicy.DYNAMIC;
        config.defaultCycleTimeMs = 7000;
        config.minCycleTimeMs = 4000;
        config.maxCycleTimeMs = 15000;
        config.readingSpeedMultiplier = 1.0f;

        // Per-tip cycle_time takes precedence
        TipDefinition customTime = tip("custom", 1, 12345);
        assertEquals(12345, TipBagScheduler.computeDurationMs(customTime, "Short", config));

        // FIXED mode ignores text length
        TipsRebornConfig fixedConfig = config.copy();
        fixedConfig.cycleMode = CyclePolicy.FIXED;
        assertEquals(7000, TipBagScheduler.computeDurationMs(tip("plain", 1, null), "Short", fixedConfig));

        // DYNAMIC: short text clamps to minCycleTimeMs
        assertEquals(4000, TipBagScheduler.computeDurationMs(tip("short", 1, null), "Two words", config));

        // DYNAMIC: 20 English words -> 2000 + 20 * 300 = 8000ms
        String twentyWords = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty";
        assertEquals(8000, TipBagScheduler.computeDurationMs(tip("med", 1, null), twentyWords, config));

        // DYNAMIC: 25 Chinese characters -> 2000 + 25 * 220 = 7500ms
        String twentyFiveCjk = "在水中放置灵魂沙可以产生向上的气泡柱帮助你快速上升";
        assertEquals(25, twentyFiveCjk.length());
        assertEquals(7500, TipBagScheduler.computeDurationMs(tip("cjk", 1, null), twentyFiveCjk, config));

        // DYNAMIC: higher readingSpeedMultiplier keeps tips on screen longer
        TipsRebornConfig longerConfig = config.copy();
        longerConfig.readingSpeedMultiplier = 1.5f;
        assertEquals(12000, TipBagScheduler.computeDurationMs(tip("med", 1, null), twentyWords, longerConfig));

        // DYNAMIC: lower readingSpeedMultiplier shortens duration (clamped to minCycleTimeMs)
        TipsRebornConfig shorterConfig = config.copy();
        shorterConfig.readingSpeedMultiplier = 0.5f;
        assertEquals(4000, TipBagScheduler.computeDurationMs(tip("med", 1, null), twentyWords, shorterConfig));

        // DYNAMIC: very long text clamps to maxCycleTimeMs
        String huge = "word ".repeat(200);
        assertEquals(15000, TipBagScheduler.computeDurationMs(tip("long", 1, null), huge, config));
    }

    @Test
    void perContextShuffleBagsResumeWithoutRepeatingAfterDisjointContextSwitch() {
        TipBagScheduler scheduler = new TipBagScheduler(new Random(314159L));
        List<TipDefinition> contextA = List.of(
                tip("a1", 1, null),
                tip("a2", 1, null),
                tip("a3", 1, null),
                tip("a4", 1, null)
        );
        List<TipDefinition> contextB = List.of(
                tip("b1", 1, null),
                tip("b2", 1, null)
        );

        Set<TipId> seenInA = new HashSet<>();
        TipDefinition firstA = scheduler.syncEligible(contextA);
        assertNotNull(firstA);
        seenInA.add(firstA.id());

        TipDefinition secondA = scheduler.next(contextA);
        assertNotNull(secondA);
        assertTrue(seenInA.add(secondA.id()));

        // Switch to a completely disjoint context B and draw from B's own bag
        TipDefinition firstB = scheduler.syncEligible(contextB);
        assertNotNull(firstB);
        assertTrue(firstB.id().path().startsWith("b"));

        TipDefinition secondB = scheduler.next(contextB);
        assertNotNull(secondB);
        assertNotEquals(firstB.id(), secondB.id());

        // Return to context A: remaining unshown tips must be drawn before reshuffling
        TipDefinition thirdA = scheduler.syncEligible(contextA);
        assertNotNull(thirdA);
        assertTrue(seenInA.add(thirdA.id()), "Returning to context A should resume remaining unshown tips, got repeat: " + thirdA.id());

        TipDefinition fourthA = scheduler.next(contextA);
        assertNotNull(fourthA);
        assertTrue(seenInA.add(fourthA.id()), "Context A should complete full bag without repeating earlier tips, got: " + fourthA.id());

        assertEquals(4, seenInA.size());
    }

    @Test
    void cachesDurationAcrossSteadyFramesAndSkipsPlainTextLookupForFixedAndOverriddenTips() {
        TipBagScheduler scheduler = new TipBagScheduler(new Random(11L));
        TipsRebornConfig dynamicCfg = new TipsRebornConfig();
        dynamicCfg.cycleMode = CyclePolicy.DYNAMIC;

        int[] resolverCalls = {0};
        List<TipDefinition> dynamicList = List.of(tip("dyn", 1, null));
        for (int frame = 0; frame < 10; frame++) {
            scheduler.tick(50, dynamicList, t -> {
                resolverCalls[0]++;
                return "Some sample text";
            }, dynamicCfg);
        }
        assertEquals(1, resolverCalls[0], "Plain text resolver should only be invoked once while tip and config are unchanged");

        // Tip with explicit cycle_time skips plain text resolver completely
        scheduler.reset();
        resolverCalls[0] = 0;
        List<TipDefinition> fixedTipList = List.of(tip("override", 1, 9000));
        scheduler.tick(50, fixedTipList, t -> {
            resolverCalls[0]++;
            return "Should not be queried";
        }, dynamicCfg);
        assertEquals(0, resolverCalls[0]);
        assertEquals(9000L, scheduler.getCurrentDurationMs());

        // FIXED cycle mode skips plain text resolver completely
        scheduler.reset();
        TipsRebornConfig fixedCfg = new TipsRebornConfig();
        fixedCfg.cycleMode = CyclePolicy.FIXED;
        fixedCfg.defaultCycleTimeMs = 6500;
        scheduler.tick(50, dynamicList, t -> {
            resolverCalls[0]++;
            return "Should not be queried";
        }, fixedCfg);
        assertEquals(0, resolverCalls[0]);
        assertEquals(6500L, scheduler.getCurrentDurationMs());
    }
}
