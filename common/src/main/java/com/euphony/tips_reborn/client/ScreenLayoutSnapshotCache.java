package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.client.screen.ChatFormatEditorScreen;
import com.euphony.tips_reborn.client.screen.ScreenPositionEditorScreen;
import com.euphony.tips_reborn.client.screen.TipBrowserScreen;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.config.screen.MissingYaclScreen;
import com.euphony.tips_reborn.mixin.AbstractContainerScreenAccessor;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlainTextButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Generic 3-tier screen layout snapshot cache:
 * <ol>
 *     <li>Tier 1: Live-captured widget geometry persisted atomically to {@code config/tips_reborn/screen_snapshots.json}.</li>
 *     <li>Tier 2: Safe off-screen {@code init()} probe for side-effect-free vanilla screens.</li>
 *     <li>Tier 3: Clean empty fallback when a screen has not been visited and cannot be probed safely.</li>
 * </ol>
 */
public final class ScreenLayoutSnapshotCache {
    public static final ScreenLayoutSnapshotCache INSTANCE = new ScreenLayoutSnapshotCache();

    private static final int MAX_RECENT_CUSTOM_KEYS = 24;
    private static final String SNAPSHOT_FILE_NAME = "screen_snapshots.json";
    private static final String YACL_PACKAGE_PREFIX = "dev.isxander.yacl3.";

