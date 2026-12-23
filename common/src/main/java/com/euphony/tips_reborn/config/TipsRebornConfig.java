package com.euphony.tips_reborn.config;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.model.CyclePolicy;
import com.euphony.tips_reborn.model.PeriodicTipStyle;
import com.euphony.tips_reborn.model.ScreenPositionOverride;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.euphony.tips_reborn.model.TipAnchor;
import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.model.TipSourceType;
import com.euphony.tips_reborn.platform.Platform;
import com.euphony.tips_reborn.service.DisplayConditionEvaluator;
import com.euphony.tips_reborn.util.AtomicFileWriter;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

public class TipsRebornConfig {
    public static final int DEFAULT_CYCLE_TIME_MS = 7000;
    public static final int MIN_CYCLE_TIME_MS = 1500;
    public static final int MAX_CYCLE_TIME_MS = 60000;
    public static final int DEFAULT_MIN_CYCLE_TIME_MS = 4000;
    public static final int MAX_MIN_CYCLE_TIME_MS = 30000;
    public static final int DEFAULT_MAX_CYCLE_TIME_MS = 15000;

    public static final float DEFAULT_READING_SPEED_MULTIPLIER = 1.0f;
    public static final float MIN_READING_SPEED_MULTIPLIER = 0.25f;
    public static final float MAX_READING_SPEED_MULTIPLIER = 3.0f;

    public static final int DEFAULT_OFFSET_X = 10;
    public static final int DEFAULT_OFFSET_Y = 10;
    public static final int MIN_OFFSET = -500;
    public static final int MAX_OFFSET = 500;

    public static final float DEFAULT_MAX_WIDTH_PERCENT = 0.35f;
    public static final float MIN_MAX_WIDTH_PERCENT = 0.15f;
    public static final float MAX_MAX_WIDTH_PERCENT = 0.90f;

    public static final float DEFAULT_CARD_SCALE = 1.0f;
    public static final float DEFAULT_TEXT_SCALE = 1.0f;
    public static final float MIN_SCALE = 0.50f;
    public static final float MAX_SCALE = 1.50f;

    public static final float DEFAULT_MIN_AVOIDANCE_SCALE = 0.65f;
    public static final float MIN_AVOIDANCE_SCALE_LOWER = 0.40f;
    public static final float MIN_AVOIDANCE_SCALE_UPPER = 1.00f;

    public static final int DEFAULT_PERIODIC_INTERVAL_SECONDS = 600;
    public static final int MIN_PERIODIC_INTERVAL_SECONDS = 30;
    public static final int MAX_PERIODIC_INTERVAL_SECONDS = 7200;
    public static final String DEFAULT_PERIODIC_CHAT_FORMAT = "&6&l[%title%]&r %text%";

    private static final Set<String> GROUP_SEMANTIC_IDS = Set.of(
            "minecraft:loading",
            "minecraft:container",
            DisplayConditionEvaluator.DEFAULT_SCREENS_TOKEN
    );

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private static volatile TipsRebornConfig instance;
    private static final AtomicLong VERSION = new AtomicLong(1L);

    public boolean enabled = true;
    public boolean hideBuiltInTips = false;
    public CyclePolicy cycleMode = CyclePolicy.DYNAMIC;
    public int defaultCycleTimeMs = DEFAULT_CYCLE_TIME_MS;
    public int minCycleTimeMs = DEFAULT_MIN_CYCLE_TIME_MS;
    public int maxCycleTimeMs = DEFAULT_MAX_CYCLE_TIME_MS;
    public float readingSpeedMultiplier = DEFAULT_READING_SPEED_MULTIPLIER;

