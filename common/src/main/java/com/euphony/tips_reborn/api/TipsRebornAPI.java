package com.euphony.tips_reborn.api;

import com.euphony.tips_reborn.TipsReborn;
import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipDefinition;
import com.euphony.tips_reborn.model.TipId;
import com.euphony.tips_reborn.service.TipCategoryRegistry;
import net.minecraft.client.gui.screens.Screen;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public final class TipsRebornAPI {
    private static final Set<Class<? extends Screen>> REGISTERED_DEFAULT_SCREENS = new CopyOnWriteArraySet<>();
    private static final Map<String, CustomConditionEvaluator> CUSTOM_CONDITIONS = new ConcurrentHashMap<>();
    private static final Map<String, CustomConditionEvaluator> UNMODIFIABLE_CUSTOM_CONDITIONS =
            Collections.unmodifiableMap(CUSTOM_CONDITIONS);
    private static final List<Consumer<List<TipDefinition>>> RELOAD_LISTENERS = new CopyOnWriteArrayList<>();
    private static final AtomicLong VERSION = new AtomicLong(1L);
    private static volatile List<TipDefinition> loadedTips = List.of();

    private TipsRebornAPI() {
    }

    public static long getVersion() {
        return VERSION.get();
    }

    public static void registerDefaultScreen(Class<? extends Screen> screenClass) {
        Objects.requireNonNull(screenClass, "screenClass");
        if (REGISTERED_DEFAULT_SCREENS.add(screenClass)) {
            VERSION.incrementAndGet();
        }
    }

    public static boolean isRegisteredDefaultScreen(Class<?> screenClass) {
        if (screenClass == null) {
            return false;
        }
        for (Class<? extends Screen> registered : REGISTERED_DEFAULT_SCREENS) {
            if (registered.isAssignableFrom(screenClass)) {
                return true;
            }
        }
        return false;
    }

    public static Set<Class<? extends Screen>> getRegisteredDefaultScreens() {
        return Collections.unmodifiableSet(REGISTERED_DEFAULT_SCREENS);
    }

    public static void registerConditionType(String key, CustomConditionEvaluator evaluator) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(evaluator, "evaluator");
        if (key.isBlank()) {
            throw new IllegalArgumentException("Condition key must not be blank");
        }
        CUSTOM_CONDITIONS.put(key.trim(), evaluator);
        VERSION.incrementAndGet();
    }

    public static Map<String, CustomConditionEvaluator> getCustomConditions() {
        return UNMODIFIABLE_CUSTOM_CONDITIONS;
    }

    public static void registerCategory(TipCategory category) {
        Objects.requireNonNull(category, "category");
        TipCategoryRegistry.INSTANCE.registerApiCategory(category);
        VERSION.incrementAndGet();
    }

    public static Map<TipId, TipCategory> getRegisteredCategories() {
        return TipCategoryRegistry.INSTANCE.getAll();
    }

    public static List<TipDefinition> getLoadedTips() {
        return loadedTips;
    }

    public static void registerReloadListener(Consumer<List<TipDefinition>> listener) {
        Objects.requireNonNull(listener, "listener");
        RELOAD_LISTENERS.add(listener);
    }

    public static void notifyReload(List<TipDefinition> tips) {
        List<TipDefinition> snapshot = tips == null ? List.of() : List.copyOf(tips);
        loadedTips = snapshot;
        for (Consumer<List<TipDefinition>> listener : RELOAD_LISTENERS) {
            try {
                listener.accept(snapshot);
            } catch (Exception e) {
                TipsReborn.LOGGER.error("Error in Tips Reborn reload listener", e);
            }
        }
    }
}
