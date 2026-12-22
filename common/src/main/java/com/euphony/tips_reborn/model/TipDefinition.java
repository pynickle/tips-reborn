package com.euphony.tips_reborn.model;

import com.google.gson.JsonElement;

import java.util.Objects;

public record TipDefinition(
        TipId id,
        JsonElement textJson,
        JsonElement titleJson,
        TipId category,
        int weight,
        Integer cycleTimeMs,
        DisplayConditionSet conditions,
        TipSourceType sourceType,
        String sourceLabel
) {
    public TipDefinition {
        Objects.requireNonNull(id, "id");
        if (textJson == null || textJson.isJsonNull()) {
            throw new IllegalArgumentException("textJson must not be null");
        }
        textJson = textJson.deepCopy();
        titleJson = (titleJson == null || titleJson.isJsonNull()) ? null : titleJson.deepCopy();
        if (weight < 1) {
            throw new IllegalArgumentException("weight must be >= 1, got: " + weight);
        }
        if (cycleTimeMs != null && cycleTimeMs <= 0) {
            throw new IllegalArgumentException("cycleTimeMs must be > 0, got: " + cycleTimeMs);
        }
        conditions = conditions == null ? DisplayConditionSet.EMPTY : conditions;
        Objects.requireNonNull(sourceType, "sourceType");
        sourceLabel = sourceLabel == null ? "" : sourceLabel;
    }
}