    public TipAnchor anchor = TipAnchor.BOTTOM_LEFT;
    public int offsetX = DEFAULT_OFFSET_X;
    public int offsetY = DEFAULT_OFFSET_Y;
    public float maxWidthPercent = DEFAULT_MAX_WIDTH_PERCENT;
    public float cardScale = DEFAULT_CARD_SCALE;
    public float textScale = DEFAULT_TEXT_SCALE;
    public boolean avoidScreenWidgets = true;
    public float minAvoidanceScale = DEFAULT_MIN_AVOIDANCE_SCALE;
    public Map<String, ScreenPositionOverride> screenPositions = new LinkedHashMap<>();

    public boolean showBackgroundCard = true;
    public boolean enableFadeAnimation = true;
    public boolean showProgressBar = true;
    public boolean showHoverControls = true;
    public boolean showBrowserButton = false;

    public boolean showOnLoadingScreens = true;
    public boolean showOnPauseScreen = false;
    public boolean showOnDeathScreen = true;
    public boolean showOnSleepingScreen = true;
    public boolean showOnTitleScreen = false;
    public boolean showOnContainerScreens = false;

    public List<String> screenWhitelist = new ArrayList<>();
    public List<String> screenBlacklist = new ArrayList<>();
    public Set<String> mutedSources = new LinkedHashSet<>();
    public Set<String> mutedTips = new LinkedHashSet<>();

    public boolean periodicTipsEnabled = false;
    public int periodicIntervalSeconds = DEFAULT_PERIODIC_INTERVAL_SECONDS;
    public PeriodicTipStyle periodicStyle = PeriodicTipStyle.CHAT;
    public String periodicChatFormat = DEFAULT_PERIODIC_CHAT_FORMAT;
    public boolean periodicToastUseTipTitle = true;

    private static final class PlatformPaths {
        static final Path CONFIG_DIR = Platform.getConfigFolder().resolve(TipsReborn.MOD_ID);
        static final Path CONFIG_FILE = CONFIG_DIR.resolve("config.json");
        static final Path LOCAL_TIPS_DIR = CONFIG_DIR.resolve("tips");
        static final Path LOCAL_CATEGORIES_FILE = CONFIG_DIR.resolve("categories.json");
        static final Path LOCAL_CATEGORIES_DIR = CONFIG_DIR.resolve("categories");
    }

    /**
     * Returns a fresh default configuration instance so default collections can never be mutated across callers.
     */
    public static TipsRebornConfig defaultSnapshot() {
        return new TipsRebornConfig();
    }

    public static Path getConfigDir() {
        return PlatformPaths.CONFIG_DIR;
    }

    public static Path getConfigPath() {
        return PlatformPaths.CONFIG_FILE;
    }

    public static Path getLocalTipsDir() {
        return PlatformPaths.LOCAL_TIPS_DIR;
    }

    public static Path getLocalCategoriesFile() {
        return PlatformPaths.LOCAL_CATEGORIES_FILE;
    }

    public static Path getLocalCategoriesDir() {
        return PlatformPaths.LOCAL_CATEGORIES_DIR;
    }

    public static long getVersion() {
        return VERSION.get();
    }

    public static void bumpVersion() {
        VERSION.incrementAndGet();
    }

    public static TipsRebornConfig get() {
        TipsRebornConfig current = instance;
        if (current == null) {
            current = load();
        }
        return current;
    }

    public static void setInstance(TipsRebornConfig config) {
        Objects.requireNonNull(config, "config");
        config.normalize();
        instance = config;
        VERSION.incrementAndGet();
    }

    public static TipsRebornConfig load() {
        Path path = getConfigPath();
        TipsRebornConfig loaded = loadFrom(path);
        if (!Files.exists(path)) {
            loaded.saveTo(path);
        }
        instance = loaded;
        VERSION.incrementAndGet();
        return loaded;
    }

    public static void save() {
        get().saveTo(getConfigPath());
        VERSION.incrementAndGet();
    }

