package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import com.euphony.tips_reborn.util.AtomicFileWriter;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pure, Minecraft-independent persistence and LRU store for captured screen layout snapshots.
 * Handles target key precedence, bounded snapshot retention, case-insensitive lookup,
 * batched custom key removal, and atomic JSON serialization.
 */
public final class ScreenSnapshotStore {
    public static final int MAX_LIVE_SNAPSHOTS = 40;
    public static final int MAX_RECENT_CUSTOM_KEYS = 24;

    public static final Set<String> BUILT_IN_PRESET_KEYS = Set.of(
            "minecraft:loading",
            "minecraft:pause",
            "minecraft:death",
            "minecraft:sleeping",
            "minecraft:title",
            "minecraft:container"
    );

    private static final List<String> SPECIFIC_SEMANTIC_PRECEDENCE = List.of(
            "minecraft:disconnected",
            "minecraft:connecting",
            "minecraft:progress",
            "minecraft:receiving_level",
            "minecraft:generic_message",
            "minecraft:pause",
            "minecraft:death",
            "minecraft:sleeping",
            "minecraft:title",
            "minecraft:loading"
    );

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public record WidgetBox(int x, int y, int width, int height, String label, boolean panel) {
        public WidgetBox {
            label = label == null ? "" : label;
        }

        public Rect toRect() {
            return new Rect(x, y, width, height);
        }
    }

    public record ScreenLayoutSnapshot(
            String key,
            String displayName,
            int screenWidth,
            int screenHeight,
            List<WidgetBox> widgets,
            boolean liveCaptured
    ) {
        public ScreenLayoutSnapshot {
            key = key == null ? "" : key.trim();
            displayName = displayName == null ? key : displayName;
            screenWidth = Math.max(1, screenWidth);
            screenHeight = Math.max(1, screenHeight);
            widgets = widgets == null ? List.of() : List.copyOf(widgets);
        }
    }

    private static final class PersistedData {
        Map<String, ScreenLayoutSnapshot> snapshots = new LinkedHashMap<>();
        List<String> recentCustomKeys = new ArrayList<>();
    }

    private final Map<String, ScreenLayoutSnapshot> liveSnapshots = new LinkedHashMap<>(32, 0.75f, true);
    private final List<String> recentCustomKeys = new ArrayList<>();

    public synchronized boolean putLiveSnapshot(
            String key,
            String displayName,
            int screenWidth,
            int screenHeight,
            List<WidgetBox> widgets,
            boolean trackAsRecentCustom,
            Set<String> pinnedKeys
    ) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String trimmed = key.trim();
        List<WidgetBox> safeWidgets = widgets == null ? List.of() : List.copyOf(widgets);
        boolean dirty = false;

        String existingKey = findExistingKeyIgnoreCaseLocked(trimmed);
        ScreenLayoutSnapshot existing = existingKey != null ? liveSnapshots.get(existingKey) : null;
        boolean unchanged = existing != null
                && existing.liveCaptured()
                && existing.screenWidth() == Math.max(1, screenWidth)
                && existing.screenHeight() == Math.max(1, screenHeight)
                && existing.widgets().equals(safeWidgets);

        if (!unchanged) {
            if (existingKey != null && !existingKey.equals(trimmed)) {
                liveSnapshots.remove(existingKey);
            }
            liveSnapshots.put(trimmed, new ScreenLayoutSnapshot(
                    trimmed,
                    displayName,
                    screenWidth,
                    screenHeight,
                    safeWidgets,
                    true
            ));
            dirty = true;
        }

        if (trackAsRecentCustom && !isBuiltInPresetKey(trimmed)) {
            if (recordRecentCustomKeyLocked(trimmed)) {
                dirty = true;
            }
        }

