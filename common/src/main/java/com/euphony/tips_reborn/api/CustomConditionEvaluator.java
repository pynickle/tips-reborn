package com.euphony.tips_reborn.api;

import com.euphony.tips_reborn.model.ConditionContext;
import com.google.gson.JsonElement;

@FunctionalInterface
public interface CustomConditionEvaluator {
    boolean test(JsonElement config, ConditionContext context);
}
