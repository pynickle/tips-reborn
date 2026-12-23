package com.euphony.tips_reborn.service;

import com.euphony.tips_reborn.model.TipCategory;
import com.euphony.tips_reborn.model.TipId;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runtime registry merging built-in {@link TipCategory} definitions, Java API registrations,
 * resource-pack categories, and local config categories.
 */
public final class TipCategoryRegistry {
    public static final TipCategoryRegistry INSTANCE = new TipCategoryRegistry();

    private final Map<TipId, TipCategory> apiCategories = new ConcurrentHashMap<>();
    private final AtomicLong version = new AtomicLong(1L);
    private volatile Map<TipId, TipCategory> loadedCategories = Map.of();
    private volatile Map<TipId, TipCategory> merged = buildMerged(Map.of(), Map.of());

    private TipCategoryRegistry() {
    }

    public long getVersion() {
        return version.get();
    }

    public synchronized void registerApiCategory(TipCategory category) {
        Objects.requireNonNull(category, "category");
        apiCategories.put(category.id(), category);
        merged = buildMerged(apiCategories, loadedCategories);
        version.incrementAndGet();
    }

    public synchronized void replaceLoadedCategories(Collection<TipCategory> loaded) {
        Map<TipId, TipCategory> nextLoaded = new LinkedHashMap<>();
        if (loaded != null) {
            for (TipCategory category : loaded) {
                if (category != null) {
                    nextLoaded.put(category.id(), category);
                }
            }
        }
        loadedCategories = Collections.unmodifiableMap(nextLoaded);
        merged = buildMerged(apiCategories, loadedCategories);
        version.incrementAndGet();
    }

    public Optional<TipCategory> find(TipId id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(merged.get(id));
    }

    public TipCategory resolve(TipId id) {
        if (id == null) {
            return TipCategory.GENERAL;
        }
        TipCategory registered = merged.get(id);
        if (registered != null) {
            return registered;
        }
        return TipCategory.resolveFallback(id);
    }

    public Map<TipId, TipCategory> getAll() {
        return merged;
    }

    private static Map<TipId, TipCategory> buildMerged(
            Map<TipId, TipCategory> api,
            Map<TipId, TipCategory> loaded
    ) {
        Map<TipId, TipCategory> out = new LinkedHashMap<>();
        for (TipCategory builtIn : TipCategory.builtIns()) {
            out.put(builtIn.id(), builtIn);
        }
        out.putAll(api);
        out.putAll(loaded);
        return Collections.unmodifiableMap(out);
    }
}
