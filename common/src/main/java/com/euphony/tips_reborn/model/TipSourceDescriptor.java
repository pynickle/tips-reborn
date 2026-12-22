package com.euphony.tips_reborn.model;

import java.util.Objects;

/**
 * Unified descriptor for a {@link TipDefinition}'s origin, used for source filtering,
 * muting, and hierarchical UI presentation without exposing raw file paths or internal mod IDs.
 */
public record TipSourceDescriptor(String sourceKey, TipSourceType sourceType) implements Comparable<TipSourceDescriptor> {
    public static final String LOCAL_ROOT_KEY = "local";

    public TipSourceDescriptor {
        Objects.requireNonNull(sourceKey, "sourceKey");
        Objects.requireNonNull(sourceType, "sourceType");
    }

    public static TipSourceDescriptor of(TipDefinition tip) {
        Objects.requireNonNull(tip, "tip");
        return new TipSourceDescriptor(tip.id().namespace(), tip.sourceType());
    }

    public String parentTranslationKey() {
        return switch (sourceType) {
            case BUILT_IN -> "gui.tips_reborn.source.built_in";
            case LOCAL_FILE -> "gui.tips_reborn.source.local";
            case RESOURCE_PACK -> "gui.tips_reborn.source.pack";
        };
    }

    /**
     * Returns the secondary hierarchical segment (subfolder name for local files,
     * namespace for resource packs), or {@code null} when no secondary segment applies
     * (built-in tips or root {@code local} folder files).
     */
    public String subLabel() {
        return switch (sourceType) {
            case BUILT_IN -> null;
            case LOCAL_FILE -> LOCAL_ROOT_KEY.equals(sourceKey) ? null : sourceKey;
            case RESOURCE_PACK -> sourceKey;
        };
    }

    public boolean hasSubLabel() {
        return subLabel() != null;
    }

    private int sortRank() {
        return switch (sourceType) {
            case BUILT_IN -> 0;
            case LOCAL_FILE -> LOCAL_ROOT_KEY.equals(sourceKey) ? 1 : 2;
            case RESOURCE_PACK -> 3;
        };
    }

    @Override
    public int compareTo(TipSourceDescriptor other) {
        int rankCompare = Integer.compare(this.sortRank(), other.sortRank());
        if (rankCompare != 0) {
            return rankCompare;
        }
        return this.sourceKey.compareTo(other.sourceKey);
    }
}