    private static final Set<String> BUILT_IN_PRESET_KEYS = Set.of(
            "minecraft:loading",
            "minecraft:pause",
            "minecraft:death",
            "minecraft:sleeping",
            "minecraft:title",
            "minecraft:container"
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

    private final Map<String, ScreenLayoutSnapshot> liveSnapshots = new LinkedHashMap<>();
    private final Map<String, ScreenLayoutSnapshot> probedSnapshots = new LinkedHashMap<>();
    private final List<String> recentCustomKeys = new ArrayList<>();

    private WeakReference<Screen> lastCheckedScreen = new WeakReference<>(null);
    private int lastCheckedWidth = -1;
    private int lastCheckedHeight = -1;
    private int lastCheckedChildCount = -1;

    private ScreenLayoutSnapshotCache() {
    }

    public static boolean isCaptureSkipped(Screen screen) {
        if (screen == null) {
            return true;
        }
        if (screen instanceof TipBrowserScreen
                || screen instanceof ChatFormatEditorScreen
                || screen instanceof ScreenPositionEditorScreen
                || screen instanceof MissingYaclScreen) {
            return true;
        }
        String className = screen.getClass().getName();
        return className.startsWith(YACL_PACKAGE_PREFIX);
    }

    /**
     * Collects generic interactive widget boxes (plus {@link AbstractContainerScreen} main panel)
     * shared identically by both {@link TipRenderer} avoidance and snapshot capture.
     */
    public static List<WidgetBox> collectWidgetBoxes(Screen screen) {
        if (screen == null) {
            return List.of();
        }
        List<WidgetBox> boxes = new ArrayList<>();
        if (screen instanceof AbstractContainerScreen<?> container) {
            AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) container;
            int imageWidth = accessor.tips_reborn$getImageWidth();
            int imageHeight = accessor.tips_reborn$getImageHeight();
            if (imageWidth > 0 && imageHeight > 0) {
                Component title = container.getTitle();
                String label = title == null ? "" : title.getString();
                boxes.add(new WidgetBox(
                        accessor.tips_reborn$getLeftPos(),
                        accessor.tips_reborn$getTopPos(),
                        imageWidth,
                        imageHeight,
                        label,
                        true
                ));
            }
        }

        List<? extends GuiEventListener> children = screen.children();
        if (children == null || children.isEmpty()) {
            return boxes;
        }
        float backdropThresholdW = screen.width * 0.85f;
        float backdropThresholdH = screen.height * 0.85f;
        for (GuiEventListener child : children) {
            if (!(child instanceof AbstractWidget widget)
                    || !widget.visible
                    || widget instanceof AbstractStringWidget
                    || widget instanceof PlainTextButton) {
                continue;
            }
            int w = widget.getWidth();
            int h = widget.getHeight();
            if (w <= 0 || h <= 0) {
                continue;
            }
            if (w >= backdropThresholdW && h >= backdropThresholdH) {
                continue;
            }
            Component message = widget.getMessage();
            String label = message == null ? "" : message.getString();
            boxes.add(new WidgetBox(widget.getX(), widget.getY(), w, h, label, false));
        }
        return boxes;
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

    /**
     * Fast allocation-free check used on screens where tip obstacles are not already collected.
     */
    public boolean needsCaptureCheck(Screen screen) {
        if (isCaptureSkipped(screen) || screen.width <= 0 || screen.height <= 0) {
            return false;
        }
        List<? extends GuiEventListener> children = screen.children();
        int childCount = children == null ? 0 : children.size();
        Screen prev = lastCheckedScreen.get();
        return prev != screen
                || screen.width != lastCheckedWidth
                || screen.height != lastCheckedHeight
                || childCount != lastCheckedChildCount;
    }

    public void captureIfNeeded(Screen screen, ScreenTarget target, List<WidgetBox> widgets) {
        if (isCaptureSkipped(screen) || screen.width <= 0 || screen.height <= 0) {
            return;
        }
        List<? extends GuiEventListener> children = screen.children();
        lastCheckedScreen = new WeakReference<>(screen);
        lastCheckedWidth = screen.width;
        lastCheckedHeight = screen.height;
        lastCheckedChildCount = children == null ? 0 : children.size();

        String primaryKey = resolvePrimaryTargetKey(screen, target);
        if (primaryKey == null || primaryKey.isBlank()) {
            return;
        }

        List<WidgetBox> inputWidgets = widgets == null ? List.of() : widgets;
        boolean dirty = false;
        synchronized (this) {
            ScreenLayoutSnapshot existing = liveSnapshots.get(primaryKey);
            boolean unchanged = existing != null
                    && existing.liveCaptured()
                    && existing.screenWidth() == screen.width
                    && existing.screenHeight() == screen.height
                    && existing.widgets().equals(inputWidgets);

            if (!unchanged) {
                String displayName = resolveDisplayName(screen, primaryKey);
                ScreenLayoutSnapshot candidate = new ScreenLayoutSnapshot(
                        primaryKey,
                        displayName,
                        screen.width,
                        screen.height,
                        List.copyOf(inputWidgets),
                        true
                );
                liveSnapshots.put(primaryKey, candidate);
                probedSnapshots.remove(primaryKey);
                dirty = true;
            }

            if (isModdedCustomScreen(screen, primaryKey)) {
                if (recordRecentCustomKeyLocked(primaryKey)) {
                    dirty = true;
                }
                if (screen instanceof AbstractContainerScreen<?> && !liveSnapshots.containsKey("minecraft:container")) {
                    String displayName = resolveDisplayName(screen, primaryKey);
                    liveSnapshots.put("minecraft:container", new ScreenLayoutSnapshot(
                            "minecraft:container",
                            displayName,
                            screen.width,
                            screen.height,
                            List.copyOf(inputWidgets),
                            true
                    ));
                    probedSnapshots.remove("minecraft:container");
                    dirty = true;
                }
            }
        }

        if (dirty) {
            save();
        }
    }

    public Optional<ScreenLayoutSnapshot> getOrProbeSnapshot(String targetKey, Minecraft mc) {
        if (targetKey == null || targetKey.isBlank()) {
            return Optional.empty();
        }
        String trimmed = targetKey.trim();

        // Tier 1: Live cached snapshot
        synchronized (this) {
            ScreenLayoutSnapshot live = findSnapshotIgnoreCase(liveSnapshots, trimmed);
            if (live != null) {
                return Optional.of(live);
            }
        }

        // Tier 2: Safe off-screen vanilla init() probe
        if (mc == null || mc.getWindow() == null) {
            return Optional.empty();
        }
        int guiW = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int guiH = Math.max(1, mc.getWindow().getGuiScaledHeight());
        String normalizedKey = trimmed.toLowerCase(Locale.ROOT);

        synchronized (this) {
            ScreenLayoutSnapshot cachedProbe = probedSnapshots.get(normalizedKey);
            if (cachedProbe != null && cachedProbe.screenWidth() == guiW && cachedProbe.screenHeight() == guiH) {
                return Optional.of(cachedProbe);
            }
        }

        Screen probe = createSafeVanillaProbe(normalizedKey);
        if (probe == null) {
            // Tier 3: Clean fallback
            return Optional.empty();
        }

        boolean initCompleted = false;
        try {
            probe.init(mc, guiW, guiH);
            initCompleted = true;
        } catch (Throwable t) {
            TipsReborn.LOGGER.debug("Off-screen probe for {} threw during init(): {}", normalizedKey, t.getMessage());
        }

        List<WidgetBox> widgets;
        try {
            widgets = collectWidgetBoxes(probe);
        } catch (Throwable t) {
            return Optional.empty();
        }

        if (!initCompleted && widgets.isEmpty()) {
            return Optional.empty();
        }

        ScreenLayoutSnapshot probed = new ScreenLayoutSnapshot(
                normalizedKey,
                resolveDisplayName(probe, normalizedKey),
                guiW,
                guiH,
                widgets,
                false
        );
        synchronized (this) {
            probedSnapshots.put(normalizedKey, probed);
        }
        return Optional.of(probed);
    }

    public synchronized List<String> getRecentCustomKeys() {
        return List.copyOf(recentCustomKeys);
    }

    public synchronized void removeRecentCustomKey(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        if (recentCustomKeys.removeIf(k -> k.equalsIgnoreCase(key.trim()))) {
            save();
        }
    }

    public void load() {
        Path path = getSnapshotPath();
        if (!Files.exists(path)) {
            return;
        }
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            if (raw == null || raw.isBlank()) {
                return;
            }
            PersistedData parsed = GSON.fromJson(raw, PersistedData.class);
            if (parsed == null) {
                return;
            }
            synchronized (this) {
                liveSnapshots.clear();
                if (parsed.snapshots != null) {
                    for (Map.Entry<String, ScreenLayoutSnapshot> entry : parsed.snapshots.entrySet()) {
                        String key = entry.getKey();
                        ScreenLayoutSnapshot snap = entry.getValue();
                        if (key != null && !key.isBlank() && snap != null) {
                            String trimmed = key.trim();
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
                    Set<String> seen = new LinkedHashSet<>();
                    for (String key : parsed.recentCustomKeys) {
                        if (key != null && !key.isBlank()) {
                            String trimmed = key.trim();
                            if (!BUILT_IN_PRESET_KEYS.contains(trimmed.toLowerCase(Locale.ROOT)) && seen.add(trimmed)) {
                                recentCustomKeys.add(trimmed);
                                if (recentCustomKeys.size() >= MAX_RECENT_CUSTOM_KEYS) {
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        } catch (IOException | JsonParseException e) {
            TipsReborn.LOGGER.warn("Failed to load screen layout snapshots from {}: {}", path, e.getMessage());
        }
    }

    public void save() {
        Path path = getSnapshotPath();
        PersistedData data = new PersistedData();
        synchronized (this) {
            data.snapshots = new LinkedHashMap<>(liveSnapshots);
            data.recentCustomKeys = new ArrayList<>(recentCustomKeys);
        }
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            TipsReborn.LOGGER.warn("Failed to save screen layout snapshots to {}: {}", path, e.getMessage());
        }
    }

    private static Path getSnapshotPath() {
        return TipsRebornConfig.getConfigDir().resolve(SNAPSHOT_FILE_NAME);
    }

    private static Screen createSafeVanillaProbe(String normalizedKey) {
        try {
            return switch (normalizedKey) {
                case "minecraft:title" -> new TitleScreen();
                case "minecraft:pause" -> new PauseScreen(true);
                case "minecraft:death" -> new DeathScreen(null, false);
                case "minecraft:loading" -> new GenericMessageScreen(Component.literal("Loading..."));
                default -> null;
            };
        } catch (Throwable t) {
            TipsReborn.LOGGER.debug("Failed to instantiate probe screen for {}: {}", normalizedKey, t.getMessage());
            return null;
        }
    }

    private static String resolvePrimaryTargetKey(Screen screen, ScreenTarget target) {
        String className = screen.getClass().getCanonicalName();
        if (className == null || className.isBlank()) {
            className = screen.getClass().getName();
        }
        boolean vanillaClass = className.startsWith("net.minecraft.");

        if (target != null && !target.semanticIds().isEmpty()) {
            Set<String> ids = target.semanticIds();
            if (ids.contains("minecraft:loading")) {
                return "minecraft:loading";
            }
            if (ids.contains("minecraft:pause")) {
                return "minecraft:pause";
            }
            if (ids.contains("minecraft:death")) {
                return "minecraft:death";
            }
            if (ids.contains("minecraft:sleeping")) {
                return "minecraft:sleeping";
            }
            if (ids.contains("minecraft:title")) {
                return "minecraft:title";
            }
            if (ids.contains("minecraft:container")) {
                return vanillaClass ? "minecraft:container" : className;
            }
            if (vanillaClass) {
                return ids.iterator().next();
            }
        }
        return className;
    }

    private static String resolveDisplayName(Screen screen, String fallbackKey) {
        Component title = screen.getTitle();
        if (title != null) {
            String raw = title.getString();
            if (raw != null && !raw.isBlank()) {
                return raw.trim();
            }
        }
        String simple = screen.getClass().getSimpleName();
        return simple.isBlank() ? fallbackKey : simple;
    }

    private static boolean isModdedCustomScreen(Screen screen, String primaryKey) {
        if (BUILT_IN_PRESET_KEYS.contains(primaryKey.toLowerCase(Locale.ROOT))) {
            return false;
        }
        String name = screen.getClass().getName();
        return !name.startsWith("net.minecraft.");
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

    private static ScreenLayoutSnapshot findSnapshotIgnoreCase(
            Map<String, ScreenLayoutSnapshot> map,
            String key
    ) {
        ScreenLayoutSnapshot exact = map.get(key);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, ScreenLayoutSnapshot> entry : map.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
