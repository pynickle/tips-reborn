package com.euphony.tips_reborn.client;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.config.TipsRebornConfig;
import com.euphony.tips_reborn.mixin.AbstractContainerScreenAccessor;
import com.euphony.tips_reborn.model.ScreenTarget;
import com.euphony.tips_reborn.service.ScreenSnapshotStore;
import com.euphony.tips_reborn.service.ScreenSnapshotStore.ScreenLayoutSnapshot;
import com.euphony.tips_reborn.service.ScreenSnapshotStore.WidgetBox;
import com.euphony.tips_reborn.service.TipLayoutCalculator.Rect;
import com.google.gson.JsonParseException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Generic 3-tier screen layout snapshot cache:
 * <ol>
 *     <li>Tier 1: Live-captured widget geometry persisted asynchronously and atomically to {@code config/tips_reborn/screen_snapshots.json}.</li>
 *     <li>Tier 2: Safe off-screen {@code init()} probe for side-effect-free vanilla screens (with negative caching).</li>
 *     <li>Tier 3: Clean empty fallback when a screen has not been visited and cannot be probed safely.</li>
 * </ol>
 */
public final class ScreenLayoutSnapshotCache {
    public static final ScreenLayoutSnapshotCache INSTANCE = new ScreenLayoutSnapshotCache();

    private static final String SNAPSHOT_FILE_NAME = "screen_snapshots.json";
    private static final long SAVE_DEBOUNCE_MS = 500L;

    private final ScreenSnapshotStore store = new ScreenSnapshotStore();
    private final Map<String, ScreenLayoutSnapshot> probedSnapshots = new LinkedHashMap<>();
    private final Set<String> failedProbes = new HashSet<>();
    private int lastProbeWidth = -1;
    private int lastProbeHeight = -1;
    private boolean lastProbeInWorld = false;