    public static TipsRebornConfig fromJson(String json) {
        if (json == null || json.isBlank()) {
            return new TipsRebornConfig().normalize();
        }
        try {
            TipsRebornConfig parsed = GSON.fromJson(json, TipsRebornConfig.class);
            if (parsed == null) {
                return new TipsRebornConfig().normalize();
            }
            return parsed.normalize();
        } catch (JsonParseException e) {
            TipsReborn.LOGGER.warn("Failed to parse Tips Reborn config JSON, falling back to defaults: {}", e.getMessage());
            return new TipsRebornConfig().normalize();
        }
    }

    public String toJson() {
        normalize();
        return GSON.toJson(this);
    }

    public static TipsRebornConfig loadFrom(Path path) {
        if (path == null || !Files.exists(path)) {
            return new TipsRebornConfig().normalize();
        }
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            return fromJson(raw);
        } catch (IOException e) {
            TipsReborn.LOGGER.warn("Failed to read Tips Reborn config from {}, falling back to defaults", path, e);
            return new TipsRebornConfig().normalize();
        }
    }

    public void saveTo(Path path) {
        Objects.requireNonNull(path, "path");
        normalize();
        try {
            AtomicFileWriter.writeStringAtomically(path, GSON.toJson(this));
        } catch (IOException e) {
            TipsReborn.LOGGER.error("Failed to save Tips Reborn config to {}", path, e);
        }
    }

    public TipsRebornConfig normalize() {
        if (cycleMode == null) {
            cycleMode = CyclePolicy.DYNAMIC;
        }
        defaultCycleTimeMs = clampInt(defaultCycleTimeMs, MIN_CYCLE_TIME_MS, MAX_CYCLE_TIME_MS);
        minCycleTimeMs = clampInt(minCycleTimeMs, MIN_CYCLE_TIME_MS, MAX_MIN_CYCLE_TIME_MS);
        maxCycleTimeMs = clampInt(maxCycleTimeMs, minCycleTimeMs, MAX_CYCLE_TIME_MS);

        if (!Float.isFinite(readingSpeedMultiplier)) {
            readingSpeedMultiplier = DEFAULT_READING_SPEED_MULTIPLIER;
        } else {
            readingSpeedMultiplier = clampFloat(
                    readingSpeedMultiplier,
                    MIN_READING_SPEED_MULTIPLIER,
                    MAX_READING_SPEED_MULTIPLIER
            );
        }

        if (anchor == null) {
            anchor = TipAnchor.BOTTOM_LEFT;
        }
        offsetX = clampInt(offsetX, MIN_OFFSET, MAX_OFFSET);
        offsetY = clampInt(offsetY, MIN_OFFSET, MAX_OFFSET);

        if (!Float.isFinite(maxWidthPercent)) {
            maxWidthPercent = DEFAULT_MAX_WIDTH_PERCENT;
        } else {
            maxWidthPercent = clampFloat(maxWidthPercent, MIN_MAX_WIDTH_PERCENT, MAX_MAX_WIDTH_PERCENT);
        }

        if (!Float.isFinite(cardScale)) {
            cardScale = DEFAULT_CARD_SCALE;
        } else {
            cardScale = clampFloat(cardScale, MIN_SCALE, MAX_SCALE);
        }

        if (!Float.isFinite(textScale)) {
            textScale = DEFAULT_TEXT_SCALE;
        } else {
            textScale = clampFloat(textScale, MIN_SCALE, MAX_SCALE);
        }

        if (!Float.isFinite(minAvoidanceScale)) {
            minAvoidanceScale = DEFAULT_MIN_AVOIDANCE_SCALE;
        } else {
            minAvoidanceScale = clampFloat(
                    minAvoidanceScale,
                    MIN_AVOIDANCE_SCALE_LOWER,
                    MIN_AVOIDANCE_SCALE_UPPER
            );
        }

        screenWhitelist = cleanList(screenWhitelist);
        screenBlacklist = cleanList(screenBlacklist);
        mutedSources = cleanSet(mutedSources);
        mutedTips = cleanSet(mutedTips);
        screenPositions = cleanScreenPositions(screenPositions);

        periodicIntervalSeconds = clampInt(
                periodicIntervalSeconds,
                MIN_PERIODIC_INTERVAL_SECONDS,
                MAX_PERIODIC_INTERVAL_SECONDS
        );
        if (periodicStyle == null) {
            periodicStyle = PeriodicTipStyle.CHAT;
        }
        if (periodicChatFormat == null || periodicChatFormat.isBlank()) {
            periodicChatFormat = DEFAULT_PERIODIC_CHAT_FORMAT;
        }
        if (this == instance) {
            VERSION.incrementAndGet();
        }
        return this;
    }

    public boolean isMuted(TipDefinition tip) {
        if (tip == null) {
            return false;
        }
        if (hideBuiltInTips && tip.sourceType() == TipSourceType.BUILT_IN) {
            return true;
        }
        return isSourceMuted(tip.id().namespace())
                || isTipMuted(tip.id());
    }

    public boolean isMuted(TipId tipId) {
        if (tipId == null) {
            return false;
        }
        return isSourceMuted(tipId.namespace()) || isTipMuted(tipId);
    }

    public boolean isTipMuted(TipId tipId) {
        if (tipId == null || mutedTips == null || mutedTips.isEmpty()) {
            return false;
        }
        return mutedTips.contains(tipId.toString());
    }

    public boolean isSourceMuted(String sourceKey) {
        if (sourceKey == null || mutedSources == null || mutedSources.isEmpty()) {
            return false;
        }
        return mutedSources.contains(sourceKey);
    }

    /**
     * Toggles mute state for the given tip ID.
     *
     * @return {@code true} if the tip is now muted, {@code false} if unmuted
     */
    public boolean toggleMuteTip(TipId tipId) {
        Objects.requireNonNull(tipId, "tipId");
        if (mutedTips == null) {
            mutedTips = new LinkedHashSet<>();
        }
        String key = tipId.toString();
        boolean nowMuted;
        if (mutedTips.contains(key)) {
            mutedTips.remove(key);
            nowMuted = false;
        } else {
            mutedTips.add(key);
            nowMuted = true;
        }
        if (this == instance) {
            VERSION.incrementAndGet();
        }
        return nowMuted;
    }

    /**
     * Toggles mute state for an entire tip source key (namespace).
     *
     * @return {@code true} if the source is now muted, {@code false} if unmuted
     */
    public boolean toggleMuteSource(String sourceKey) {
        if (sourceKey == null || sourceKey.isBlank()) {
            return false;
        }
        if (mutedSources == null) {
            mutedSources = new LinkedHashSet<>();
        }
        String normalized = sourceKey.trim();
        boolean nowMuted;
        if (mutedSources.contains(normalized)) {
            mutedSources.remove(normalized);
            nowMuted = false;
        } else {
            mutedSources.add(normalized);
            nowMuted = true;
        }
        if (this == instance) {
            VERSION.incrementAndGet();
        }
        return nowMuted;
    }

    public ScreenPositionOverride resolveEffectivePosition(
            ScreenTarget target,
            DisplayConditionEvaluator evaluator
    ) {
        ScreenPositionOverride globalFallback = new ScreenPositionOverride(anchor, offsetX, offsetY);
        if (target == null || screenPositions == null || screenPositions.isEmpty()) {
            return globalFallback;
        }

        // 1. Exact primary/specific semantic ID match (excluding broad group IDs)
        for (String semanticId : target.semanticIds()) {
            if (isGroupSemanticId(semanticId)) {
                continue;
            }
            ScreenPositionOverride match = findOverrideIgnoreCase(semanticId);
            if (match != null) {
                return match;
            }
        }

        // 2a. Exact class name match first, then superclass names in inheritance order
        for (String className : target.classHierarchyNames()) {
            if (isGroupSemanticId(className)) {
                continue;
            }
            ScreenPositionOverride match = findOverrideIgnoreCase(className);
            if (match != null) {
                return match;
            }
        }

        // 2b. Any other non-group rule (e.g. ~regex) matched via DisplayConditionEvaluator
        if (evaluator != null) {
            for (Map.Entry<String, ScreenPositionOverride> entry : screenPositions.entrySet()) {
                String key = entry.getKey();
                ScreenPositionOverride value = entry.getValue();
                if (key == null || value == null || isGroupSemanticId(key)) {
                    continue;
                }
                if (evaluator.matchesScreenRule(key, target)) {
                    return value;
                }
            }
        }

        // 3. Broad group semantic ID match (specific screen groups before tips_reborn:default)
        for (String semanticId : target.semanticIds()) {
            if (!isGroupSemanticId(semanticId)) {
                continue;
            }
            ScreenPositionOverride match = findOverrideIgnoreCase(semanticId);
            if (match != null) {
                return match;
            }
        }
        if (target.isDefaultScreen()) {
            ScreenPositionOverride defaultGroupMatch = findOverrideIgnoreCase(
                    DisplayConditionEvaluator.DEFAULT_SCREENS_TOKEN
            );
            if (defaultGroupMatch != null) {
                return defaultGroupMatch;
            }
        }

        // 4. Fallback to global position
        return globalFallback;
    }

    public static TipId effectiveCategoryId(TipId categoryId) {
        return categoryId == null ? TipCategory.GENERAL.id() : categoryId;
    }

    public TipsRebornConfig copy() {
        return fromJson(toJson());
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clampFloat(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static List<String> cleanList(List<String> input) {
        List<String> result = new ArrayList<>();
        if (input != null) {
            for (String item : input) {
                if (item != null && !item.isBlank()) {
                    result.add(item.trim());
                }
            }
        }
        return result;
    }

    private static Set<String> cleanSet(Set<String> input) {
        Set<String> result = new LinkedHashSet<>();
        if (input != null) {
            for (String item : input) {
                if (item != null && !item.isBlank()) {
                    result.add(item.trim());
                }
            }
        }
        return result;
    }

    public static String canonicalizeScreenPositionKey(String rawKey) {
        if (rawKey == null) {
            return "";
        }
        String trimmed = rawKey.trim();
        if (!trimmed.startsWith("~") && trimmed.indexOf(':') >= 0) {
            return trimmed.toLowerCase(Locale.ROOT);
        }
        return trimmed;
    }

    private static Map<String, ScreenPositionOverride> cleanScreenPositions(
            Map<String, ScreenPositionOverride> input
    ) {
        Map<String, ScreenPositionOverride> result = new LinkedHashMap<>();
        if (input != null) {
            Map<String, String> lowerToKey = new HashMap<>();
            for (Map.Entry<String, ScreenPositionOverride> entry : input.entrySet()) {
                String key = entry.getKey();
                ScreenPositionOverride value = entry.getValue();
                if (key == null || key.isBlank() || value == null) {
                    continue;
                }
                String canonical = canonicalizeScreenPositionKey(key);
                String lower = canonical.toLowerCase(Locale.ROOT);
                String existingKey = lowerToKey.get(lower);
                ScreenPositionOverride normalizedValue = value.normalized();
                if (existingKey != null) {
                    result.put(existingKey, normalizedValue);
                } else {
                    lowerToKey.put(lower, canonical);
                    result.put(canonical, normalizedValue);
                }
            }
        }
        return result;
    }

    private ScreenPositionOverride findOverrideIgnoreCase(String key) {
        if (key == null || screenPositions == null || screenPositions.isEmpty()) {
            return null;
        }
        ScreenPositionOverride exact = screenPositions.get(key);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, ScreenPositionOverride> entry : screenPositions.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null && entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static boolean isGroupSemanticId(String id) {
        return id != null && GROUP_SEMANTIC_IDS.contains(id.trim().toLowerCase(Locale.ROOT));
    }
}
