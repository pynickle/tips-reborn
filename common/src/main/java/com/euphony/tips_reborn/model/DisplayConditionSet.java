package com.euphony.tips_reborn.model;

import com.google.gson.JsonElement;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record DisplayConditionSet(
        RuleGroup screens,
        RuleGroup modLoaded,
        RuleGroup biomes,
        RuleGroup dimensions,
        RuleGroup advancements,
        RuleGroup gameMode,
        Boolean inWorld,
        Map<String, JsonElement> customConditions
) {
    public static final DisplayConditionSet EMPTY = new DisplayConditionSet(
            RuleGroup.EMPTY,
            RuleGroup.EMPTY,
            RuleGroup.EMPTY,
            RuleGroup.EMPTY,
            RuleGroup.EMPTY,
            RuleGroup.EMPTY,
            null,
            Map.of()
    );

    public DisplayConditionSet {
        screens = screens == null ? RuleGroup.EMPTY : screens;
        modLoaded = modLoaded == null ? RuleGroup.EMPTY : modLoaded;
        biomes = biomes == null ? RuleGroup.EMPTY : biomes;
        dimensions = dimensions == null ? RuleGroup.EMPTY : dimensions;
        advancements = advancements == null ? RuleGroup.EMPTY : advancements;
        gameMode = gameMode == null ? RuleGroup.EMPTY : gameMode;
        if (customConditions == null || customConditions.isEmpty()) {
            customConditions = Map.of();
        } else {
            Map<String, JsonElement> copy = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> entry : customConditions.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank() && entry.getValue() != null) {
                    copy.put(entry.getKey(), entry.getValue().deepCopy());
                }
            }
            customConditions = copy.isEmpty() ? Map.of() : Collections.unmodifiableMap(copy);
        }
    }

    public boolean isEmpty() {
        return screens.isEmpty()
                && modLoaded.isEmpty()
                && biomes.isEmpty()
                && dimensions.isEmpty()
                && advancements.isEmpty()
                && gameMode.isEmpty()
                && inWorld == null
                && customConditions.isEmpty();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private RuleGroup screens = RuleGroup.EMPTY;
        private RuleGroup modLoaded = RuleGroup.EMPTY;
        private RuleGroup biomes = RuleGroup.EMPTY;
        private RuleGroup dimensions = RuleGroup.EMPTY;
        private RuleGroup advancements = RuleGroup.EMPTY;
        private RuleGroup gameMode = RuleGroup.EMPTY;
        private Boolean inWorld;
        private final Map<String, JsonElement> customConditions = new LinkedHashMap<>();

        public Builder screens(RuleGroup screens) {
            this.screens = screens == null ? RuleGroup.EMPTY : screens;
            return this;
        }

        public Builder modLoaded(RuleGroup modLoaded) {
            this.modLoaded = modLoaded == null ? RuleGroup.EMPTY : modLoaded;
            return this;
        }

        public Builder biomes(RuleGroup biomes) {
            this.biomes = biomes == null ? RuleGroup.EMPTY : biomes;
            return this;
        }

        public Builder dimensions(RuleGroup dimensions) {
            this.dimensions = dimensions == null ? RuleGroup.EMPTY : dimensions;
            return this;
        }

        public Builder advancements(RuleGroup advancements) {
            this.advancements = advancements == null ? RuleGroup.EMPTY : advancements;
            return this;
        }

        public Builder gameMode(RuleGroup gameMode) {
            this.gameMode = gameMode == null ? RuleGroup.EMPTY : gameMode;
            return this;
        }

        public Builder inWorld(Boolean inWorld) {
            this.inWorld = inWorld;
            return this;
        }

        public Builder customCondition(String key, JsonElement value) {
            if (key != null && !key.isBlank() && value != null) {
                this.customConditions.put(key, value.deepCopy());
            }
            return this;
        }

        public Builder customConditions(Map<String, JsonElement> map) {
            if (map != null) {
                map.forEach(this::customCondition);
            }
            return this;
        }

        public DisplayConditionSet build() {
            return new DisplayConditionSet(
                    screens, modLoaded, biomes, dimensions, advancements, gameMode, inWorld, customConditions
            );
        }
    }
}
