package com.euphony.tips_reborn.model;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public record ScreenTarget(
        boolean isDefaultScreen,
        Set<String> semanticIds,
        Set<String> classHierarchyNames
) {
    public ScreenTarget {
        semanticIds = copyClean(semanticIds);
        classHierarchyNames = copyClean(classHierarchyNames);
    }

    public static ScreenTarget of(boolean isDefaultScreen, Collection<String> semanticIds, Collection<String> classHierarchyNames) {
        return new ScreenTarget(isDefaultScreen, toSet(semanticIds), toSet(classHierarchyNames));
    }

    public static ScreenTarget fromClass(Class<?> screenClass, boolean isDefaultScreen, Collection<String> semanticIds) {
        Set<String> names = new LinkedHashSet<>();
        Class<?> current = screenClass;
        while (current != null && current != Object.class) {
            String simple = current.getSimpleName();
            if (!simple.isEmpty()) {
                names.add(simple);
            }
            names.add(current.getName());
            String canonical = current.getCanonicalName();
            if (canonical != null && !canonical.isEmpty()) {
                names.add(canonical);
            }
            current = current.getSuperclass();
        }
        return new ScreenTarget(isDefaultScreen, toSet(semanticIds), names);
    }

    private static Set<String> toSet(Collection<String> values) {
        return values == null ? Set.of() : new LinkedHashSet<>(values);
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