        if (pruneLocked(pinnedKeys)) {
            dirty = true;
        }
        return dirty;
    }

    public synchronized boolean putFallbackIfAbsent(
            String key,
            String displayName,
            int screenWidth,
            int screenHeight,
            List<WidgetBox> widgets,
            Set<String> pinnedKeys
    ) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String trimmed = key.trim();
        if (findExistingKeyIgnoreCaseLocked(trimmed) != null) {
            return false;
        }
        liveSnapshots.put(trimmed, new ScreenLayoutSnapshot(
                trimmed,
                displayName,
                screenWidth,
                screenHeight,
                widgets == null ? List.of() : List.copyOf(widgets),
                true
        ));
        pruneLocked(pinnedKeys);
        return true;
    }

    public synchronized Optional<ScreenLayoutSnapshot> findIgnoreCase(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        String existingKey = findExistingKeyIgnoreCaseLocked(key.trim());
        return existingKey != null ? Optional.ofNullable(liveSnapshots.get(existingKey)) : Optional.empty();
    }

    public synchronized boolean containsIgnoreCase(String key) {
        return key != null && !key.isBlank() && findExistingKeyIgnoreCaseLocked(key.trim()) != null;
    }

    public synchronized int size() {
        return liveSnapshots.size();
    }

    public synchronized List<String> getRecentCustomKeys() {
        return List.copyOf(recentCustomKeys);
    }

    public synchronized boolean removeRecentCustomKeys(Collection<String> keys, Set<String> pinnedKeys) {
        if (keys == null || keys.isEmpty()) {
            return false;
        }
        Set<String> toRemoveLower = new HashSet<>();
        for (String key : keys) {
            if (key != null && !key.isBlank()) {
                toRemoveLower.add(key.trim().toLowerCase(Locale.ROOT));
            }
        }
        if (toRemoveLower.isEmpty()) {
            return false;
        }

        boolean changed = recentCustomKeys.removeIf(k -> toRemoveLower.contains(k.toLowerCase(Locale.ROOT)));
        Set<String> pinnedLower = buildPinnedLowerSetLocked(pinnedKeys);
        Iterator<Map.Entry<String, ScreenLayoutSnapshot>> it = liveSnapshots.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, ScreenLayoutSnapshot> entry = it.next();
            String lower = entry.getKey().toLowerCase(Locale.ROOT);
            if (toRemoveLower.contains(lower) && !pinnedLower.contains(lower)) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    public synchronized String toJson() {
        PersistedData data = new PersistedData();
        data.snapshots = new LinkedHashMap<>(liveSnapshots);
        data.recentCustomKeys = new ArrayList<>(recentCustomKeys);
        return GSON.toJson(data);
    }

    public synchronized void loadFromJson(String raw, Set<String> pinnedKeys) throws JsonParseException {
        if (raw == null || raw.isBlank()) {
            return;
        }
        PersistedData parsed = GSON.fromJson(raw, PersistedData.class);
        if (parsed == null) {
            return;
        }
        liveSnapshots.clear();
        if (parsed.snapshots != null) {
            for (Map.Entry<String, ScreenLayoutSnapshot> entry : parsed.snapshots.entrySet()) {
                String key = entry.getKey();
                ScreenLayoutSnapshot snap = entry.getValue();
                if (key != null && !key.isBlank() && snap != null) {
                    String trimmed = key.trim();
                    String existingKey = findExistingKeyIgnoreCaseLocked(trimmed);
                    if (existingKey != null && !existingKey.equals(trimmed)) {
                        liveSnapshots.remove(existingKey);
                    }
                    liveSnapshots.put(trimmed, new ScreenLayoutSnapshot(
                            trimmed,
                            snap.displayName(),
                            snap.screenWidth(),
                            snap.screenHeight(),
                            snap.widgets(),
                            true
                    ));
                }
            }
        }
        recentCustomKeys.clear();
        if (parsed.recentCustomKeys != null) {
            Set<String> seenLower = new LinkedHashSet<>();
            for (String key : parsed.recentCustomKeys) {
                if (key != null && !key.isBlank()) {
                    String trimmed = key.trim();
                    String lower = trimmed.toLowerCase(Locale.ROOT);
                    if (!BUILT_IN_PRESET_KEYS.contains(lower) && seenLower.add(lower)) {
                        recentCustomKeys.add(trimmed);
                        if (recentCustomKeys.size() >= MAX_RECENT_CUSTOM_KEYS) {
                            break;
                        }
                    }
                }
            }
        }
        pruneLocked(pinnedKeys);
    }

    public void saveToPath(Path path) throws IOException {
        AtomicFileWriter.writeStringAtomically(path, toJson());
    }

    public void loadFromPath(Path path, Set<String> pinnedKeys) throws IOException, JsonParseException {
        if (path == null || !Files.exists(path)) {
            return;
        }
        String raw = Files.readString(path, StandardCharsets.UTF_8);
        loadFromJson(raw, pinnedKeys);
    }

    /**
     * Resolves the canonical primary snapshot target key for a screen, preferring specific
     * semantic IDs ({@code minecraft:disconnected}, {@code minecraft:connecting}, etc.)
     * ahead of the broad {@code minecraft:loading} group.
     */
    public static String resolvePrimaryTargetKey(
            String className,
            boolean vanillaClass,
            Set<String> semanticIds
    ) {
        if (semanticIds != null && !semanticIds.isEmpty()) {
            for (String preferred : SPECIFIC_SEMANTIC_PRECEDENCE) {
                if (semanticIds.contains(preferred)) {
                    return preferred;
                }
            }
            if (semanticIds.contains("minecraft:container")) {
                return vanillaClass ? "minecraft:container" : className;
            }
            if (vanillaClass) {
                return semanticIds.iterator().next();
            }
        }
        return className;
    }

    /**
     * Pure predicate identifying borderless, empty, full-width chat input boxes (such as
     * {@code InBedChatScreen}'s inherited {@code ChatScreen} input bar) so they do not
     * act as permanent full-width bottom obstacles until the player actually starts typing.
     */
    public static boolean isEmptyBorderlessFullWidthEditBox(
            boolean bordered,
            String value,
            int widgetWidth,
            int widgetHeight,
            int screenWidth
    ) {
        if (bordered || screenWidth <= 0) {
            return false;
        }
        boolean empty = value == null || value.isEmpty();
        return empty && widgetWidth >= screenWidth * 0.80f && widgetHeight <= 16;
    }

    public static boolean isBuiltInPresetKey(String key) {
        return key != null && BUILT_IN_PRESET_KEYS.contains(key.trim().toLowerCase(Locale.ROOT));
    }

    public static List<Rect> toRects(List<WidgetBox> boxes) {
        if (boxes == null || boxes.isEmpty()) {
            return List.of();
        }
        List<Rect> rects = new ArrayList<>(boxes.size());
        for (WidgetBox box : boxes) {
            if (box != null && box.width() > 0 && box.height() > 0) {
                rects.add(box.toRect());
            }
        }
        return rects;
    }

    private boolean recordRecentCustomKeyLocked(String key) {
        int existingIdx = -1;
        for (int i = 0; i < recentCustomKeys.size(); i++) {
            if (recentCustomKeys.get(i).equalsIgnoreCase(key)) {
                existingIdx = i;
                break;
            }
        }
        if (existingIdx == 0) {
            return false;
        }
        if (existingIdx > 0) {
            recentCustomKeys.remove(existingIdx);
        }
        recentCustomKeys.add(0, key);
        while (recentCustomKeys.size() > MAX_RECENT_CUSTOM_KEYS) {
            recentCustomKeys.remove(recentCustomKeys.size() - 1);
        }
        return true;
    }

    private boolean pruneLocked(Set<String> pinnedKeys) {
        if (liveSnapshots.size() <= MAX_LIVE_SNAPSHOTS) {
            return false;
        }
        Set<String> protectedLower = buildPinnedLowerSetLocked(pinnedKeys);
        for (String recent : recentCustomKeys) {
            protectedLower.add(recent.toLowerCase(Locale.ROOT));
        }

        boolean removedAny = false;
        Iterator<Map.Entry<String, ScreenLayoutSnapshot>> it = liveSnapshots.entrySet().iterator();
        while (liveSnapshots.size() > MAX_LIVE_SNAPSHOTS && it.hasNext()) {
            Map.Entry<String, ScreenLayoutSnapshot> entry = it.next();
            if (!protectedLower.contains(entry.getKey().toLowerCase(Locale.ROOT))) {
                it.remove();
                removedAny = true;
            }
        }
        return removedAny;
    }

    private Set<String> buildPinnedLowerSetLocked(Set<String> pinnedKeys) {
        Set<String> pinned = new HashSet<>(BUILT_IN_PRESET_KEYS);
        if (pinnedKeys != null) {
            for (String key : pinnedKeys) {
                if (key != null && !key.isBlank()) {
                    pinned.add(key.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return pinned;
    }

    private String findExistingKeyIgnoreCaseLocked(String key) {
        if (liveSnapshots.containsKey(key)) {
            return key;
        }
        for (String existing : liveSnapshots.keySet()) {
            if (existing.equalsIgnoreCase(key)) {
                return existing;
            }
        }
        return null;
    }
}