    private final ScheduledExecutorService ioExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "tips-reborn-snapshot-io");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean saveScheduled = new AtomicBoolean(false);
    private final AtomicBoolean hasPendingSave = new AtomicBoolean(false);

    private WeakReference<Screen> lastCheckedScreen = new WeakReference<>(null);
    private int lastCheckedWidth = -1;
    private int lastCheckedHeight = -1;
    private int lastCheckedChildCount = -1;

    private ScreenLayoutSnapshotCache() {
        Runtime.getRuntime().addShutdownHook(new Thread(this::flushIfDirty, "tips-reborn-snapshot-flush"));
    }

    public static boolean isCaptureSkipped(Screen screen) {
        return VanillaScreenRegistry.isInternalOrConfigScreen(screen);
    }

    /**
     * Lightweight obstacle collector used on steady render frames for widget avoidance.
     * Allocates only {@link Rect} instances and never calls {@link Component#getString()}.
     */
    public static List<Rect> collectObstacleRects(Screen screen) {
        if (screen == null) {
            return List.of();
        }
        List<? extends GuiEventListener> children = screen.children();
        int estimatedSize = (children == null ? 0 : children.size()) + (screen instanceof AbstractContainerScreen<?> ? 1 : 0);
        if (estimatedSize == 0) {
            return List.of();
        }

        List<Rect> rects = new ArrayList<>(estimatedSize);
        if (screen instanceof AbstractContainerScreen<?> container) {
            AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) container;
            int imageWidth = accessor.tips_reborn$getImageWidth();
            int imageHeight = accessor.tips_reborn$getImageHeight();
            if (imageWidth > 0 && imageHeight > 0) {
                rects.add(new Rect(
                        accessor.tips_reborn$getLeftPos(),
                        accessor.tips_reborn$getTopPos(),
                        imageWidth,
                        imageHeight
                ));
            }
        }

        if (children == null || children.isEmpty()) {
            return rects;
        }
        float backdropThresholdW = screen.width * 0.85f;
        float backdropThresholdH = screen.height * 0.85f;
        for (GuiEventListener child : children) {
            AbstractWidget widget = asObstacleWidget(screen, child, backdropThresholdW, backdropThresholdH);
            if (widget != null) {
                rects.add(new Rect(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
            }
        }
        return rects;
    }

    /**
     * Collects generic interactive widget boxes (plus {@link AbstractContainerScreen} main panel)
     * with labels for live snapshot capture and off-screen probing.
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
            AbstractWidget widget = asObstacleWidget(screen, child, backdropThresholdW, backdropThresholdH);
            if (widget == null) {
                continue;
            }
            Component message = widget.getMessage();
            String label = message == null ? "" : message.getString();
            boxes.add(new WidgetBox(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight(), label, false));
        }
        return boxes;
    }

    public static List<Rect> toRects(List<WidgetBox> boxes) {
        return ScreenSnapshotStore.toRects(boxes);
    }

    /**
     * Fast allocation-free check used on screens to ensure snapshot capture only runs
     * when the active screen instance, dimensions, or child widget count changes.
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

        String className = screen.getClass().getCanonicalName();
        if (className == null || className.isBlank()) {
            className = screen.getClass().getName();
        }
        boolean vanillaClass = className.startsWith("net.minecraft.");
        Set<String> semanticIds = target != null ? target.semanticIds() : Set.of();
        String primaryKey = ScreenSnapshotStore.resolvePrimaryTargetKey(className, vanillaClass, semanticIds);
        if (primaryKey == null || primaryKey.isBlank()) {
            return;
        }

        List<WidgetBox> inputWidgets = widgets == null ? List.of() : widgets;
        String displayName = resolveDisplayName(screen, primaryKey);
        boolean trackRecentCustom = isModdedCustomScreen(screen, primaryKey);
        Set<String> pinnedKeys = currentPinnedKeys();

        boolean dirty = store.putLiveSnapshot(
                primaryKey,
                displayName,
                screen.width,
                screen.height,
                inputWidgets,
                trackRecentCustom,
                pinnedKeys
        );

        // Populate minecraft:loading fallback if a specific loading screen was captured and no loading snapshot exists yet
        if (semanticIds.contains("minecraft:loading") && !"minecraft:loading".equalsIgnoreCase(primaryKey)) {
            if (store.putFallbackIfAbsent("minecraft:loading", displayName, screen.width, screen.height, inputWidgets, pinnedKeys)) {
                dirty = true;
            }
        }

        if (trackRecentCustom && screen instanceof AbstractContainerScreen<?>) {
            if (store.putFallbackIfAbsent("minecraft:container", displayName, screen.width, screen.height, inputWidgets, pinnedKeys)) {
                dirty = true;
            }
        }

        if (dirty) {
            synchronized (probedSnapshots) {
                probedSnapshots.remove(primaryKey.toLowerCase(Locale.ROOT));
                failedProbes.remove(primaryKey.toLowerCase(Locale.ROOT));
                if (semanticIds.contains("minecraft:loading")) {
                    probedSnapshots.remove("minecraft:loading");
                    failedProbes.remove("minecraft:loading");
                }
                if (screen instanceof AbstractContainerScreen<?>) {
                    probedSnapshots.remove("minecraft:container");
                    failedProbes.remove("minecraft:container");
                }
            }
            saveAsync();
        }
    }

    public Optional<ScreenLayoutSnapshot> getOrProbeSnapshot(String targetKey, Minecraft mc) {
        if (targetKey == null || targetKey.isBlank()) {
            return Optional.empty();
        }
        String trimmed = targetKey.trim();

        // Tier 1: Live cached snapshot
        Optional<ScreenLayoutSnapshot> live = store.findIgnoreCase(trimmed);
        if (live.isPresent()) {
            return live;
        }

        // Tier 2: Safe off-screen vanilla init() probe
        if (mc == null || mc.getWindow() == null) {
            return Optional.empty();
        }
        int guiW = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int guiH = Math.max(1, mc.getWindow().getGuiScaledHeight());
        boolean inWorld = mc.player != null && mc.player.connection != null;
        String normalizedKey = trimmed.toLowerCase(Locale.ROOT);

        synchronized (probedSnapshots) {
            if (guiW != lastProbeWidth || guiH != lastProbeHeight || inWorld != lastProbeInWorld) {
                if (guiW != lastProbeWidth || guiH != lastProbeHeight) {
                    probedSnapshots.clear();
                }
                failedProbes.clear();
                lastProbeWidth = guiW;
                lastProbeHeight = guiH;
                lastProbeInWorld = inWorld;
            }
            ScreenLayoutSnapshot cachedProbe = probedSnapshots.get(normalizedKey);
            if (cachedProbe != null && cachedProbe.screenWidth() == guiW && cachedProbe.screenHeight() == guiH) {
                return Optional.of(cachedProbe);
            }
            if (failedProbes.contains(normalizedKey)) {
                return Optional.empty();
            }
        }

        // PauseScreen#init() and DeathScreen constructor access client connection/player state; skip safely when out of world
        if (("minecraft:pause".equals(normalizedKey) || "minecraft:death".equals(normalizedKey)) && !inWorld) {
            markProbeFailed(normalizedKey);
            return Optional.empty();
        }

        Screen probe = createSafeVanillaProbe(normalizedKey, mc);
        if (probe == null) {
            markProbeFailed(normalizedKey);
            return Optional.empty();
        }

        try {
            probe.init(guiW, guiH);
        } catch (Throwable t) {
            TipsReborn.LOGGER.debug("Off-screen probe for {} threw during init(): {}", normalizedKey, t.getMessage());
            markProbeFailed(normalizedKey);
            return Optional.empty();
        }

        List<WidgetBox> widgets;
        try {
            widgets = collectWidgetBoxes(probe);
        } catch (Throwable t) {
            markProbeFailed(normalizedKey);
            return Optional.empty();
        }

        // Do not present an empty-widget probe (e.g. GenericMessageScreen) as a "Real Layout"
        if (widgets.isEmpty()) {
            markProbeFailed(normalizedKey);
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
        synchronized (probedSnapshots) {
            probedSnapshots.put(normalizedKey, probed);
        }
        return Optional.of(probed);
    }

    public void onWorldStateChanged() {
        synchronized (probedSnapshots) {
            failedProbes.clear();
        }
    }

    public List<String> getRecentCustomKeys() {
        return store.getRecentCustomKeys();
    }

    public void removeRecentCustomKey(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        removeRecentCustomKeys(List.of(key));
    }

    public void removeRecentCustomKeys(Collection<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return;
        }
        if (store.removeRecentCustomKeys(keys, currentPinnedKeys())) {
            saveAsync();
        }
    }

    public void load() {
        Path path = getSnapshotPath();
        try {
            store.loadFromPath(path, currentPinnedKeys());
        } catch (IOException | JsonParseException e) {
            TipsReborn.LOGGER.warn("Failed to load screen layout snapshots from {}: {}", path, e.getMessage());
        }
    }

    public void saveAsync() {
        hasPendingSave.set(true);
        if (saveScheduled.compareAndSet(false, true)) {
            ioExecutor.schedule(this::runScheduledSave, SAVE_DEBOUNCE_MS, TimeUnit.MILLISECONDS);
        }
    }

    public void flushSync() {
        hasPendingSave.set(false);
        saveScheduled.set(false);
        writeSnapshotNow();
    }

    private void runScheduledSave() {
        saveScheduled.set(false);
        if (hasPendingSave.compareAndSet(true, false)) {
            writeSnapshotNow();
        }
    }

    private void flushIfDirty() {
        if (hasPendingSave.compareAndSet(true, false)) {
            writeSnapshotNow();
        }
    }

    private void writeSnapshotNow() {
        Path path = getSnapshotPath();
        try {
            store.saveToPath(path);
        } catch (IOException e) {
            TipsReborn.LOGGER.warn("Failed to save screen layout snapshots to {}: {}", path, e.getMessage());
        }
    }

    private void markProbeFailed(String normalizedKey) {
        synchronized (probedSnapshots) {
            failedProbes.add(normalizedKey);
        }
    }

    private static AbstractWidget asObstacleWidget(
            Screen screen,
            GuiEventListener child,
            float backdropThresholdW,
            float backdropThresholdH
    ) {
        if (!(child instanceof AbstractWidget widget)
                || !widget.isVisible()
                || widget instanceof AbstractStringWidget
                || widget instanceof PlainTextButton) {
            return null;
        }
        int w = widget.getWidth();
        int h = widget.getHeight();
        if (w <= 0 || h <= 0) {
            return null;
        }
        if (w >= backdropThresholdW && h >= backdropThresholdH) {
            return null;
        }
        if (widget instanceof EditBox editBox
                && ScreenSnapshotStore.isEmptyBorderlessFullWidthEditBox(
                editBox.isBordered(),
                editBox.getValue(),
                w,
                h,
                screen.width
        )) {
            return null;
        }
        return widget;
    }

    private static Set<String> currentPinnedKeys() {
        TipsRebornConfig config = TipsRebornConfig.get();
        if (config == null || config.screenPositions == null || config.screenPositions.isEmpty()) {
            return Set.of();
        }
        return config.screenPositions.keySet();
    }

    private static Path getSnapshotPath() {
        return TipsRebornConfig.getConfigDir().resolve(SNAPSHOT_FILE_NAME);
    }

    private static Screen createSafeVanillaProbe(String normalizedKey, Minecraft mc) {
        try {
            return switch (normalizedKey) {
                case "minecraft:title" -> new TitleScreen();
                case "minecraft:pause" -> new PauseScreen(true);
                case "minecraft:death" -> (mc != null && mc.player != null) ? new DeathScreen(null, false, mc.player) : null;
                case "minecraft:loading" -> new GenericMessageScreen(Component.literal("Loading..."));
                default -> null;
            };
        } catch (Throwable t) {
            TipsReborn.LOGGER.debug("Failed to instantiate probe screen for {}: {}", normalizedKey, t.getMessage());
            return null;
        }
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
        if (ScreenSnapshotStore.isBuiltInPresetKey(primaryKey)) {
            return false;
        }
        String name = screen.getClass().getName();
        return !name.startsWith("net.minecraft.");
    }
}
