package com.euphony.tips_reborn.model;

import java.util.AbstractSet;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

public record ConditionContext(
        boolean inWorld,
        String gameMode,
        ScreenTarget screenTarget,
        Set<String> loadedModIds,
        String biomeId,
        Set<String> biomeTags,
        String dimensionId,
        String dimensionTypeId,
        Set<String> dimensionTags,
        Set<String> completedAdvancements
) {
    public static final ConditionContext EMPTY = builder().build();

    public ConditionContext {
        gameMode = normalizeNullable(gameMode);
        loadedModIds = copyClean(loadedModIds);
        biomeId = normalizeNullable(biomeId);
        biomeTags = copyClean(biomeTags);
        dimensionId = normalizeNullable(dimensionId);
        dimensionTypeId = normalizeNullable(dimensionTypeId);
        dimensionTags = copyClean(dimensionTags);
        completedAdvancements = copyClean(completedAdvancements);
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Produces an immutable, trimmed, non-blank {@link Set} with O(1) case-insensitive
     * lookup that {@link ConditionContext} and {@link ScreenTarget} can adopt in O(1)
     * without allocating or copying on subsequent frames.
     */
    public static Set<String> freezeClean(Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        if (values instanceof CleanSet clean) {
            return clean;
        }
        Set<String> cleaned = new LinkedHashSet<>();
        Set<String> lower = new HashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                String trimmed = value.trim();
                cleaned.add(trimmed);
                lower.add(trimmed.toLowerCase(Locale.ROOT));
            }
        }
        return cleaned.isEmpty()
                ? Set.of()
                : new CleanSet(Collections.unmodifiableSet(cleaned), Set.copyOf(lower));
    }

    /**
     * O(1) case-insensitive membership check for {@link #freezeClean} sets, with safe
     * linear fallback for arbitrary {@link Set} implementations.
     */
    public static boolean containsIgnoreCase(Set<String> set, String needle) {
        if (set == null || set.isEmpty() || needle == null || needle.isEmpty()) {
            return false;
        }
        if (set instanceof CleanSet clean) {
            return clean.containsLower(needle.toLowerCase(Locale.ROOT));
        }
        for (String element : set) {
            if (element != null && element.equalsIgnoreCase(needle)) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeNullable(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static Set<String> copyClean(Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        if (values instanceof CleanSet clean) {
            return clean;
        }
        return freezeClean(values);
    }

    private static final class CleanSet extends AbstractSet<String> {
        private final Set<String> delegate;
        private final Set<String> lowercase;

        private CleanSet(Set<String> delegate, Set<String> lowercase) {
            this.delegate = delegate;
            this.lowercase = lowercase;
        }

        boolean containsLower(String lowerNeedle) {
            return lowercase.contains(lowerNeedle);
        }

        @Override
        public Iterator<String> iterator() {
            return delegate.iterator();
        }

        @Override
        public int size() {
            return delegate.size();
        }

        @Override
        public boolean contains(Object o) {
            return delegate.contains(o);
        }
    }

    public static final class Builder {
        private boolean inWorld;
        private String gameMode;
        private ScreenTarget screenTarget;
        private Collection<String> loadedModIds = Set.of();
        private String biomeId;
        private Collection<String> biomeTags = Set.of();
        private String dimensionId;
        private String dimensionTypeId;
        private Collection<String> dimensionTags = Set.of();
        private Collection<String> completedAdvancements = Set.of();

        public Builder inWorld(boolean inWorld) {
            this.inWorld = inWorld;
            return this;
        }

        public Builder gameMode(String gameMode) {
            this.gameMode = gameMode;
            return this;
        }

        public Builder screenTarget(ScreenTarget screenTarget) {
            this.screenTarget = screenTarget;
            return this;
        }

        public Builder loadedModIds(Collection<String> loadedModIds) {
            this.loadedModIds = loadedModIds == null ? Set.of() : loadedModIds;
            return this;
        }

        public Builder biomeId(String biomeId) {
            this.biomeId = biomeId;
            return this;
        }

        public Builder biomeTags(Collection<String> biomeTags) {
            this.biomeTags = biomeTags == null ? Set.of() : biomeTags;
            return this;
        }

        public Builder dimensionId(String dimensionId) {
            this.dimensionId = dimensionId;
            return this;
        }

        public Builder dimensionTypeId(String dimensionTypeId) {
            this.dimensionTypeId = dimensionTypeId;
            return this;
        }

        public Builder dimensionTags(Collection<String> dimensionTags) {
            this.dimensionTags = dimensionTags == null ? Set.of() : dimensionTags;
            return this;
        }

        public Builder completedAdvancements(Collection<String> completedAdvancements) {
            this.completedAdvancements = completedAdvancements == null ? Set.of() : completedAdvancements;
            return this;
        }

        public ConditionContext build() {
            return new ConditionContext(
                    inWorld,
                    gameMode,
                    screenTarget,
                    copyClean(loadedModIds),
                    biomeId,
                    copyClean(biomeTags),
                    dimensionId,
                    dimensionTypeId,
                    copyClean(dimensionTags),
                    copyClean(completedAdvancements)
            );
        }
    }
}
