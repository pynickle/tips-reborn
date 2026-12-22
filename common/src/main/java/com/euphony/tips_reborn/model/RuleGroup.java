package com.euphony.tips_reborn.model;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public record RuleGroup(Set<String> anyOf, Set<String> allOf, Set<String> noneOf) {
    public static final RuleGroup EMPTY = new RuleGroup(Set.of(), Set.of(), Set.of());

    public RuleGroup {
        anyOf = copyClean(anyOf);
        allOf = copyClean(allOf);
        noneOf = copyClean(noneOf);
    }

    public boolean isEmpty() {
        return anyOf.isEmpty() && allOf.isEmpty() && noneOf.isEmpty();
    }

    public static RuleGroup anyOf(String... values) {
        return new RuleGroup(new LinkedHashSet<>(Arrays.asList(values)), Set.of(), Set.of());
    }

    public static RuleGroup allOf(String... values) {
        return new RuleGroup(Set.of(), new LinkedHashSet<>(Arrays.asList(values)), Set.of());
    }

    public static RuleGroup noneOf(String... values) {
        return new RuleGroup(Set.of(), Set.of(), new LinkedHashSet<>(Arrays.asList(values)));
    }

    private static Set<String> copyClean(Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                cleaned.add(value.trim());
            }
        }
        return cleaned.isEmpty() ? Set.of() : Collections.unmodifiableSet(cleaned);
    }
}
