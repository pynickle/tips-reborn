package com.euphony.tips_reborn.config;

import com.euphony.tips_reborn.model.CyclePolicy;
import com.euphony.tips_reborn.model.DisplayConditionSet;
import com.euphony.tips_reborn.model.PeriodicTipStyle;
import com.euphony.tips_reborn.model.ScreenPositionOverride;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.euphony.tips_reborn.model.TipAnchor;
import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceType;
import com.euphony.tips_reborn.service.DisplayConditionEvaluator;
import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TipsRebornConfigTest {

    @Test
    void defaultsMatchSpecAndDoNotShareMutableCollections() {
        TipsRebornConfig first = new TipsRebornConfig();
        TipsRebornConfig second = new TipsRebornConfig();

        assertTrue(first.enabled);
        assertFalse(first.hideBuiltInTips);
        assertEquals(CyclePolicy.DYNAMIC, first.cycleMode);
        assertEquals(7000, first.defaultCycleTimeMs);
        assertEquals(4000, first.minCycleTimeMs);
        assertEquals(15000, first.maxCycleTimeMs);
        assertEquals(1.0f, first.readingSpeedMultiplier);
        assertEquals(TipAnchor.BOTTOM_LEFT, first.anchor);
        assertEquals(10, first.offsetX);
        assertEquals(10, first.offsetY);
        assertEquals(0.35f, first.maxWidthPercent, 0.0001f);
        assertEquals(1.0f, first.cardScale, 0.0001f);
        assertEquals(1.0f, first.textScale, 0.0001f);
        assertTrue(first.avoidScreenWidgets);
        assertEquals(0.65f, first.minAvoidanceScale, 0.0001f);
        assertTrue(first.showBackgroundCard);
        assertTrue(first.enableFadeAnimation);
        assertTrue(first.showProgressBar);
        assertTrue(first.showHoverControls);
        assertFalse(first.showBrowserButton);
        assertTrue(first.showOnLoadingScreens);
        assertFalse(first.showOnPauseScreen);
        assertTrue(first.showOnDeathScreen);
        assertTrue(first.showOnSleepingScreen);
        assertFalse(first.showOnTitleScreen);
        assertFalse(first.showOnContainerScreens);
        assertFalse(first.periodicTipsEnabled);
        assertEquals(600, first.periodicIntervalSeconds);
        assertEquals(PeriodicTipStyle.CHAT, first.periodicStyle);
        assertEquals(TipsRebornConfig.DEFAULT_PERIODIC_CHAT_FORMAT, first.periodicChatFormat);
        assertTrue(first.periodicToastUseTipTitle);

        first.screenWhitelist.add("minecraft:title");
        first.screenBlacklist.add("minecraft:pause");
        first.mutedSources.add("modpack");
        first.mutedTips.add("tips_reborn:combat/shield");
        first.screenPositions.put("minecraft:pause", new ScreenPositionOverride(TipAnchor.TOP_RIGHT, 12, 16));

        assertTrue(second.screenWhitelist.isEmpty());
        assertTrue(second.screenBlacklist.isEmpty());
        assertTrue(second.mutedSources.isEmpty());
        assertTrue(second.mutedTips.isEmpty());
        assertTrue(second.screenPositions.isEmpty());
    }

    @Test
    void normalizeClampsOutOfRangeValuesAndFixesNullOrInvalidFields() {
        TipsRebornConfig config = new TipsRebornConfig();
        config.cycleMode = null;
        config.anchor = null;
        config.periodicStyle = null;
        config.periodicChatFormat = "   ";
        config.defaultCycleTimeMs = 100;
        config.minCycleTimeMs = 99999;
        config.maxCycleTimeMs = 5000;
        config.readingSpeedMultiplier = Float.NaN;
        config.offsetX = -999;
        config.offsetY = 999;
        config.maxWidthPercent = 0.05f;
        config.cardScale = 0.10f;
        config.textScale = Float.NaN;
        config.minAvoidanceScale = 0.10f;
        config.periodicIntervalSeconds = 5;
        config.screenWhitelist = null;
        config.screenBlacklist = null;
        config.mutedSources = null;
        config.mutedTips = null;
        config.screenPositions = null;

        config.normalize();

        assertEquals(CyclePolicy.DYNAMIC, config.cycleMode);
        assertEquals(TipAnchor.BOTTOM_LEFT, config.anchor);
        assertEquals(PeriodicTipStyle.CHAT, config.periodicStyle);
        assertEquals(TipsRebornConfig.DEFAULT_PERIODIC_CHAT_FORMAT, config.periodicChatFormat);
        assertEquals(1500, config.defaultCycleTimeMs);
        assertEquals(30000, config.minCycleTimeMs);
        assertEquals(30000, config.maxCycleTimeMs);
        assertEquals(1.0f, config.readingSpeedMultiplier);
        assertEquals(-500, config.offsetX);
        assertEquals(500, config.offsetY);
        assertEquals(0.15f, config.maxWidthPercent, 0.0001f);
        assertEquals(TipsRebornConfig.MIN_SCALE, config.cardScale, 0.0001f);
        assertEquals(TipsRebornConfig.DEFAULT_TEXT_SCALE, config.textScale, 0.0001f);
        assertEquals(TipsRebornConfig.MIN_AVOIDANCE_SCALE_LOWER, config.minAvoidanceScale, 0.0001f);
        assertEquals(30, config.periodicIntervalSeconds);
        assertNotNull(config.screenWhitelist);
        assertNotNull(config.screenBlacklist);
        assertNotNull(config.mutedSources);
        assertNotNull(config.mutedTips);
        assertNotNull(config.screenPositions);
    }

    @Test
    void normalizeClampsUpperBoundsAndInfinity() {
        TipsRebornConfig config = new TipsRebornConfig();
        config.defaultCycleTimeMs = 120000;
        config.minCycleTimeMs = 500;
        config.maxCycleTimeMs = 90000;
        config.readingSpeedMultiplier = Float.POSITIVE_INFINITY;
        config.maxWidthPercent = 1.5f;
        config.cardScale = 2.5f;
        config.textScale = 2.5f;
        config.minAvoidanceScale = 1.5f;
        config.periodicIntervalSeconds = 99999;

        config.normalize();

        assertEquals(60000, config.defaultCycleTimeMs);
        assertEquals(1500, config.minCycleTimeMs);
        assertEquals(60000, config.maxCycleTimeMs);
        assertEquals(1.0f, config.readingSpeedMultiplier);
        assertEquals(0.90f, config.maxWidthPercent, 0.0001f);
        assertEquals(TipsRebornConfig.MAX_SCALE, config.cardScale, 0.0001f);
        assertEquals(TipsRebornConfig.MAX_SCALE, config.textScale, 0.0001f);
        assertEquals(TipsRebornConfig.MIN_AVOIDANCE_SCALE_UPPER, config.minAvoidanceScale, 0.0001f);
        assertEquals(7200, config.periodicIntervalSeconds);

        config.cardScale = Float.NEGATIVE_INFINITY;
        config.minAvoidanceScale = Float.NaN;
        config.normalize();
        assertEquals(TipsRebornConfig.DEFAULT_CARD_SCALE, config.cardScale, 0.0001f);
        assertEquals(TipsRebornConfig.DEFAULT_MIN_AVOIDANCE_SCALE, config.minAvoidanceScale, 0.0001f);
    }

    @Test
    void atomicSaveAndLoadRoundTripPreservesSettings(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("tips_reborn").resolve("config.json");
        TipsRebornConfig original = new TipsRebornConfig();
        original.enabled = false;
        original.hideBuiltInTips = true;
        original.cycleMode = CyclePolicy.FIXED;
        original.defaultCycleTimeMs = 9500;
        original.minCycleTimeMs = 3000;
        original.maxCycleTimeMs = 12000;
        original.readingSpeedMultiplier = 1.5f;
        original.anchor = TipAnchor.TOP_RIGHT;
        original.offsetX = 24;
        original.offsetY = -12;
        original.maxWidthPercent = 0.45f;
        original.cardScale = 0.85f;
        original.textScale = 1.20f;
        original.avoidScreenWidgets = false;
        original.minAvoidanceScale = 0.55f;
        original.showHoverControls = false;
        original.showBrowserButton = true;
        original.showOnTitleScreen = true;
        original.showOnPauseScreen = true;
        original.screenWhitelist.add("com.example.CustomScreen");
        original.mutedSources.add("modpack");
        original.mutedTips.add("tips_reborn:general/sample");
        original.periodicTipsEnabled = true;
        original.periodicIntervalSeconds = 300;
        original.periodicStyle = PeriodicTipStyle.TOAST;
        original.periodicChatFormat = "&e%prefix% &f%text%";
        original.periodicToastUseTipTitle = false;

        original.saveTo(configFile);
        assertTrue(Files.exists(configFile));
        assertFalse(Files.exists(configFile.resolveSibling("config.json.tmp")));

        TipsRebornConfig loaded = TipsRebornConfig.loadFrom(configFile);

        assertFalse(loaded.enabled);
        assertTrue(loaded.hideBuiltInTips);
        assertEquals(CyclePolicy.FIXED, loaded.cycleMode);
        assertEquals(9500, loaded.defaultCycleTimeMs);
        assertEquals(3000, loaded.minCycleTimeMs);
        assertEquals(12000, loaded.maxCycleTimeMs);
        assertEquals(1.5f, loaded.readingSpeedMultiplier, 0.0001f);
        assertEquals(TipAnchor.TOP_RIGHT, loaded.anchor);
        assertEquals(24, loaded.offsetX);
        assertEquals(-12, loaded.offsetY);
        assertEquals(0.45f, loaded.maxWidthPercent, 0.0001f);
        assertEquals(0.85f, loaded.cardScale, 0.0001f);
        assertEquals(1.20f, loaded.textScale, 0.0001f);
        assertFalse(loaded.avoidScreenWidgets);
        assertEquals(0.55f, loaded.minAvoidanceScale, 0.0001f);
        assertFalse(loaded.showHoverControls);
        assertTrue(loaded.showBrowserButton);
        assertTrue(loaded.showOnTitleScreen);
        assertTrue(loaded.showOnPauseScreen);
        assertEquals(List.of("com.example.CustomScreen"), loaded.screenWhitelist);
        assertEquals(Set.of("modpack"), loaded.mutedSources);
        assertEquals(Set.of("tips_reborn:general/sample"), loaded.mutedTips);
        assertTrue(loaded.periodicTipsEnabled);
        assertEquals(300, loaded.periodicIntervalSeconds);
        assertEquals(PeriodicTipStyle.TOAST, loaded.periodicStyle);
        assertEquals("&e%prefix% &f%text%", loaded.periodicChatFormat);
        assertFalse(loaded.periodicToastUseTipTitle);
    }

    @Test
    void malformedJsonFallsBackToNormalizedDefaults() {
        TipsRebornConfig loaded = TipsRebornConfig.fromJson("{ not valid json");
        assertTrue(loaded.enabled);
        assertEquals(TipAnchor.BOTTOM_LEFT, loaded.anchor);
        assertEquals(7000, loaded.defaultCycleTimeMs);
        assertEquals(TipsRebornConfig.DEFAULT_PERIODIC_CHAT_FORMAT, loaded.periodicChatFormat);
    }

    @Test
    void muteAndToggleHelpersHandleTipsSourcesAndHideBuiltIn() {
        TipsRebornConfig config = new TipsRebornConfig();
        TipDefinition builtInCombat = tip("tips_reborn", "combat/shield", TipCategory.COMBAT.id(), TipSourceType.BUILT_IN);
        TipDefinition builtInGeneral = tip("tips_reborn", "general/basic", null, TipSourceType.BUILT_IN);
        TipDefinition localCustom = tip("qa_demo", "intro", TipId.of("qa_demo", "qa_showcase"), TipSourceType.LOCAL_FILE);

        assertFalse(config.isMuted(builtInCombat));
        assertFalse(config.isMuted(localCustom));

        // Hide built-in tips toggle
        config.hideBuiltInTips = true;
        assertTrue(config.isMuted(builtInCombat));
        assertTrue(config.isMuted(builtInGeneral));
        assertFalse(config.isMuted(localCustom));
        config.hideBuiltInTips = false;

        // Mute individual tip
        assertTrue(config.toggleMuteTip(builtInCombat.id()));
        assertTrue(config.isMuted(builtInCombat));
        assertTrue(config.isTipMuted(builtInCombat.id()));
        assertFalse(config.toggleMuteTip(builtInCombat.id()));
        assertFalse(config.isMuted(builtInCombat));

        // Mute source
        assertTrue(config.toggleMuteSource("qa_demo"));
        assertTrue(config.isMuted(localCustom));
        assertFalse(config.isTipMuted(localCustom.id()));
        assertFalse(config.toggleMuteSource("qa_demo"));
        assertFalse(config.isMuted(localCustom));

        TipsRebornConfig snap1 = TipsRebornConfig.defaultSnapshot();
        TipsRebornConfig snap2 = TipsRebornConfig.defaultSnapshot();
        snap1.mutedTips.add("tips_reborn:combat/shield");
        assertTrue(snap2.mutedTips.isEmpty());
    }

    @Test
    void screenPositionsJsonRoundTripNormalizationAndDeepCopy(@TempDir Path tempDir) {
        Path configFile = tempDir.resolve("tips_reborn").resolve("config.json");
        TipsRebornConfig original = new TipsRebornConfig();
        original.screenPositions = new LinkedHashMap<>();
        original.screenPositions.put("  minecraft:pause  ", new ScreenPositionOverride(TipAnchor.TOP_RIGHT, 25, -15));
        original.screenPositions.put("minecraft:container", new ScreenPositionOverride(null, -9999, 9999));
        original.screenPositions.put("   ", new ScreenPositionOverride(TipAnchor.TOP_LEFT, 5, 5));
        original.screenPositions.put("minecraft:death", null);

        original.saveTo(configFile);
        TipsRebornConfig loaded = TipsRebornConfig.loadFrom(configFile);

        assertEquals(2, loaded.screenPositions.size());
        assertEquals(new ScreenPositionOverride(TipAnchor.TOP_RIGHT, 25, -15), loaded.screenPositions.get("minecraft:pause"));
        assertEquals(
                new ScreenPositionOverride(TipAnchor.BOTTOM_LEFT, TipsRebornConfig.MIN_OFFSET, TipsRebornConfig.MAX_OFFSET),
                loaded.screenPositions.get("minecraft:container")
        );
        assertFalse(loaded.screenPositions.containsKey("minecraft:death"));

        // Raw JSON with out-of-range offsets and null anchor is normalized on load
        String rawJson = """
                {
                  "screenPositions": {
                    " minecraft:loading ": { "anchor": null, "offsetX": 900, "offsetY": -800 },
                    "": { "anchor": "TOP_LEFT", "offsetX": 10, "offsetY": 10 }
                  }
                }
                """;
        TipsRebornConfig fromRaw = TipsRebornConfig.fromJson(rawJson);
        assertEquals(1, fromRaw.screenPositions.size());
        assertEquals(
                new ScreenPositionOverride(TipAnchor.BOTTOM_LEFT, TipsRebornConfig.MAX_OFFSET, TipsRebornConfig.MIN_OFFSET),
                fromRaw.screenPositions.get("minecraft:loading")
        );

        // copy() produces an independent map
        TipsRebornConfig copy = loaded.copy();
        copy.screenPositions.put("minecraft:title", new ScreenPositionOverride(TipAnchor.TOP_CENTER, 0, 12));
        assertFalse(loaded.screenPositions.containsKey("minecraft:title"));
    }

    @Test
    void resolveEffectivePositionFollowsDeterministicPriority() {
        DisplayConditionEvaluator evaluator = new DisplayConditionEvaluator();
        TipsRebornConfig config = new TipsRebornConfig();
        config.anchor = TipAnchor.BOTTOM_LEFT;
        config.offsetX = 10;
        config.offsetY = 10;

        ScreenPositionOverride specificOverride = new ScreenPositionOverride(TipAnchor.TOP_RIGHT, 18, 12);
        ScreenPositionOverride exactClassOverride = new ScreenPositionOverride(TipAnchor.TOP_LEFT, 14, 16);
        ScreenPositionOverride superClassOverride = new ScreenPositionOverride(TipAnchor.MIDDLE_LEFT, 8, 0);
        ScreenPositionOverride regexOverride = new ScreenPositionOverride(TipAnchor.MIDDLE_RIGHT, 12, 4);
        ScreenPositionOverride groupOverride = new ScreenPositionOverride(TipAnchor.BOTTOM_CENTER, 0, 20);
        ScreenPositionOverride defaultGroupOverride = new ScreenPositionOverride(TipAnchor.BOTTOM_RIGHT, 15, 15);
        ScreenPositionOverride globalPos = new ScreenPositionOverride(TipAnchor.BOTTOM_LEFT, 10, 10);

        ScreenTarget connectTarget = ScreenTarget.of(
                true,
                List.of("minecraft:connecting", "minecraft:loading"),
                List.of("ConnectScreen", "net.minecraft.client.gui.screens.ConnectScreen", "Screen")
        );

        // Null target -> global fallback
        assertEquals(globalPos, config.resolveEffectivePosition(null, evaluator));

        // 4. Fallback to global when no overrides match
        assertEquals(globalPos, config.resolveEffectivePosition(connectTarget, evaluator));

        // 3b. Broadest group: tips_reborn:default
        config.screenPositions.put("tips_reborn:default", defaultGroupOverride);
        assertEquals(defaultGroupOverride, config.resolveEffectivePosition(connectTarget, evaluator));

        // 3a. Screen-family group (minecraft:loading) beats tips_reborn:default
        config.screenPositions.put("minecraft:loading", groupOverride);
        assertEquals(groupOverride, config.resolveEffectivePosition(connectTarget, evaluator));

        // 2b. Regex rule beats broad group
        config.screenPositions.put("~.*Connect.*", regexOverride);
        assertEquals(regexOverride, config.resolveEffectivePosition(connectTarget, evaluator));

        // 2a (superclass). Superclass name beats regex & group
        config.screenPositions.put("Screen", superClassOverride);
        assertEquals(superClassOverride, config.resolveEffectivePosition(connectTarget, evaluator));

        // 2a (exact class). Exact class name beats superclass
        config.screenPositions.put("ConnectScreen", exactClassOverride);
        assertEquals(exactClassOverride, config.resolveEffectivePosition(connectTarget, evaluator));

        // 1. Specific semantic ID beats exact class, superclass, regex, and group
        config.screenPositions.put("minecraft:connecting", specificOverride);
        assertEquals(specificOverride, config.resolveEffectivePosition(connectTarget, evaluator));

        // Non-matching screen falls back to global (not default group when isDefaultScreen == false)
        ScreenTarget customTarget = ScreenTarget.of(
                false,
                List.of(),
                List.of("CustomModScreen", "com.example.CustomModScreen")
        );
        assertEquals(globalPos, config.resolveEffectivePosition(customTarget, evaluator));
    }

    @Test
    void cleanScreenPositionsDeduplicatesCaseInsensitivelyAndCanonicalizesSemanticKeys() {
        String rawJson = """
                {
                  "screenPositions": {
                    "Minecraft:Pause": { "anchor": "TOP_LEFT", "offsetX": 12, "offsetY": 14 },
                    "minecraft:pause": { "anchor": "TOP_RIGHT", "offsetX": 20, "offsetY": 22 },
                    "TIPS_REBORN:DEFAULT": { "anchor": "BOTTOM_CENTER", "offsetX": 0, "offsetY": 15 },
                    "com.example.CustomScreen": { "anchor": "MIDDLE_LEFT", "offsetX": 8, "offsetY": 0 },
                    "COM.EXAMPLE.CUSTOMSCREEN": { "anchor": "MIDDLE_RIGHT", "offsetX": 16, "offsetY": 4 }
                  }
                }
                """;
        TipsRebornConfig loaded = TipsRebornConfig.fromJson(rawJson);

        assertEquals(3, loaded.screenPositions.size(), "Case-only duplicates must collapse into one entry each");
        assertTrue(loaded.screenPositions.containsKey("minecraft:pause"));
        assertEquals(new ScreenPositionOverride(TipAnchor.TOP_RIGHT, 20, 22), loaded.screenPositions.get("minecraft:pause"));
        assertTrue(loaded.screenPositions.containsKey("tips_reborn:default"));
        assertEquals(
                new ScreenPositionOverride(TipAnchor.MIDDLE_RIGHT, 16, 4),
                loaded.screenPositions.get("com.example.CustomScreen")
        );
    }

    private static TipDefinition tip(String ns, String path, TipId category, TipSourceType sourceType) {
        return new TipDefinition(
                TipId.of(ns, path),
                new JsonPrimitive("Sample body"),
                null,
                category,
                1,
                null,
                DisplayConditionSet.EMPTY,
                sourceType,
                ns + ":" + path
        );
    }
}
