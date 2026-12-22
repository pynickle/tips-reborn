package com.euphony.tips_reborn.config;

import com.euphony.tips_reborn.model.CyclePolicy;
import com.euphony.tips_reborn.model.PeriodicTipStyle;
import com.euphony.tips_reborn.model.TipAnchor;
import com.euphony.tips_reborn.model.TipId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TipsRebornConfigTest {

    @Test
    void defaultsMatchSpecAndDoNotShareMutableCollections() {
        TipsRebornConfig first = new TipsRebornConfig();
        TipsRebornConfig second = new TipsRebornConfig();

        assertTrue(first.enabled);
        assertEquals(CyclePolicy.DYNAMIC, first.cycleMode);
        assertEquals(7000, first.defaultCycleTimeMs);
        assertEquals(4000, first.minCycleTimeMs);
        assertEquals(15000, first.maxCycleTimeMs);
        assertEquals(1.0f, first.readingSpeedMultiplier);
        assertEquals(TipAnchor.BOTTOM_LEFT, first.anchor);
        assertEquals(10, first.offsetX);
        assertEquals(10, first.offsetY);
        assertEquals(0.35f, first.maxWidthPercent, 0.0001f);
        assertTrue(first.showBackgroundCard);
        assertTrue(first.enableFadeAnimation);
        assertTrue(first.showProgressBar);
        assertTrue(first.showHoverControls);
        assertTrue(first.showOnLoadingScreens);
        assertTrue(first.showOnPauseScreen);
        assertTrue(first.showOnDeathScreen);
        assertTrue(first.showOnSleepingScreen);
        assertFalse(first.showOnTitleScreen);
        assertFalse(first.showOnContainerScreens);
        assertFalse(first.periodicTipsEnabled);
        assertEquals(600, first.periodicIntervalSeconds);
        assertEquals(PeriodicTipStyle.CHAT, first.periodicStyle);

        first.screenWhitelist.add("minecraft:title");
        first.screenBlacklist.add("minecraft:pause");
        first.mutedNamespaces.add("modpack");
        first.mutedTips.add("tips_reborn:combat/shield");

        assertTrue(second.screenWhitelist.isEmpty());
        assertTrue(second.screenBlacklist.isEmpty());
        assertTrue(second.mutedNamespaces.isEmpty());
        assertTrue(second.mutedTips.isEmpty());
    }

    @Test
    void normalizeClampsOutOfRangeValuesAndFixesNullOrInvalidFields() {
        TipsRebornConfig config = new TipsRebornConfig();
        config.cycleMode = null;
        config.anchor = null;
        config.periodicStyle = null;
        config.defaultCycleTimeMs = 100;
        config.minCycleTimeMs = 99999;
        config.maxCycleTimeMs = 5000;
        config.readingSpeedMultiplier = Float.NaN;
        config.offsetX = -999;
        config.offsetY = 999;
        config.maxWidthPercent = 0.05f;
        config.periodicIntervalSeconds = 5;
        config.screenWhitelist = null;
        config.screenBlacklist = null;
        config.mutedNamespaces = null;
        config.mutedTips = null;

        config.normalize();

        assertEquals(CyclePolicy.DYNAMIC, config.cycleMode);
        assertEquals(TipAnchor.BOTTOM_LEFT, config.anchor);
        assertEquals(PeriodicTipStyle.CHAT, config.periodicStyle);
        assertEquals(1500, config.defaultCycleTimeMs);
        assertEquals(30000, config.minCycleTimeMs);
        assertEquals(30000, config.maxCycleTimeMs);
        assertEquals(1.0f, config.readingSpeedMultiplier);
        assertEquals(-500, config.offsetX);
        assertEquals(500, config.offsetY);
        assertEquals(0.15f, config.maxWidthPercent, 0.0001f);
        assertEquals(30, config.periodicIntervalSeconds);
        assertNotNull(config.screenWhitelist);
        assertNotNull(config.screenBlacklist);
        assertNotNull(config.mutedNamespaces);
        assertNotNull(config.mutedTips);
    }

    @Test
    void normalizeClampsUpperBoundsAndInfinity() {
        TipsRebornConfig config = new TipsRebornConfig();
        config.defaultCycleTimeMs = 120000;
        config.minCycleTimeMs = 500;
        config.maxCycleTimeMs = 90000;
        config.readingSpeedMultiplier = Float.POSITIVE_INFINITY;
        config.maxWidthPercent = 1.5f;
        config.periodicIntervalSeconds = 99999;

        config.normalize();

        assertEquals(60000, config.defaultCycleTimeMs);
        assertEquals(1500, config.minCycleTimeMs);
        assertEquals(60000, config.maxCycleTimeMs);
        assertEquals(1.0f, config.readingSpeedMultiplier);
        assertEquals(0.90f, config.maxWidthPercent, 0.0001f);
        assertEquals(7200, config.periodicIntervalSeconds);
    }

    @Test
    void atomicSaveAndLoadRoundTripPreservesSettings(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("tips_reborn").resolve("config.json");
        TipsRebornConfig original = new TipsRebornConfig();
        original.enabled = false;
        original.cycleMode = CyclePolicy.FIXED;
        original.defaultCycleTimeMs = 9500;
        original.minCycleTimeMs = 3000;
        original.maxCycleTimeMs = 12000;
        original.readingSpeedMultiplier = 1.5f;
        original.anchor = TipAnchor.TOP_RIGHT;
        original.offsetX = 24;
        original.offsetY = -12;
        original.maxWidthPercent = 0.45f;
        original.showOnTitleScreen = true;
        original.screenWhitelist.add("com.example.CustomScreen");
        original.mutedNamespaces.add("modpack");
        original.mutedTips.add("tips_reborn:general/sample");
        original.periodicTipsEnabled = true;
        original.periodicIntervalSeconds = 300;
        original.periodicStyle = PeriodicTipStyle.TOAST;

        original.saveTo(configFile);
        assertTrue(Files.exists(configFile));
        assertFalse(Files.exists(configFile.resolveSibling("config.json.tmp")));

        TipsRebornConfig loaded = TipsRebornConfig.loadFrom(configFile);

        assertFalse(loaded.enabled);
        assertEquals(CyclePolicy.FIXED, loaded.cycleMode);
        assertEquals(9500, loaded.defaultCycleTimeMs);
        assertEquals(3000, loaded.minCycleTimeMs);
        assertEquals(12000, loaded.maxCycleTimeMs);
        assertEquals(1.5f, loaded.readingSpeedMultiplier, 0.0001f);
        assertEquals(TipAnchor.TOP_RIGHT, loaded.anchor);
        assertEquals(24, loaded.offsetX);
        assertEquals(-12, loaded.offsetY);
        assertEquals(0.45f, loaded.maxWidthPercent, 0.0001f);
        assertTrue(loaded.showOnTitleScreen);
        assertEquals(List.of("com.example.CustomScreen"), loaded.screenWhitelist);
        assertEquals(Set.of("modpack"), loaded.mutedNamespaces);
        assertEquals(Set.of("tips_reborn:general/sample"), loaded.mutedTips);
        assertTrue(loaded.periodicTipsEnabled);
        assertEquals(300, loaded.periodicIntervalSeconds);
        assertEquals(PeriodicTipStyle.TOAST, loaded.periodicStyle);
    }

    @Test
    void malformedJsonFallsBackToNormalizedDefaults() {
        TipsRebornConfig loaded = TipsRebornConfig.fromJson("{ not valid json");
        assertTrue(loaded.enabled);
        assertEquals(TipAnchor.BOTTOM_LEFT, loaded.anchor);
        assertEquals(7000, loaded.defaultCycleTimeMs);
    }

    @Test
    void muteAndToggleHelpersHandleTipsAndNamespaces() {
        TipsRebornConfig config = new TipsRebornConfig();
        TipId tipA = TipId.of("tips_reborn", "combat/shield");
        TipId tipB = TipId.of("tips_reborn", "combat/bow");
        TipId modpackTip = TipId.of("modpack", "intro");

        assertFalse(config.isMuted(tipA));
        assertFalse(config.isTipMuted(tipA));
        assertTrue(config.toggleMuteTip(tipA));
        assertTrue(config.isMuted(tipA));
        assertTrue(config.isTipMuted(tipA));
        assertFalse(config.isMuted(tipB));

        assertFalse(config.toggleMuteTip(tipA));
        assertFalse(config.isMuted(tipA));
        assertFalse(config.isTipMuted(tipA));

        assertTrue(config.toggleMuteNamespace("modpack"));
        assertTrue(config.isMuted(modpackTip));
        assertFalse(config.isTipMuted(modpackTip));
        assertFalse(config.toggleMuteNamespace("modpack"));
        assertFalse(config.isMuted(modpackTip));

        TipsRebornConfig snap1 = TipsRebornConfig.defaultSnapshot();
        TipsRebornConfig snap2 = TipsRebornConfig.defaultSnapshot();
        snap1.mutedTips.add("tips_reborn:combat/shield");
        assertTrue(snap2.mutedTips.isEmpty());
    }
}
